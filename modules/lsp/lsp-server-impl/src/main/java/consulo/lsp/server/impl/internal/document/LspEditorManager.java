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
package consulo.lsp.server.impl.internal.document;

import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.fileEditor.FileEditorManager;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.Window;
import consulo.ui.WindowOptions;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.TraverseUtil;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Opens every document the client has open in an editor on the server, through the file editor manager where that
 * opens one and directly otherwise. An editor that ends up in no window is put
 * into one that is never shown: being in a window is what makes an editor active, and an active editor is what the
 * code analysis runs for.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspEditorManager {
    private final Map<Project, VerticalLayout> myLayouts = new HashMap<>();
    private final Map<Project, Window> myWindows = new HashMap<>();
    private final Set<Editor> myOwnEditors = new HashSet<>();

    @RequiredUIAccess
    public CompletableFuture<Boolean> open(LspOpenDocument openDocument, Document document) {
        if (openDocument.getEditor() != null) {
            return CompletableFuture.completedFuture(Boolean.TRUE);
        }

        UIAccess uiAccess = UIAccess.current();
        return FileEditorManager.getInstance(openDocument.getProject())
            .openFileAsync(openDocument.getFile(), false)
            .handleAsync((result, error) -> {
                opened(openDocument, document, error == null ? result.getTextEditor() : null);
                return Boolean.TRUE;
            }, uiAccess);
    }

    @RequiredUIAccess
    private void opened(LspOpenDocument openDocument, Document document, @Nullable Editor editor) {
        Project project = openDocument.getProject();
        if (project.isDisposed()) {
            return;
        }

        // the client closed the document while its editor was being opened
        if (Disposer.isDisposed(openDocument.getDisposable())) {
            if (editor != null) {
                FileEditorManager.getInstance(project).closeFile(openDocument.getFile());
            }
            return;
        }

        if (openDocument.getEditor() != null) {
            return;
        }

        if (editor != null && editor.isDisposed()) {
            editor = null;
        }

        if (editor == null) {
            editor = EditorFactory.getInstance().createEditor(document, project, openDocument.getFile(), false);
            myOwnEditors.add(editor);
        }
        openDocument.setEditor(editor);

        Component component = editor.getContentUIComponent();
        if (TraverseUtil.getWindowAncestor(component) == null) {
            layout(project).add(component);
        }
    }

    @RequiredUIAccess
    public void close(LspOpenDocument openDocument) {
        Editor editor = openDocument.getEditor();
        if (editor == null) {
            return;
        }
        openDocument.setEditor(null);

        Project project = openDocument.getProject();
        VerticalLayout layout = myLayouts.get(project);
        if (layout != null) {
            layout.remove(editor.getContentUIComponent());
        }

        if (myOwnEditors.remove(editor)) {
            if (!editor.isDisposed()) {
                EditorFactory.getInstance().releaseEditor(editor);
            }
        }
        else {
            FileEditorManager.getInstance(project).closeFile(openDocument.getFile());
        }
    }

    @RequiredUIAccess
    private VerticalLayout layout(Project project) {
        VerticalLayout layout = myLayouts.get(project);
        if (layout == null) {
            layout = VerticalLayout.create();

            Window window = Window.create(project.getName(), WindowOptions.builder().build());
            window.setContent(layout);

            myLayouts.put(project, layout);
            myWindows.put(project, window);
        }
        return layout;
    }
}
