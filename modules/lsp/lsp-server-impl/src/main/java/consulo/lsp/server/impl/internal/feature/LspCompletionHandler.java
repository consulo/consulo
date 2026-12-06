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
import consulo.language.editor.completion.CompletionService;
import consulo.language.editor.completion.lookup.LookupElement;
import consulo.language.editor.completion.lookup.LookupElementPresentation;
import consulo.language.editor.completion.lookup.LookupEx;
import consulo.language.editor.completion.lookup.LookupManager;
import consulo.language.editor.template.LiveTemplateLookupElement;
import consulo.language.editor.template.Template;
import consulo.language.psi.PsiDocumentManager;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.impl.internal.LspImageExporter;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.protocol.CompletionItem;
import consulo.lsp.server.impl.internal.protocol.CompletionList;
import consulo.lsp.server.impl.internal.protocol.CompletionParams;
import consulo.lsp.server.impl.internal.protocol.TemplateReference;
import consulo.lsp.server.protocol.Position;
import consulo.lsp.server.protocol.Range;
import consulo.lsp.server.protocol.TextEdit;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.image.Image;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Asks for completion the way a user does: the caret of the editor is put at the position and the completion action
 * is invoked. What the lookup then holds is answered, and the lookup is closed without choosing anything.
 * <p>
 * The answer is always incomplete: what Consulo offers depends on the typed prefix, so the client asks again as the
 * user types instead of filtering a stale list. A completion still calculating when the time budget runs out answers
 * what it has so far; a newer completion request makes an older one answer at once.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspCompletionHandler {
    private static final String PLACE = "LSP";
    private static final int SNIPPET_FORMAT = 2;
    private static final long POLL_MILLIS = 25;
    // how long the client waits for a lookup still calculating before it gets what there is so far
    private static final long BUDGET_MILLIS = 500;
    // how long the client waits for a lookup at all: an empty answer makes the client offer words of its own instead
    private static final long NO_LOOKUP_MILLIS = 2000;
    // how often a completion is asked again for the text the client typed on while it ran
    private static final int MAX_RESTARTS = 5;

    /**
     * One completion request as it goes: where the client asked, and the text the lookup was last asked on.
     */
    private static final class Request {
        private final long myGeneration;
        private int myOffset;
        private long myStarted = System.nanoTime();
        private long myStamp;
        private int myRestarts;

        private Request(long generation) {
            myGeneration = generation;
        }
    }

    private final LspDocumentManager myDocumentManager;
    private final @Nullable LspImageExporter myImageExporter;
    // the latest completion request: there is one editor per document, so an older request can only give way
    private final AtomicLong myGeneration = new AtomicLong();

    public LspCompletionHandler(LspDocumentManager documentManager, @Nullable LspImageExporter imageExporter) {
        myDocumentManager = documentManager;
        myImageExporter = imageExporter;
    }

    public CompletableFuture<CompletionList> handle(CompletionParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(new CompletionList());
        }

        Request request = new Request(myGeneration.incrementAndGet());
        Project project = openDocument.getProject();
        return LspActions.run(
                project,
                Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> start(openDocument, request, params.position)))
            )
            .thenCompose(invoked -> {
                CompletableFuture<CompletionList> result = new CompletableFuture<>();
                if (invoked) {
                    poll(openDocument, result, request);
                }
                else {
                    result.complete(new CompletionList());
                }
                return result;
            });
    }

    @RequiredUIAccess
    private static Boolean start(LspOpenDocument openDocument, Request request, Position position) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return Boolean.FALSE;
        }
        request.myOffset = LspPositions.toOffset(editor.getDocument(), position);
        return invoke(openDocument, request, request.myOffset);
    }

    @RequiredUIAccess
    private static Boolean invoke(LspOpenDocument openDocument, Request request, int offset) {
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

        editor.getCaretModel().moveToOffset(Math.min(offset, document.getTextLength()));

        AnAction action = ActionManager.getInstance().getAction(IdeActions.ACTION_CODE_COMPLETION);
        if (action == null) {
            return Boolean.FALSE;
        }

        // the client inserts what the user picks, asking for the variants changes nothing
        editor.putUserData(CompletionService.FORBID_AUTO_INSERT, Boolean.TRUE);

        DataContext dataContext = DataContext.builder()
            .add(Project.KEY, project)
            .add(Editor.KEY, editor)
            .add(VirtualFile.KEY, openDocument.getFile())
            .build();
        action.actionPerformed(AnActionEvent.createFromAnAction(action, null, PLACE, dataContext));
        request.myStamp = document.getModificationStamp();
        request.myStarted = System.nanoTime();
        return Boolean.TRUE;
    }

    private void poll(LspOpenDocument openDocument, CompletableFuture<CompletionList> result, Request request) {
        AppExecutorUtil.getAppScheduledExecutorService().schedule(
            () -> LspActions.run(
                openDocument.getProject(),
                Coroutine.first(UIAction.<Object, Optional<CompletionList>>apply(ignored -> collect(openDocument, request)))
            ).whenComplete((list, error) -> {
                if (error != null) {
                    result.completeExceptionally(error);
                }
                else if (list.isPresent()) {
                    result.complete(list.get());
                }
                else {
                    poll(openDocument, result, request);
                }
            }),
            POLL_MILLIS,
            TimeUnit.MILLISECONDS
        );
    }

    private static @Nullable Template findTemplate(LookupElement element) {
        LiveTemplateLookupElement templateElement = element.as(LiveTemplateLookupElement.class);
        return templateElement == null ? null : templateElement.getTemplate();
    }

    @RequiredUIAccess
    private Optional<CompletionList> collect(LspOpenDocument openDocument, Request request) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return Optional.of(new CompletionList());
        }

        // a newer request owns the lookup now - this one is answered empty and the client asks again anyway
        if (request.myGeneration != myGeneration.get()) {
            return Optional.of(incomplete());
        }

        long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - request.myStarted);
        LookupEx lookup = LookupManager.getActiveLookup(editor);
        if (lookup == null) {
            Document document = editor.getDocument();
            if (document.getModificationStamp() != request.myStamp && request.myRestarts < MAX_RESTARTS) {
                // the client typed on while the completion ran, and a lookup closes when its text changes under it:
                // the completion is asked again for the word as the client has it now
                request.myRestarts++;
                return invoke(openDocument, request, wordEnd(document, request.myOffset))
                    ? Optional.empty()
                    : Optional.of(incomplete());
            }
            return elapsed >= NO_LOOKUP_MILLIS ? Optional.of(incomplete()) : Optional.empty();
        }

        if (lookup.isCalculating() && elapsed < BUDGET_MILLIS) {
            return Optional.empty();
        }

        Document document = editor.getDocument();
        Range range = new Range();
        range.start = LspPositions.toPosition(document, Math.min(lookup.getLookupStart(), document.getTextLength()));
        range.end = LspPositions.toPosition(document, editor.getCaretModel().getOffset());

        CompletionList list = incomplete();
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

            Template template = findTemplate(element);
            if (template != null) {
                item.kind = LspIconKinds.SNIPPET;
                item.insertTextFormat = SNIPPET_FORMAT;
                snippet = LspSnippets.toSnippet(template);
                TemplateReference reference = new TemplateReference();
                reference.key = template.getKey();
                reference.group = template.getGroupName();
                item.consuloTemplate = reference;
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

    /**
     * @return the end of the word the offset is in or before - where the caret of the client is after typing on
     */
    private static int wordEnd(Document document, int offset) {
        CharSequence text = document.getImmutableCharSequence();
        int end = Math.min(offset, text.length());
        while (end < text.length() && Character.isJavaIdentifierPart(text.charAt(end))) {
            end++;
        }
        return end;
    }

    private static CompletionList incomplete() {
        CompletionList list = new CompletionList();
        list.isIncomplete = true;
        return list;
    }
}
