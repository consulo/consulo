// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.fileEditor.impl.internal.largeFileEditor.search;

import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.FileEditorOpenResult;
import consulo.fileEditor.LargeFileEditor;
import consulo.fileEditor.impl.internal.largeFileEditor.LargeFileEditorProvider;
import consulo.fileEditor.internal.largeFileEditor.FileDataProviderForSearch;
import consulo.fileEditor.internal.largeFileEditor.SearchResult;
import consulo.fileEditor.localize.FileEditorLocalize;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.MessageBoxes;
import consulo.ui.UIAccess;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

public final class RangeSearchCallbackImpl implements RangeSearchCallback {

    private static final Logger LOG = Logger.getInstance(RangeSearchCallbackImpl.class);

    @Override
    public @Nullable FileDataProviderForSearch getFileDataProviderForSearch(Project project, VirtualFile virtualFile) {
        for (FileEditor fileEditor : FileEditorManager.getInstance(project).getEditors(virtualFile)) {
            if (fileEditor instanceof LargeFileEditor largeFileEditor) {
                return largeFileEditor.getFileDataProviderForSearch();
            }
        }
        return null;
    }

    @Override
    public CompletableFuture<@Nullable FileDataProviderForSearch> openFileDataProviderForSearch(Project project, VirtualFile virtualFile) {
        return FileEditorManager.getInstance(project).openFileAsync(virtualFile, false, true).thenApply(result -> {
            LargeFileEditor largeFileEditor = findLargeFileEditor(result);
            return largeFileEditor == null ? null : largeFileEditor.getFileDataProviderForSearch();
        });
    }

    @Override
    public void showResultInEditor(SearchResult searchResult, Project project, VirtualFile virtualFile) {
        UIAccess uiAccess = UIAccess.current();
        FileEditorManager fileEditorManager = FileEditorManager.getInstance(project);
        // the open also selects the tab of the file if any other is selected
        fileEditorManager.openFileAsync(virtualFile, false, true).whenCompleteAsync((result, error) -> {
            if (project.isDisposed()) {
                return;
            }
            LargeFileEditor largeFileEditor = error == null ? findLargeFileEditor(result) : null;
            if (largeFileEditor == null) {
                MessageBoxes.okWarning(FileEditorLocalize.largeFileEditorMessageCantShowFileInTheEditor())
                    .title(FileEditorLocalize.largeFileEditorTitleShowMatchProblem())
                    .showAsync(project);
                LOG.info("[Large File Editor Subsystem] Can't get LargeFileEditor for showing search result. FilePath="
                    + virtualFile.getPath());
                return;
            }
            largeFileEditor.showSearchResult(searchResult);
            fileEditorManager.setSelectedEditor(virtualFile, LargeFileEditorProvider.PROVIDER_ID);
        }, uiAccess);
    }

    private static @Nullable LargeFileEditor findLargeFileEditor(FileEditorOpenResult result) {
        for (FileEditor fileEditor : result.getEditors()) {
            if (fileEditor instanceof LargeFileEditor largeFileEditor) {
                return largeFileEditor;
            }
        }
        return null;
    }
}
