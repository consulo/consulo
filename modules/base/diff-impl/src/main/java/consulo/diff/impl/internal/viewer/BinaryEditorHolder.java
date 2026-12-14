/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.diff.impl.internal.viewer;

import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.diff.DiffContext;
import consulo.diff.content.DiffContent;
import consulo.diff.content.DocumentContent;
import consulo.diff.content.FileContent;
import consulo.diff.internal.DiffImplUtil;
import consulo.diff.localize.DiffLocalize;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorProvider;
import consulo.fileEditor.TextEditor;
import consulo.fileEditor.internal.AcceptedFileEditorProvider;
import consulo.fileEditor.internal.FileEditorProviderManagerEx;
import consulo.fileEditor.text.TextEditorProvider;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.ui.Component;
import consulo.ui.HasFocus;
import consulo.ui.Label;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.WrappedLayout;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.fileType.UIBasedFileType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

public class BinaryEditorHolder extends EditorHolder {
    protected @Nullable FileEditor myEditor;
    protected @Nullable FileEditorProvider myEditorProvider;

    // only a holder which waits for its editor has a panel: the editor is put into it later
    private final @Nullable WrappedLayout myPanel;
    private final List<Consumer<FileEditor>> myReadyListeners = new ArrayList<>();
    private boolean myDisposed;

    public BinaryEditorHolder(FileEditor editor, FileEditorProvider editorProvider) {
        myEditor = editor;
        myEditorProvider = editorProvider;
        myPanel = null;
    }

    /**
     * A holder of a file whose providers are asked in background: it is shown at once, the editor comes later.
     */
    @RequiredUIAccess
    private BinaryEditorHolder(Project project, VirtualFile file) {
        myPanel = WrappedLayout.create();

        UIAccess uiAccess = UIAccess.current();
        FileEditorProviderManagerEx.getInstanceEx()
            .findProviders(project, file)
            .whenCompleteAsync((providers, error) -> editorFound(error == null ? providers : List.of()), uiAccess);
    }

    @RequiredUIAccess
    private void editorFound(List<AcceptedFileEditorProvider<?>> providers) {
        WrappedLayout panel = myPanel;
        if (myDisposed || panel == null) {
            return;
        }

        if (providers.isEmpty()) {
            panel.set(Label.create(DiffLocalize.diffCanNotShowUnknown()));
            return;
        }

        AcceptedFileEditorProvider<?> accepted = providers.get(0);
        FileEditor editor = accepted.create();
        myEditor = editor;
        myEditorProvider = accepted.provider();
        panel.set(editor.getUIComponent());

        List<Consumer<FileEditor>> listeners = new ArrayList<>(myReadyListeners);
        myReadyListeners.clear();
        for (Consumer<FileEditor> listener : listeners) {
            listener.accept(editor);
        }
    }

    /**
     * @return {@code null} while the providers of the file are asked, and when none of them opens it
     */
    public @Nullable FileEditor getEditor() {
        return myEditor;
    }

    /**
     * Calls the consumer with the editor: at once when it is there, otherwise on the UI thread when it is created. It
     * is not called for a disposed holder, or when nothing opens the file.
     */
    public void whenEditorReady(Consumer<FileEditor> consumer) {
        FileEditor editor = myEditor;
        if (editor != null) {
            consumer.accept(editor);
        }
        else if (!myDisposed) {
            myReadyListeners.add(consumer);
        }
    }

    @Override
    public void dispose() {
        myDisposed = true;
        myReadyListeners.clear();
        FileEditor editor = myEditor;
        FileEditorProvider editorProvider = myEditorProvider;
        if (editor != null && editorProvider != null) {
            editorProvider.disposeEditor(editor);
        }
    }

    @Override
    public Component getComponent() {
        if (myPanel != null) {
            return myPanel;
        }
        return Objects.requireNonNull(myEditor).getUIComponent();
    }

    @Override
    public void installFocusListener(Runnable onFocusGained) {
        whenEditorReady(editor -> {
            if (editor.getUIComponent() instanceof HasFocus focusable) {
                focusable.addFocusListener(event -> onFocusGained.run());
            }
        });
    }

    @Override
    public @Nullable Component getPreferredFocusedComponent() {
        FileEditor editor = myEditor;
        return editor == null ? null : editor.getPreferredFocusedUIComponent();
    }

    //
    // Build
    //

    public static class BinaryEditorHolderFactory extends EditorHolderFactory<BinaryEditorHolder> {
        public static BinaryEditorHolderFactory INSTANCE = new BinaryEditorHolderFactory();

        @Override
        @RequiredUIAccess
        public BinaryEditorHolder create(DiffContent content, DiffContext context) {
            Project project = context.getProject();
            if (content instanceof FileContent fileContent) {
                if (project == null) {
                    project = ProjectManager.getInstance().getDefaultProject();
                }
                return new BinaryEditorHolder(project, fileContent.getFile());
            }
            if (content instanceof DocumentContent documentContent) {
                Document document = documentContent.getDocument();
                Editor editor = DiffImplUtil.createEditor(document, project, true);

                TextEditorProvider provider = TextEditorProvider.getInstance();
                TextEditor fileEditor = provider.getTextEditor(editor);

                Disposer.register(fileEditor, () -> EditorFactory.getInstance().releaseEditor(editor));

                return new BinaryEditorHolder(fileEditor, provider);
            }

            throw new IllegalArgumentException(content.getClass() + " - " + content.toString());
        }

        @Override
        public boolean canShowContent(DiffContent content, DiffContext context) {
            if (content instanceof DocumentContent) {
                return true;
            }
            if (content instanceof FileContent fileContent) {
                // which providers open the file is known only in background: a file nothing opens gets a message
                // instead of an editor, see editorFound()
                VirtualFile file = fileContent.getFile();
                return file.isValid() && !file.isDirectory();
            }
            return false;
        }

        @Override
        public boolean wantShowContent(DiffContent content, DiffContext context) {
            if (content instanceof FileContent) {
                if (content.getContentType() == null) {
                    return false;
                }
                if (content.getContentType().isBinary()) {
                    return true;
                }
                if (content.getContentType() instanceof UIBasedFileType) {
                    return true;
                }
                return false;
            }
            return false;
        }
    }
}
