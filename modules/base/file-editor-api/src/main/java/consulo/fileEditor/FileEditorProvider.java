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
package consulo.fileEditor;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.application.dumb.DumbAware;
import consulo.component.extension.ExtensionPointName;
import consulo.disposer.Disposer;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.VirtualFile;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.function.Function;

/**
 * Should be registered via {@link #EP_FILE_EDITOR_PROVIDER}.
 * <p>
 * Opening is two calls. {@link #acceptAsync()} answers, in background, whether this provider opens the file, and returns
 * what {@link #create(Object)} needs. {@link #create(Object)} builds the editor on the UI thread from that value only.
 *
 * @param <V> what the accept step hands to {@link #create(Object)}: the request (typed by the provider's own file
 *            class when it has one), or data prepared in background
 * @author Anton Katilin
 * @author Vladimir Kondratyev
 * @see DumbAware
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface FileEditorProvider<V> {
    @SuppressWarnings("rawtypes")
    ExtensionPointName<FileEditorProvider> EP_FILE_EDITOR_PROVIDER = ExtensionPointName.create(FileEditorProvider.class);

    @SuppressWarnings("rawtypes")
    Key<FileEditorProvider> KEY = Key.create("com.intellij.fileEditorProvider");

    /**
     * A coroutine which decides whether this provider opens the file; it is not started by this call. It runs in
     * background without a read lock, so a file can be opened while a write action is running. A provider which needs
     * a read lock adds its own step, after the checks which need none: a rejected file must not wait for the lock.
     *
     * @return a coroutine which gives {@code null} when the file is not accepted, otherwise the value for {@link #create(Object)}
     */
    Coroutine<FileEditorRequest<VirtualFile>, @Nullable V> acceptAsync();

    /**
     * Creates the editor from the value of the accept step. UI work only: no read lock and no disk access here.
     */
    @RequiredUIAccess
    FileEditor create(V result);

    /**
     * An accept step which needs no lock.
     */
    @SuppressWarnings("NullAway")
    static <V> Coroutine<FileEditorRequest<VirtualFile>, @Nullable V> acceptIf(Function<FileEditorRequest<VirtualFile>, @Nullable V> check) {
        return Coroutine.first(CodeExecution.apply(check));
    }

    /**
     * An accept step for a provider which opens its own kind of virtual file.
     */
    static <F extends VirtualFile> Coroutine<FileEditorRequest<VirtualFile>, @Nullable FileEditorRequest<F>> acceptFile(Class<F> fileClass) {
        return acceptIf(request -> request.as(fileClass));
    }

    /**
     * Disposes the specified {@code editor}. It is guaranteed that this method is invoked only for editors
     * created with this provider.
     */
    default void disposeEditor(FileEditor editor) {
        Disposer.dispose(editor);
    }

    /**
     * Deserializes state from the specified {@code sourceElement}
     */
    default FileEditorState readState(Element sourceElement, Project project, VirtualFile file) {
        return FileEditorState.INSTANCE;
    }

    /**
     * Serializes state into the specified {@code targetElement}
     */
    default void writeState(FileEditorState state, Project project, Element targetElement) {
    }

    /**
     * @return editor type ID for the editors created with this FileEditorProvider. Each FileEditorProvider should have
     * unique nonnull ID. The ID is used for saving/loading of EditorStates.
     */
    String getEditorTypeId();

    /**
     * @return policy that specifies how editor created via this provider should be opened.
     * @see FileEditorPolicy#NONE
     * @see FileEditorPolicy#HIDE_DEFAULT_EDITOR
     * @see FileEditorPolicy#PLACE_BEFORE_DEFAULT_EDITOR
     */
    default FileEditorPolicy getPolicy() {
        return FileEditorPolicy.HIDE_DEFAULT_EDITOR;
    }
}
