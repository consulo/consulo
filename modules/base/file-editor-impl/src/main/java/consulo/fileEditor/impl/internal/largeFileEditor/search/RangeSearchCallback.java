// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.fileEditor.impl.internal.largeFileEditor.search;

import consulo.fileEditor.internal.largeFileEditor.FileDataProviderForSearch;
import consulo.fileEditor.internal.largeFileEditor.SearchResult;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

public interface RangeSearchCallback {

    /**
     * @return the provider of the editor of the file which is already open, {@code null} when there is none
     */
    @Nullable FileDataProviderForSearch getFileDataProviderForSearch(Project project, VirtualFile virtualFile);

    /**
     * Opens the file in an editor when it is not open yet.
     *
     * @return the provider of the editor of the file, {@code null} when the file has no such editor
     */
    CompletableFuture<@Nullable FileDataProviderForSearch> openFileDataProviderForSearch(Project project, VirtualFile virtualFile);

    void showResultInEditor(SearchResult searchResult, Project project, VirtualFile virtualFile);

}
