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

import consulo.annotation.access.RequiredReadAction;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.codeEditor.DocumentMarkupModel;
import consulo.codeEditor.markup.GutterIconRenderer;
import consulo.codeEditor.markup.MarkupModelEx;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.document.Document;
import consulo.codeEditor.Editor;
import consulo.document.FileDocumentManager;
import consulo.language.editor.gutter.GutterIconNavigationHandler;
import consulo.language.editor.gutter.LineMarkerInfo;
import consulo.language.psi.PsiElement;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.impl.internal.LspImageExporter;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.protocol.LineMarker;
import consulo.lsp.server.impl.internal.protocol.LineMarkersParams;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ComponentEvent;
import consulo.ui.image.Image;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/**
 * {@code consulo/lineMarkers}: the gutter icons the analysis left on a document - overrides, implementations, runs,
 * recursion - which the client draws in its gutter, the tooltip as their hover.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public class LspLineMarkersHandler {
    private static final Pattern BLOCK_END = Pattern.compile("(?i)<br\\s*/?>|</p>|</div>|</li>|</tr>");
    private static final Pattern NAVIGATE_HINT = Pattern.compile("Press .+ to navigate");

    private final LspDocumentManager myDocumentManager;
    private final @Nullable LspImageExporter myImageExporter;

    public LspLineMarkersHandler(LspDocumentManager documentManager, @Nullable LspImageExporter imageExporter) {
        myDocumentManager = documentManager;
        myImageExporter = imageExporter;
    }

    public CompletableFuture<List<LineMarker>> handle(LineMarkersParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        LspImageExporter imageExporter = myImageExporter;
        if (openDocument == null || imageExporter == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        Project project = openDocument.getProject();
        return LspActions.run(
            project,
            Coroutine.first(ReadLock.<Object, List<LineMarker>>apply(ignored -> collect(openDocument, project, imageExporter)))
        );
    }

    @RequiredReadAction
    private static List<LineMarker> collect(LspOpenDocument openDocument, Project project, LspImageExporter imageExporter) {
        Document document = FileDocumentManager.getInstance().getCachedDocument(openDocument.getFile());
        if (document == null || project.isDisposed()) {
            return List.of();
        }

        MarkupModelEx model = DocumentMarkupModel.forDocument(document, project, false);
        if (model == null) {
            return List.of();
        }

        List<LineMarker> result = new ArrayList<>();
        int textLength = document.getTextLength();
        for (RangeHighlighter highlighter : model.getAllHighlighters()) {
            if (!highlighter.isValid()
                || !(highlighter.getGutterIconRenderer() instanceof LineMarkerInfo.LineMarkerGutterIconRenderer<?> renderer)) {
                continue;
            }

            String icon = toIconKey(renderer, imageExporter);
            if (icon == null) {
                continue;
            }

            LineMarker marker = new LineMarker();
            int start = Math.min(highlighter.getStartOffset(), textLength);
            marker.line = document.getLineNumber(start);
            marker.character = start - document.getLineStartOffset(marker.line);
            marker.icon = icon;
            marker.navigable = renderer.getLineMarkerInfo().getNavigationHandler() != null;
            String tooltip = renderer.getLineMarkerInfo().getLineMarkerTooltip();
            if (tooltip != null) {
                marker.tooltip = toText(tooltip);
            }
            result.add(marker);
        }

        result.sort(Comparator.comparingInt((LineMarker marker) -> marker.line).thenComparingInt(marker -> marker.character));
        return result;
    }

    /**
     * {@code consulo/lineMarkers/navigate}: what a click on the marker does - its navigation handler runs, and where it
     * goes the client follows: a chooser of several targets is a pick list there, a single target opens there.
     *
     * @return whether a marker was found at the place and navigated
     */
    public CompletableFuture<Boolean> navigate(LineMarkersParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> navigate(openDocument, params.line, params.character)))
        );
    }

    @RequiredUIAccess
    @SuppressWarnings("unchecked")
    private static Boolean navigate(LspOpenDocument openDocument, int line, int character) {
        Editor editor = openDocument.getEditor();
        Document document = FileDocumentManager.getInstance().getCachedDocument(openDocument.getFile());
        if (editor == null || editor.isDisposed() || document == null || line >= document.getLineCount()) {
            return Boolean.FALSE;
        }

        int offset = Math.min(document.getLineStartOffset(line) + character, document.getTextLength());
        MarkupModelEx model = DocumentMarkupModel.forDocument(document, openDocument.getProject(), false);
        if (model == null) {
            return Boolean.FALSE;
        }
        for (RangeHighlighter highlighter : model.getAllHighlighters()) {
            if (!highlighter.isValid()
                || highlighter.getStartOffset() != offset
                || !(highlighter.getGutterIconRenderer() instanceof LineMarkerInfo.LineMarkerGutterIconRenderer<?> renderer)) {
                continue;
            }
            LineMarkerInfo<PsiElement> info = (LineMarkerInfo<PsiElement>) renderer.getLineMarkerInfo();
            GutterIconNavigationHandler<PsiElement> handler = info.getNavigationHandler();
            PsiElement element = info.getElement();
            if (handler == null || element == null || !element.isValid()) {
                continue;
            }
            handler.navigate(new ComponentEvent<>(editor.getContentUIComponent()), element);
            return Boolean.TRUE;
        }
        return Boolean.FALSE;
    }

    /**
     * The tooltip as lines of text: its paragraphs and breaks end lines, and the hint of the shortcut which navigates
     * from the icon goes - the client has no such shortcut, the gutter takes no clicks there.
     */
    static @Nullable String toText(String html) {
        String text = StringUtil.stripHtml(BLOCK_END.matcher(html).replaceAll("\n"), false);
        StringBuilder result = new StringBuilder();
        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || NAVIGATE_HINT.matcher(trimmed).matches()) {
                continue;
            }
            if (!result.isEmpty()) {
                result.append('\n');
            }
            result.append(trimmed);
        }
        return result.isEmpty() ? null : result.toString();
    }

    private static @Nullable String toIconKey(GutterIconRenderer renderer, LspImageExporter imageExporter) {
        Image icon = renderer.getIcon();
        return icon == null ? null : imageExporter.toKey(icon);
    }
}
