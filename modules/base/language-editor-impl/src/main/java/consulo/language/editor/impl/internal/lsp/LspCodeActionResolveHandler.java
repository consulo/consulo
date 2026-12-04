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
import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.language.editor.impl.internal.intention.ShowIntentionActionsHandler;
import consulo.language.editor.internal.intention.CachedIntentions;
import consulo.language.editor.internal.intention.IntentionActionWithTextCaching;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspCodeActionProvider;
import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import consulo.lsp.server.protocol.Command;
import consulo.lsp.server.protocol.Position;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Runs an offered action. What it changes, at once or later, reaches the client the way any change the server makes does:
 * pushed to it for the documents it has open, saved for the others. The answer carries no edit of its own.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspCodeActionResolveHandler implements LspMethodHandler<CodeAction> {
    // a command of the client: moves the caret to the position of the document and starts a rename there
    private static final String RENAME_AT_COMMAND = "consulo.renameAt";

    @Override
    public String getMethod() {
        return "codeAction/resolve";
    }

    @Override
    public Class<CodeAction> getParamsClass() {
        return CodeAction.class;
    }

    @Override
    public CompletableFuture<CodeAction> handle(LspRequestContext context, CodeAction params) {
        CodeActionData data = params.data;
        if (data == null) {
            return CompletableFuture.completedFuture(params);
        }

        LspDocument openDocument = context.findDocument(data.uri);
        Editor editor = openDocument == null ? null : openDocument.getEditor();
        if (openDocument == null || editor == null) {
            return CompletableFuture.failedFuture(new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The document is not open"));
        }
        if (openDocument.getVersion() != data.version) {
            return CompletableFuture.failedFuture(new LspResponseException(LspErrorCodes.CONTENT_MODIFIED, "The document has changed"));
        }

        Project project = openDocument.getProject();
        String providerId = data.provider;
        String key = data.key;
        if (providerId != null && key != null) {
            LspCodeActionProvider provider = Application.get().getExtensionPoint(LspCodeActionProvider.class)
                .findFirstSafe(it -> providerId.equals(it.getId()));
            if (provider == null) {
                return CompletableFuture.failedFuture(gone());
            }
            return LspActions.run(project, Coroutine.first(UIAction.<Object, @Nullable Position>apply(ignored -> {
                LspIntentions.select(project, editor, data.range);
                int renameOffset = provider.perform(openDocument, editor, key);
                return renameOffset < 0 ? null : LspPositions.toPosition(editor.getDocument(), renameOffset);
            })))
                // the rename refers to the changed text, so the answer waits for the client to have it
                .thenCompose(renameAt -> context.whenEditsApplied().thenApply(ignored -> {
                    if (renameAt != null) {
                        Command command = new Command();
                        command.title = "Rename";
                        command.command = RENAME_AT_COMMAND;
                        command.arguments = List.of(openDocument.getUri(), renameAt);
                        params.command = command;
                    }
                    return params;
                }));
        }

        return LspActions.run(
            project,
            LspIntentions.collect(project, editor, data.range)
                .then(UIAction.<Optional<CachedIntentions>, CodeAction>apply(cached -> {
                    CachedIntentions intentions = cached.orElseThrow(LspCodeActionResolveHandler::gone);
                    IntentionActionWithTextCaching action = find(LspIntentions.codeActions(intentions), data.index, params.title);
                    invoke(intentions, editor, action);
                    return params;
                }))
        );
    }

    private static IntentionActionWithTextCaching find(List<IntentionActionWithTextCaching> actions, int index, String title) {
        if (index >= 0 && index < actions.size() && actions.get(index).getText().get().equals(title)) {
            return actions.get(index);
        }
        for (IntentionActionWithTextCaching action : actions) {
            if (action.getText().get().equals(title)) {
                return action;
            }
        }
        throw gone();
    }

    private static LspResponseException gone() {
        return new LspResponseException(LspErrorCodes.CONTENT_MODIFIED, "The action is not available anymore");
    }

    @RequiredUIAccess
    private static void invoke(CachedIntentions intentions, Editor editor, IntentionActionWithTextCaching action) {
        ShowIntentionActionsHandler.chooseActionAndInvoke(intentions.getFile(), editor, action.getAction(), action.getText().get());
    }
}
