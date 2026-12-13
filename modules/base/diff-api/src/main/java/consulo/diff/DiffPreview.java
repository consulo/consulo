// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.diff;

import consulo.fileEditor.FileEditorManager;
import consulo.project.Project;
import consulo.ui.ex.action.AnActionEvent;
import consulo.virtualFileSystem.VirtualFile;

import java.util.concurrent.CompletableFuture;

public interface DiffPreview {
    /**
     * Can be called from any context, an implementation switches to the UI thread for its UI work.
     * False means that the preview is not shown.
     */
    CompletableFuture<Boolean> openPreview(boolean requestFocus);

    void closePreview();

    /**
     * Allows overriding 'Show Diff' action availability and presentation
     */
    default void updateDiffAction(AnActionEvent event) {
    }

    /**
     * Allows overriding 'Show Diff' action behavior.
     * For example, by using External Diff Tools when applicable.
     * The call does not wait for the preview to show.
     */
    boolean performDiffAction();

    /**
     * Close all file editors, including not from active splitters, associated with particular {@code previewFile}
     */
    static void closePreviewFile(Project project, VirtualFile previewFile) {
        FileEditorManager.getInstance(project).closeFile(previewFile);
    }
}
