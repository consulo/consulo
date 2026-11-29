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
package consulo.lsp.server.impl.internal.feature;

import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.codeEditor.Editor;
import consulo.dataContext.DataContext;
import consulo.document.Document;
import consulo.language.editor.completion.lookup.LookupElement;
import consulo.language.editor.completion.lookup.LookupElementPresentation;
import consulo.language.editor.completion.lookup.LookupEx;
import consulo.language.editor.completion.lookup.LookupManager;
import consulo.language.editor.template.LiveTemplateLookupElement;
import consulo.language.editor.template.Template;
import consulo.language.editor.template.TemplateSettings;
import consulo.language.psi.PsiDocumentManager;
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.LspImageExporter;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.document.LspPositions;
import consulo.lsp.server.impl.internal.protocol.CompletionItem;
import consulo.lsp.server.impl.internal.protocol.CompletionList;
import consulo.lsp.server.impl.internal.protocol.CompletionParams;
import consulo.lsp.server.impl.internal.protocol.Range;
import consulo.lsp.server.impl.internal.protocol.TextEdit;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.IdeActions;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Asks for completion the way a user does: the caret of the editor is put at the position and the completion action
 * is invoked. What the lookup then holds is answered, and the lookup is closed without choosing anything.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspCompletionHandler {
    private static final String PLACE = "LSP";
    private static final int SNIPPET_FORMAT = 2;
    private static final long POLL_MILLIS = 25;
    private static final int MAX_POLLS = 200;
    private static final int POLLS_WITHOUT_LOOKUP = 40;

    private final LspDocumentManager myDocumentManager;
    private final @Nullable LspImageExporter myImageExporter;

    public LspCompletionHandler(LspDocumentManager documentManager, @Nullable LspImageExporter imageExporter) {
        myDocumentManager = documentManager;
        myImageExporter = imageExporter;
    }

    public CompletableFuture<CompletionList> handle(CompletionParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(new CompletionList());
        }

        Project project = openDocument.getProject();
        return LspActions.run(project, Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> invoke(openDocument, params))))
            .thenCompose(invoked -> {
                CompletableFuture<CompletionList> result = new CompletableFuture<>();
                if (invoked) {
                    poll(openDocument, result, 0);
                }
                else {
                    result.complete(new CompletionList());
                }
                return result;
            });
    }

    @RequiredUIAccess
    private static Boolean invoke(LspOpenDocument openDocument, CompletionParams params) {
        Project project = openDocument.getProject();
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return Boolean.FALSE;
        }

        Document document = editor.getDocument();
        PsiDocumentManager.getInstance(project).commitDocument(document);

        LookupEx previous = LookupManager.getActiveLookup(editor);
        if (previous != null) {
            previous.hideLookup(false);
        }

        editor.getCaretModel().moveToOffset(LspPositions.toOffset(document, params.position));

        AnAction action = ActionManager.getInstance().getAction(IdeActions.ACTION_CODE_COMPLETION);
        if (action == null) {
            return Boolean.FALSE;
        }

        DataContext dataContext = DataContext.builder()
            .add(Project.KEY, project)
            .add(Editor.KEY, editor)
            .add(VirtualFile.KEY, openDocument.getFile())
            .build();
        action.actionPerformed(AnActionEvent.createFromAnAction(action, null, PLACE, dataContext));
        return Boolean.TRUE;
    }

    private void poll(LspOpenDocument openDocument, CompletableFuture<CompletionList> result, int attempt) {
        AppExecutorUtil.getAppScheduledExecutorService().schedule(
            () -> LspActions.run(
                openDocument.getProject(),
                Coroutine.first(UIAction.<Object, Optional<CompletionList>>apply(ignored -> collect(openDocument, attempt)))
            ).whenComplete((list, error) -> {
                if (error != null) {
                    result.completeExceptionally(error);
                }
                else if (list.isPresent()) {
                    result.complete(list.get());
                }
                else {
                    poll(openDocument, result, attempt + 1);
                }
            }),
            POLL_MILLIS,
            TimeUnit.MILLISECONDS
        );
    }

    @RequiredUIAccess
    private static @Nullable Template findTemplate(String key) {
        for (Template template : TemplateSettings.getInstance().getTemplates(key)) {
            if (!template.isDeactivated()) {
                return template;
            }
        }
        return null;
    }

    @RequiredUIAccess
    private Optional<CompletionList> collect(LspOpenDocument openDocument, int attempt) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return Optional.of(new CompletionList());
        }

        LookupEx lookup = LookupManager.getActiveLookup(editor);
        if (lookup == null) {
            return attempt >= POLLS_WITHOUT_LOOKUP ? Optional.of(new CompletionList()) : Optional.empty();
        }

        if (lookup.isCalculating() && attempt < MAX_POLLS) {
            return Optional.empty();
        }

        Document document = editor.getDocument();
        Range range = new Range();
        range.start = LspPositions.toPosition(document, Math.min(lookup.getLookupStart(), document.getTextLength()));
        range.end = LspPositions.toPosition(document, editor.getCaretModel().getOffset());

        CompletionList list = new CompletionList();
        int index = 0;
        for (LookupElement element : lookup.getItems()) {
            LookupElementPresentation presentation = new LspLookupElementPresentation();
            element.renderElement(presentation);

            String lookupString = element.getLookupString();
            String snippet = null;
            String itemText = presentation.getItemText();

            CompletionItem item = new CompletionItem();
            item.label = itemText == null || itemText.isEmpty() ? lookupString : itemText;
            item.detail = presentation.getTypeText();
            Image icon = presentation.getIcon();
            LspImageExporter imageExporter = myImageExporter;
            String color = null;
            if (icon != null && imageExporter != null) {
                item.consuloIcon = imageExporter.toKey(icon);
                if (item.consuloIcon == null) {
                    color = imageExporter.toColor(icon);
                }
            }

            if (item.consuloIcon != null) {
                item.kind = LspIconKinds.toKind(item.consuloIcon);
            }
            else if (color != null) {
                item.kind = LspIconKinds.COLOR;
                item.documentation = color;
            }
            else if (presentation.isItemTextBold()) {
                item.kind = LspIconKinds.KEYWORD;
            }

            Template template = element instanceof LiveTemplateLookupElement ? findTemplate(lookupString) : null;
            if (template != null) {
                item.kind = LspIconKinds.SNIPPET;
                item.insertTextFormat = SNIPPET_FORMAT;
                snippet = LspSnippets.toSnippet(template);
                String description = template.getDescription();
                if (description != null && !description.isEmpty()) {
                    item.detail = description;
                }
            }

            if (item.kind == null) {
                item.kind = LspIconKinds.TEXT;
            }
            item.sortText = String.format("%05d", index++);
            item.filterText = lookupString;
            item.textEdit = new TextEdit(range, snippet != null ? snippet : lookupString);
            list.items.add(item);
        }

        lookup.hideLookup(false);
        return Optional.of(list);
    }
}
