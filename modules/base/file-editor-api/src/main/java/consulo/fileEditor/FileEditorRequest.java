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
package consulo.fileEditor;

import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

/**
 * What is going to be opened. A request for any {@link VirtualFile} is the input of
 * {@link FileEditorProvider#acceptAsync()}; a provider which opens its own kind of file narrows it with
 * {@link #as(Class)} and gets the typed request back in {@link FileEditorProvider#create(Object)}.
 *
 * @author VISTALL
 * @since 2026-12-13
 */
public record FileEditorRequest<F extends VirtualFile>(Project project, F file) {
    /**
     * @return this request typed by the file class, or {@code null} when the file is of another kind
     */
    public <T extends VirtualFile> @Nullable FileEditorRequest<T> as(Class<T> fileClass) {
        return fileClass.isInstance(file) ? new FileEditorRequest<>(project, fileClass.cast(file)) : null;
    }
}
