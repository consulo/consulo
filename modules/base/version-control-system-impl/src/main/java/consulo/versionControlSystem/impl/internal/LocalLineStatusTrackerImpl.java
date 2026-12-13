/*
 * Copyright 2000-2016 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.versionControlSystem.impl.internal;

import consulo.diff.util.Side;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.fileEditor.FileEditorManager;
import consulo.project.Project;
import consulo.ui.ModalityState;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.change.VcsDirtyScopeManager;
import consulo.versionControlSystem.lineStatus.VcsRange;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.List;


/**
 * @author irengrig
 * @author lesya
 */
@SuppressWarnings({"MethodMayBeStatic", "FieldAccessedSynchronizedAndUnsynchronized"})
public abstract class LocalLineStatusTrackerImpl extends LineStatusTrackerBase {
    public enum Mode {
        DEFAULT,
        SMART,
        SILENT
    }



    private final VirtualFile myVirtualFile;


    private final FileEditorManager myFileEditorManager;

    private final VcsDirtyScopeManager myVcsDirtyScopeManager;


    private Mode myMode;

    /**
     * Document-level gutter renderer: ONE highlighter for the whole file, paints all
     * changed-line markers at repaint time, debounced (100 ms) on the UI thread.
     * Created once, lives until {@link #release()}.
     */
    private @Nullable LineStatusGutterMarkerRenderer myGutterRenderer;

    private final MyInnerRangesDocumentTrackerHandler myInnerRangesHandler = new MyInnerRangesDocumentTrackerHandler();

    protected LocalLineStatusTrackerImpl(Project project,
                                         Document document,
                                         VirtualFile virtualFile) {
        super(project, document);
        myVirtualFile = virtualFile;
        myMode = Mode.SILENT;

        myFileEditorManager = FileEditorManager.getInstance(project);
        myVcsDirtyScopeManager = VcsDirtyScopeManager.getInstance(project);

        myDocumentTracker.addHandler(new LocalDocumentTrackerHandler());
        myDocumentTracker.addHandler(myInnerRangesHandler);
    }

    @Override
    public Project getProject() {
        //noinspection ConstantConditions
        return super.getProject();
    }

    @Override
    public VirtualFile getVirtualFile() {
        return myVirtualFile;
    }

    
    @RequiredUIAccess
    public Mode getMode() {
        return myMode;
    }

    @RequiredUIAccess
    public boolean isSilentMode() {
        return myMode == Mode.SILENT;
    }

    @RequiredUIAccess
    public void setMode(Mode mode) {
        if (myMode == mode) {
            return;
        }

        boolean wasSilent = myMode == Mode.SILENT;
        boolean nowSilent = mode == Mode.SILENT;
        myMode = mode;

        if (wasSilent && !nowSilent) {
            // Switching FROM silent: create the document-level gutter renderer.
            myGutterRenderer = createRenderer();
        }
        else if (!wasSilent && nowSilent) {
            // Switching TO silent: dispose the gutter renderer.
            LineStatusGutterMarkerRenderer renderer = myGutterRenderer;
            myGutterRenderer = null;
            if (renderer != null) {
                renderer.dispose();
            }
        }

        myInnerRangesHandler.resetInnerRanges();
        updateHighlighters();
    }

    protected LineStatusGutterMarkerRenderer createRenderer() {
        return new LineStatusGutterMarkerRenderer(this);
    }

    public @Nullable LineStatusGutterMarkerRenderer getRenderer() {
        return myGutterRenderer;
    }

    @Override
    @RequiredUIAccess
    protected boolean isDetectWhitespaceChangedLines() {
        return myMode == Mode.SMART;
    }

    @Override
    protected boolean isClearLineModificationFlagOnRollback() {
        return true;
    }

    @Override
    protected abstract LocalBlockData getOurData(DocumentTracker.Block block);

    @RequiredUIAccess
    public abstract void setBaseRevision(CharSequence vcsContent);

    public void freeze() {
        myDocumentTracker.freeze(Side.LEFT);
        myDocumentTracker.freeze(Side.RIGHT);
    }

    @RequiredUIAccess
    public void unfreeze() {
        myDocumentTracker.unfreeze(Side.LEFT);
        myDocumentTracker.unfreeze(Side.RIGHT);
    }

    @RequiredUIAccess
    public void startBulkUpdate() {
        if (isReleased()) {
            return;
        }
        myDocumentTracker.freeze(Side.RIGHT);
    }

    @RequiredUIAccess
    public void finishBulkUpdate() {
        if (isReleased()) {
            return;
        }
        myDocumentTracker.unfreeze(Side.RIGHT);
        // unfreeze triggers refreshDirty -> Handler.afterBulkRangeChange -> updateHighlighters
    }

    private void fireFileUnchanged() {
        // Use 'invokeLater' to avoid saving inside document change event processing and deadlock with CLM.
        myApplication.invokeLater(
            () -> {
                FileDocumentManager.getInstance().saveDocument(myDocument);
                List<VcsRange> ranges = getRanges();
                if (ranges == null || ranges.isEmpty()) {
                    // file was modified, and now it's not -> dirty local change
                    myVcsDirtyScopeManager.fileDirty(myVirtualFile);
                }
            },
            ModalityState.nonModal(),
            () -> myProject == null || myProject.isDisposed()
        );
    }

    @Override
    public void release() {
        // RangeHighlighter.dispose() requires the EDT.
        // Mirror the same pattern as LineStatusTrackerBase.release() so renderer
        // disposal is always scheduled on the dispatch thread even when release()
        // is called from a background thread (e.g. BaseRevisionLoader).
        LineStatusGutterMarkerRenderer renderer = myGutterRenderer;
        myGutterRenderer = null;
        if (renderer != null) {
            if (myApplication.isDispatchThread()) {
                renderer.dispose();
            }
            else {
                myApplication.invokeLater(renderer::dispose);
            }
        }
        super.release();
    }

    private class LocalDocumentTrackerHandler implements DocumentTracker.Handler {
        @Override
        public void afterBulkRangeChange(boolean isDirty) {
            if (getBlocks().isEmpty() && isOperational()) {
                fireFileUnchanged();
            }
        }
    }

    private class MyInnerRangesDocumentTrackerHandler extends InnerRangesDocumentTrackerHandler {
        @Override
        protected boolean isDetectWhitespaceChangedLines() {
            return myMode == Mode.SMART;
        }

        @Override
        protected @Nullable List<VcsRange.InnerRange> getInnerRanges(DocumentTracker.Block block) {
            return getOurData(block).getInnerRanges();
        }

        @Override
        protected void setInnerRanges(DocumentTracker.Block block, @Nullable List<VcsRange.InnerRange> innerRanges) {
            getOurData(block).setInnerRanges(innerRanges);
        }
    }

    protected interface LocalBlockData extends DocumentTracker.BlockData {
        @Nullable List<VcsRange.InnerRange> getInnerRanges();

        void setInnerRanges(@Nullable List<VcsRange.InnerRange> innerRanges);
    }
}
