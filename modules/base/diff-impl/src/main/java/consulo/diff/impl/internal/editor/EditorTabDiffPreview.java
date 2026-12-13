// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.diff.impl.internal.editor;

import consulo.application.util.ListSelection;
import consulo.diff.DiffDialogHints;
import consulo.diff.DiffEditorTabFilesManager;
import consulo.diff.DiffEditorViewer;
import consulo.diff.DiffPreview;
import consulo.diff.DiffViewerVirtualFile;
import consulo.diff.DiffVirtualFileWithTabName;
import consulo.diff.chain.DiffRequestProducer;
import consulo.diff.impl.internal.external.ExternalDiffTool;
import consulo.diff.localize.DiffLocalize;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;
import consulo.util.collection.Lists;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public abstract class EditorTabDiffPreview implements Disposable, DiffPreview {
    protected final Project myProject;

    private boolean myIsDisposed;

    private final VirtualFile myPreviewFile;

    private final List<CompletableFuture<?>> myOpenRequests = Lists.newLockFreeCopyOnWriteList();

    public EditorTabDiffPreview(Project project) {
        myProject = project;
        myPreviewFile = new TabPreviewDiffVirtualFile(this);
    }

    public abstract boolean hasContent();

    @RequiredUIAccess
    protected abstract DiffEditorViewer createViewer();

    protected abstract @Nullable ListSelection<? extends DiffRequestProducer> collectDiffProducers(boolean selectedOnly);

    protected abstract @Nullable String getEditorTabName(@Nullable DiffEditorViewer processor);

    public Project getProject() {
        return myProject;
    }

    public boolean isDisposed() {
        return myIsDisposed;
    }

    @Override
    public void dispose() {
        myIsDisposed = true;
    }

    public VirtualFile getPreviewFile() {
        return myPreviewFile;
    }

    public boolean isPreviewOpen() {
        return FileEditorManager.getInstance(myProject).isFileOpen(myPreviewFile);
    }

    @Override
    public void closePreview() {
        // a request can open the tab after this call
        for (CompletableFuture<?> request : myOpenRequests) {
            request.cancel(false);
        }
        myOpenRequests.clear();
        DiffPreview.closePreviewFile(myProject, myPreviewFile);
    }

    /**
     * Submits an open request of {@link #getPreviewFile()} and does not wait for the diff viewer.
     * The tab and the focus come later, so {@link #isPreviewOpen()} can give false right after the call.
     * The future gives the editors of the tab. Null means that the preview has no content to show.
     */
    @RequiredUIAccess
    public @Nullable CompletableFuture<List<FileEditor>> requestOpenPreview(boolean requestFocus) {
        if (!hasContent()) {
            return null;
        }
        CompletableFuture<List<FileEditor>> request = submitOpenRequest(requestFocus);
        // closePreview cancels the kept requests
        myOpenRequests.removeIf(CompletableFuture::isDone);
        myOpenRequests.add(request);
        return request;
    }

    /**
     * Creates the open request of {@link #getPreviewFile()}.
     * {@link #requestOpenPreview} keeps the request and cancels it on {@link #closePreview()}.
     */
    @RequiredUIAccess
    protected CompletableFuture<List<FileEditor>> submitOpenRequest(boolean requestFocus) {
        return DiffEditorTabFilesManager.getInstance(myProject).requestShowDiffFile(myPreviewFile, requestFocus);
    }

    /**
     * A cancel of the caller stops the wait alone: the submitted open goes on.
     */
    @Override
    public CompletableFuture<Boolean> openPreview(boolean requestFocus) {
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        myProject.getUIAccess().give(() -> {
            CompletableFuture<List<FileEditor>> request = requestOpenPreview(requestFocus);
            if (request == null) {
                result.complete(false);
                return;
            }
            // the handler absorbs a cancel of the request, which means that the preview closed under the open
            request.whenComplete((editors, error) -> {
                if (request.isCancelled()) {
                    result.complete(false);
                }
                else if (error != null) {
                    result.completeExceptionally(error);
                }
                else {
                    result.complete(true);
                }
            });
        });
        return result;
    }

    @Override
    public void updateDiffAction(AnActionEvent event) {
        Presentation presentation = event.getPresentation();
        presentation.setVisible(event.isFromActionToolbar() || presentation.isEnabled());
    }

    @Override
    @RequiredUIAccess
    public boolean performDiffAction() {
        if (!hasContent()) {
            return false;
        }

        if (ExternalDiffTool.isEnabled()) {
            ListSelection<? extends DiffRequestProducer> diffProducers = collectDiffProducers(true);
            if (diffProducers != null && diffProducers.isEmpty()) {
                diffProducers = collectDiffProducers(false);
            }
            if (showExternalToolIfNeeded(myProject, diffProducers)) {
                return true;
            }
        }

        return requestOpenPreview(true) != null;
    }

    @RequiredUIAccess
    public static boolean showExternalToolIfNeeded(@Nullable Project project,
                                                   @Nullable ListSelection<? extends DiffRequestProducer> diffProducers) {
        if (diffProducers == null || diffProducers.isEmpty()) {
            return false;
        }

        List<? extends DiffRequestProducer> producers = diffProducers.getExplicitSelection();
        return ExternalDiffTool.showIfNeeded(project, producers, DiffDialogHints.DEFAULT);
    }

    private static class TabPreviewDiffVirtualFile extends DiffViewerVirtualFile implements DiffVirtualFileWithTabName {
        private volatile @Nullable EditorTabDiffPreview myPreview;

        private TabPreviewDiffVirtualFile(EditorTabDiffPreview preview) {
            super("TabPreviewDiffVirtualFile");
            myPreview = preview;
            Disposer.register(preview, () -> myPreview = null);
        }

        @Override
        @RequiredUIAccess
        public DiffEditorViewer createViewer(Project project) {
            EditorTabDiffPreview preview = myPreview;
            if (preview == null) {
                throw new IllegalArgumentException("Preview already disposed");
            }
            DiffEditorViewer editorViewer = preview.createViewer();
            Disposer.register(preview, editorViewer);
            return editorViewer;
        }

        @Override
        public String getEditorTabName(Project project, List<FileEditor> editors) {
            DiffEditorViewer viewer = null;
            for (FileEditor editor : editors) {
                if (editor instanceof DiffRequestProcessorEditor processorEditor) {
                    viewer = processorEditor.getProcessor();
                    break;
                }
            }
            EditorTabDiffPreview preview = myPreview;
            String name = preview != null ? preview.getEditorTabName(viewer) : null;
            return name != null ? name : DiffLocalize.labelDefaultDiffEditorTabName().get();
        }

        @Override
        public boolean isValid() {
            return myPreview != null;
        }
    }
}
