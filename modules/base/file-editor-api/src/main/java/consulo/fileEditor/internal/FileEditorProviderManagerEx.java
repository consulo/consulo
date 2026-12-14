/*
 * Copyright 2013-2026 consulo.io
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
package consulo.fileEditor.internal;

import consulo.fileEditor.FileEditorProviderManager;
import consulo.fileEditor.FileEditorRequest;
import consulo.project.Project;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.virtualFileSystem.VirtualFile;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * @author VISTALL
 * @since 2026-12-13
 */
public abstract class FileEditorProviderManagerEx extends FileEditorProviderManager {
    public static FileEditorProviderManagerEx getInstanceEx() {
        return (FileEditorProviderManagerEx) getInstance();
    }

    /**
     * A coroutine which asks every provider whether it opens the file; it is not started by this call. It takes no read
     * lock by itself: only a provider which needs one waits for a running write action.
     *
     * @return the providers which accepted the file, in the order their editors are shown
     */
    public abstract Coroutine<FileEditorRequest<VirtualFile>, List<AcceptedFileEditorProvider<?>>> getProvidersAsync();

    /**
     * Starts {@link #getProvidersAsync()} for the file and returns at once.
     */
    public CompletableFuture<List<AcceptedFileEditorProvider<?>>> findProviders(Project project, VirtualFile file) {
        return getProvidersAsync()
            .runAsync(CoroutineScope.of(project.coroutineContext()), new FileEditorRequest<>(project, file))
            .toFuture();
    }
}
