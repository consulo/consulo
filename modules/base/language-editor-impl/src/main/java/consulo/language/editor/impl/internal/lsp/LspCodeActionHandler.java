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
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.codeEditor.Editor;
import consulo.language.editor.internal.intention.CachedIntentions;
import consulo.language.editor.internal.intention.IntentionActionWithTextCaching;
import consulo.logging.Logger;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspCodeAction;
import consulo.lsp.server.LspCodeActionProvider;
import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.step.CompletableFutureStep;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Offers the quick fixes and intentions at the start of a range, without their edits: those are made when an action is
 * resolved.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspCodeActionHandler implements LspMethodHandler<CodeActionParams> {
    private static final Logger LOG = Logger.getInstance(LspCodeActionHandler.class);

    @Override
    public String getMethod() {
        return "textDocument/codeAction";
    }

    @Override
    public Class<CodeActionParams> getParamsClass() {
        return CodeActionParams.class;
    }

    @Override
    public CompletableFuture<List<CodeAction>> handle(LspRequestContext context, CodeActionParams params) {
        LspDocument openDocument = context.findDocument(params.textDocument.uri);
        Editor editor = openDocument == null ? null : openDocument.getEditor();
        if (openDocument == null || editor == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        int version = openDocument.getVersion();
        Project project = openDocument.getProject();
        return LspActions.run(
            project,
            LspIntentions.collect(project, editor, params.range)
                .then(ReadLock.<Optional<CachedIntentions>, List<CodeAction>>apply(
                    cached -> cached.map(intentions -> toCodeActions(intentions, openDocument, version, params)).orElse(List.of())
                ))
                .then(UIAction.<List<CodeAction>, CompletableFuture<List<CodeAction>>>apply(
                    intentions -> withProvided(intentions, openDocument, editor, version, params)
                ))
                .then(CompletableFutureStep.<CompletableFuture<List<CodeAction>>, List<CodeAction>>await(future -> future))
        );
    }

    /**
     * @return the intentions followed by what the {@link LspCodeActionProvider}s offer at the caret and the selection
     */
    @RequiredUIAccess
    private static CompletableFuture<List<CodeAction>> withProvided(
        List<CodeAction> intentions,
        LspDocument openDocument,
        Editor editor,
        int version,
        CodeActionParams params
    ) {
        List<CompletableFuture<List<CodeAction>>> provided = new ArrayList<>();
        for (LspCodeActionProvider provider : Application.get().getExtensionList(LspCodeActionProvider.class)) {
            CompletableFuture<List<LspCodeAction>> actions;
            try {
                actions = provider.collect(openDocument, editor);
            }
            catch (Throwable e) {
                LOG.error("Code actions of " + provider.getId() + " failed", e);
                continue;
            }
            provided.add(actions.handle((list, error) -> {
                if (error != null) {
                    LOG.error("Code actions of " + provider.getId() + " failed", error);
                    return List.of();
                }
                List<CodeAction> result = new ArrayList<>(list.size());
                for (LspCodeAction action : list) {
                    CodeAction codeAction = new CodeAction();
                    codeAction.title = action.title();
                    codeAction.kind = action.kind();

                    CodeActionData data = new CodeActionData();
                    data.uri = openDocument.getUri();
                    data.version = version;
                    data.range = params.range;
                    data.provider = provider.getId();
                    data.key = action.key();
                    codeAction.data = data;
                    result.add(codeAction);
                }
                return result;
            }));
        }

        return CompletableFuture.allOf(provided.toArray(CompletableFuture[]::new)).thenApply(ignored -> {
            List<CodeAction> all = new ArrayList<>(intentions);
            for (CompletableFuture<List<CodeAction>> future : provided) {
                all.addAll(future.join());
            }
            return all;
        });
    }

    private static List<CodeAction> toCodeActions(
        CachedIntentions intentions,
        LspDocument openDocument,
        int version,
        CodeActionParams params
    ) {
        List<IntentionActionWithTextCaching> actions = LspIntentions.codeActions(intentions);
        List<CodeAction> result = new ArrayList<>(actions.size());
        for (int i = 0; i < actions.size(); i++) {
            IntentionActionWithTextCaching action = actions.get(i);
            CodeAction codeAction = new CodeAction();
            codeAction.title = action.getText().get();
            codeAction.kind = LspIntentions.isFix(intentions, action) ? CodeAction.QUICK_FIX : CodeAction.REFACTOR;

            CodeActionData data = new CodeActionData();
            data.uri = openDocument.getUri();
            data.version = version;
            data.range = params.range;
            data.index = i;
            codeAction.data = data;
            result.add(codeAction);
        }
        return result;
    }
}
