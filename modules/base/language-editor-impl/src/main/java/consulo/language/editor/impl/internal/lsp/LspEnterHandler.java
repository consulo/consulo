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
package consulo.language.editor.impl.internal.lsp;

import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.Editor;
import consulo.codeEditor.action.EditorActionHandler;
import consulo.codeEditor.action.EditorActionManager;
import consulo.dataContext.DataContext;
import consulo.document.Document;
import consulo.language.codeStyle.impl.internal.FormatterBasedIndentAdjuster;
import consulo.language.psi.PsiDocumentManager;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import consulo.lsp.server.LspTextDiff;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.IdeActions;
import consulo.undoRedo.CommandProcessor;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;

import java.util.concurrent.CompletableFuture;

/**
 * Tells what a key which starts a new line does. The handler of the key runs in the editor of the server, with all that
 * languages add to it; what it changed is answered, and the document gets its text back - the client makes the change.
 *
 * @author VISTALL
 * @since 2026-12-08
 */
@ExtensionImpl
public class LspEnterHandler implements LspMethodHandler<EnterParams> {
    private final EditorActionManager myEditorActionManager;

    @Inject
    public LspEnterHandler(EditorActionManager editorActionManager) {
        myEditorActionManager = editorActionManager;
    }

    @Override
    public String getMethod() {
        return "consulo/enter";
    }

    @Override
    public Class<EnterParams> getParamsClass() {
        return EnterParams.class;
    }

    @Override
    public CompletableFuture<EnterResult> handle(LspRequestContext context, EnterParams params) {
        LspDocument openDocument = context.findDocument(params.uri);
        Editor editor = openDocument == null ? null : openDocument.getEditor();
        if (openDocument == null || editor == null) {
            return CompletableFuture.failedFuture(new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The document is not open"));
        }

        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(UIAction.<Object, EnterResult>apply(ignored -> press(openDocument, editor, params)))
        );
    }

    @RequiredUIAccess
    private EnterResult press(LspDocument openDocument, Editor editor, EnterParams params) {
        if (openDocument.getVersion() != params.version) {
            throw new LspResponseException(LspErrorCodes.CONTENT_MODIFIED, "The document was changed since the key was pressed");
        }

        Project project = openDocument.getProject();
        Document document = editor.getDocument();
        String text = document.getText();
        int start = LspPositions.toOffset(document, params.range.start);
        int end = LspPositions.toOffset(document, params.range.end);

        PsiDocumentManager.getInstance(project).commitDocument(document);
        editor.getCaretModel().removeSecondaryCarets();
        editor.getCaretModel().moveToOffset(end);
        if (start == end) {
            editor.getSelectionModel().removeSelection();
        }
        else {
            editor.getSelectionModel().setSelection(start, end);
        }

        DataContext dataContext = DataContext.builder()
            .add(Project.KEY, project)
            .add(Editor.KEY, editor)
            .add(VirtualFile.KEY, openDocument.getFile())
            .build();

        // the indent of the new line is a part of the answer, and would be adjusted in the restored text otherwise
        document.putUserData(FormatterBasedIndentAdjuster.SYNCHRONOUS, Boolean.TRUE);
        try {
            EditorActionHandler handler = myEditorActionManager.getActionHandler(getActionId(params.key));
            CommandProcessor.getInstance().newCommand().project(project).run(() -> handler.execute(editor, null, dataContext));

            String changed = document.getText();
            EnterResult result = new EnterResult();
            result.edits = LspTextDiff.edits(text, changed);
            result.caret = LspPositions.toPosition(changed, editor.getCaretModel().getOffset());
            return result;
        }
        finally {
            document.putUserData(FormatterBasedIndentAdjuster.SYNCHRONOUS, null);
            LspEditorTexts.restore(project, editor, text);
        }
    }

    private static String getActionId(EnterKey key) {
        return switch (key) {
            case enter -> IdeActions.ACTION_EDITOR_ENTER;
            case completeStatement -> IdeActions.ACTION_EDITOR_COMPLETE_STATEMENT;
        };
    }
}
