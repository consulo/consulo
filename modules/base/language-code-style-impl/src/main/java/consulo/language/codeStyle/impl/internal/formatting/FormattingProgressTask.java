/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package consulo.language.codeStyle.impl.internal.formatting;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.SequentialModalProgressTask;
import consulo.application.progress.SequentialTask;
import consulo.document.Document;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.language.codeStyle.internal.FormattingProgressCallback;
import consulo.language.codeStyle.internal.LeafBlockWrapper;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.ProjectUndoManager;
import consulo.undoRedo.UndoManager;
import consulo.util.collection.Maps;
import consulo.util.collection.Sets;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collection;
import java.util.concurrent.ConcurrentMap;

/**
 * Formatting progressable task.
 *
 * @author Denis Zhdanov
 * @since 2011-02-10
 */
public class FormattingProgressTask extends SequentialModalProgressTask implements FormattingProgressCallback {
    /**
     * Holds flag that indicates whether formatting was cancelled by end-user or not.
     */
    public static final ThreadLocal<Boolean> FORMATTING_CANCELLED_FLAG = new ThreadLocal<>() {
        @Override
        protected Boolean initialValue() {
            return false;
        }
    };

    /**
     * Holds max allowed progress bar value (defined at ProgressWindow.MyDialog.initDialog()).
     */
    private static final double MAX_PROGRESS_VALUE = 1;
    private static final double TOTAL_WEIGHT;

    static {
        double weight = 0;
        for (FormattingStateId state : FormattingStateId.values()) {
            weight += state.getProgressWeight();
        }
        TOTAL_WEIGHT = weight;
    }

    private final ConcurrentMap<EventType, Collection<Runnable>> myCallbacks = Maps.newConcurrentHashMap();

    private final WeakReference<VirtualFile> myFile;
    private final WeakReference<Document> myDocument;
    private final int myFileTextLength;


    private FormattingStateId myLastState = FormattingStateId.WRAPPING_BLOCKS;
    private long myDocumentModificationStampBefore = -1;

    private int myBlocksToModifyNumber;
    private int myModifiedBlocksNumber;

    @RequiredReadAction
    public FormattingProgressTask(@Nullable Project project, PsiFile file, Document document) {
        super(project, getTitle(file));
        myFile = new WeakReference<>(file.getVirtualFile());
        myDocument = new WeakReference<>(document);
        myFileTextLength = file.getTextLength();
        addCallback(EventType.CANCEL, new MyCancelCallback());
    }

    private static LocalizeValue getTitle(PsiFile file) {
        VirtualFile virtualFile = file.getOriginalFile().getVirtualFile();
        if (virtualFile == null) {
            return CodeInsightLocalize.reformatProgressCommonText();
        }
        else {
            return CodeInsightLocalize.reformatProgressFileWithKnownNameText(virtualFile.getName());
        }
    }

    @Override
    protected void prepare(SequentialTask task) {
        // as the iterations, the Swing thread has no read access when another frontend is used
        Application.get().invokeAndWait(() -> {
            Document document = myDocument.get();
            if (document != null) {
                myDocumentModificationStampBefore = document.getModificationStamp();
            }
            task.prepare();
        });
    }

    @Override
    public boolean addCallback(EventType eventType, Runnable callback) {
        return getCallbacks(eventType).add(callback);
    }

    @RequiredUIAccess
    @Override
    public void onSuccess() {
        super.onSuccess();
        for (Runnable callback : getCallbacks(EventType.SUCCESS)) {
            callback.run();
        }
    }

    @Override
    @RequiredUIAccess
    public void onCancel() {
        super.onCancel();
        for (Runnable callback : getCallbacks(EventType.CANCEL)) {
            callback.run();
        }
    }

    private Collection<Runnable> getCallbacks(EventType eventType) {
        Collection<Runnable> result = myCallbacks.get(eventType);
        if (result == null) {
            Collection<Runnable> candidate = myCallbacks.putIfAbsent(eventType, result = Sets.newConcurrentHashSet());
            if (candidate != null) {
                result = candidate;
            }
        }
        return result;
    }

    @Override
    public void afterWrappingBlock(LeafBlockWrapper wrapped) {
        update(FormattingStateId.WRAPPING_BLOCKS, MAX_PROGRESS_VALUE * wrapped.getEndOffset() / myFileTextLength);
    }

    @Override
    public void afterProcessingBlock(LeafBlockWrapper block) {
        update(FormattingStateId.PROCESSING_BLOCKS, MAX_PROGRESS_VALUE * block.getEndOffset() / myFileTextLength);
    }

    @Override
    public void beforeApplyingFormatChanges(Collection<LeafBlockWrapper> modifiedBlocks) {
        myBlocksToModifyNumber = modifiedBlocks.size();
        updateTextIfNecessary(FormattingStateId.APPLYING_CHANGES);
        setCancelText(CodeStyleLocalize.actionStop());
    }

    @Override
    public void afterApplyingChange(LeafBlockWrapper block) {
        if (myModifiedBlocksNumber++ >= myBlocksToModifyNumber) {
            return;
        }

        update(FormattingStateId.APPLYING_CHANGES, MAX_PROGRESS_VALUE * myModifiedBlocksNumber / myBlocksToModifyNumber);
    }

    /**
     * Updates current progress state if necessary.
     *
     * @param state          current state
     * @param completionRate completion rate of the given state. Is assumed to belong to <code>[0; 1]</code> interval
     */
    private void update(FormattingStateId state, double completionRate) {
        ProgressIndicator indicator = getIndicator();
        if (indicator == null) {
            return;
        }

        updateTextIfNecessary(state);

        myLastState = state;
        double newFraction = 0;
        for (FormattingStateId prevState : state.getPreviousStates()) {
            newFraction += MAX_PROGRESS_VALUE * prevState.getProgressWeight() / TOTAL_WEIGHT;
        }
        newFraction += completionRate * state.getProgressWeight() / TOTAL_WEIGHT;

        // We don't bother about imprecise floating point arithmetic here because that is enough for progress representation.
        double currentFraction = indicator.getFraction();
        if (newFraction - currentFraction < MAX_PROGRESS_VALUE / 100) {
            return;
        }

        indicator.setFraction(newFraction);
    }

    private void updateTextIfNecessary(FormattingStateId currentState) {
        ProgressIndicator indicator = getIndicator();
        if (myLastState != currentState && indicator != null) {
            indicator.setText(currentState.getDescription());
        }
    }

    private class MyCancelCallback implements Runnable {
        @Override
        public void run() {
            FORMATTING_CANCELLED_FLAG.set(true);
            VirtualFile file = myFile.get();
            Document document = myDocument.get();
            if (file == null || document == null || myDocumentModificationStampBefore < 0) {
                return;
            }
            Project project = (Project) FormattingProgressTask.this.myProject;
            FileEditor editor = FileEditorManager.getInstance(project).getSelectedEditor(file);
            if (editor == null) {
                return;
            }

            UndoManager manager = ProjectUndoManager.getInstance(project);
            while (manager.isUndoAvailable(editor) && document.getModificationStamp() != myDocumentModificationStampBefore) {
                manager.undo(editor);
            }
        }
    }
}
