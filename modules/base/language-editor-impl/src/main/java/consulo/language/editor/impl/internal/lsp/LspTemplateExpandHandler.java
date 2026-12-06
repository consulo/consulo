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
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.document.util.TextRange;
import consulo.language.editor.completion.lookup.LookupManager;
import consulo.language.editor.impl.internal.template.TemplateManagerImpl;
import consulo.language.editor.impl.internal.template.TemplateStateImpl;
import consulo.language.editor.template.Template;
import consulo.language.editor.template.TemplateManager;
import consulo.language.editor.template.TemplateSettings;
import consulo.language.psi.PsiDocumentManager;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import consulo.lsp.server.LspTextDiff;
import consulo.lsp.server.protocol.Position;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.util.concurrent.coroutine.Coroutine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Expands a live template the user picked in the client. The template is started in the document of the server, so its
 * variables get the values they have at that place; what it looks like then is answered as a snippet, and the document gets
 * its text back - the client inserts the snippet, and the user goes over the variables there.
 * <p>
 * Variables may follow each other: once the user gave one another value, the client asks again with the values so far, and
 * gets the rest of the template for them.
 *
 * @author VISTALL
 * @since 2026-12-06
 */
@ExtensionImpl
public class LspTemplateExpandHandler implements LspMethodHandler<TemplateExpandParams> {
    /**
     * @param tabStop  the number of the tab stop in the snippet, 0 is where the caret ends up
     * @param name     the name of the variable
     * @param range    where the variable is in the expanded text
     * @param variants what is offered for the variable
     */
    private record Stop(int tabStop, String name, TextRange range, List<String> variants) {
    }

    @Override
    public String getMethod() {
        return "consulo/template/expand";
    }

    @Override
    public Class<TemplateExpandParams> getParamsClass() {
        return TemplateExpandParams.class;
    }

    @Override
    public CompletableFuture<TemplateExpansion> handle(LspRequestContext context, TemplateExpandParams params) {
        LspDocument openDocument = context.findDocument(params.uri);
        Editor editor = openDocument == null ? null : openDocument.getEditor();
        if (openDocument == null || editor == null) {
            return CompletableFuture.failedFuture(new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The document is not open"));
        }

        Project project = openDocument.getProject();
        return LspActions.run(
            project,
            Coroutine.first(UIAction.<Object, TemplateExpansion>apply(ignored -> expand(project, editor, params)))
        );
    }

    @RequiredUIAccess
    private static TemplateExpansion expand(Project project, Editor editor, TemplateExpandParams params) {
        Template template = TemplateSettings.getInstance().getTemplate(params.key, params.group);
        if (template == null) {
            throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "No template " + params.key + " in " + params.group);
        }

        Document document = editor.getDocument();
        String text = document.getText();
        int oldStart = LspPositions.toOffset(document, params.range.start);
        int oldEnd = LspPositions.toOffset(document, params.range.end);

        PsiDocumentManager.getInstance(project).commitDocument(document);
        editor.getCaretModel().moveToOffset(oldEnd);

        TemplateExpansion expansion = new TemplateExpansion();
        expansion.range = params.range;
        RangeMarker before = document.createRangeMarker(0, oldStart);
        RangeMarker after = document.createRangeMarker(oldEnd, text.length());
        try {
            TemplateManagerImpl templateManager = (TemplateManagerImpl) TemplateManager.getInstance(project);
            templateManager.startTemplateWithPrefix(editor, template, oldStart, null, null);
            enterValues(project, editor, params.values);

            // a template with nothing to go over is finished already, its caret is where it ends
            TemplateStateImpl state = TemplateManagerImpl.getTemplateStateImpl(editor);
            List<Stop> stops = state == null || state.isFinished()
                ? List.of(new Stop(0, Template.END, TextRange.from(editor.getCaretModel().getOffset(), 0), List.of()))
                : stops(state);

            String expanded = document.getText();
            int start = before.isValid() ? before.getEndOffset() : oldStart;
            int end = after.isValid() ? after.getStartOffset() : expanded.length() - (text.length() - oldEnd);
            expansion.snippet = toSnippet(expanded, start, end, stops);
            expansion.stops = toStops(expanded, start, params.range.start, stops);
            expansion.additionalEdits = LspTextDiff.edits(text, expanded.substring(0, start) + text.substring(oldStart));
        }
        finally {
            before.dispose();
            after.dispose();
            restore(project, editor, text);
        }
        return expansion;
    }

    /**
     * Goes over the variables as the user did, which makes the template compute the next ones from what was entered.
     */
    @RequiredUIAccess
    private static void enterValues(Project project, Editor editor, Map<String, String> values) {
        Set<String> entered = new HashSet<>();
        while (true) {
            TemplateStateImpl state = TemplateManagerImpl.getTemplateStateImpl(editor);
            if (state == null || state.isFinished()) {
                return;
            }

            String name = state.getTemplate().getVariableNameAt(state.getCurrentVariableNumber());
            String value = values.get(name);
            TextRange range = state.getCurrentVariableRange();
            if (value == null || range == null || !entered.add(name)) {
                return;
            }

            LookupManager.getInstance(project).hideActiveLookup();
            CommandProcessor.getInstance().newCommand()
                .project(project)
                .inWriteAction()
                .run(() -> {
                    editor.getDocument().replaceString(range.getStartOffset(), range.getEndOffset(), value);
                    editor.getCaretModel().moveToOffset(range.getStartOffset() + value.length());
                });
            if (!state.isFinished()) {
                CommandProcessor.getInstance().newCommand().project(project).run(state::nextTab);
            }
        }
    }

    @RequiredUIAccess
    private static void restore(Project project, Editor editor, String text) {
        TemplateStateImpl state = TemplateManagerImpl.getTemplateStateImpl(editor);
        if (state != null) {
            CommandProcessor.getInstance().newCommand().project(project).run(() -> state.gotoEnd(true));
        }

        Document document = editor.getDocument();
        LspTextDiff diff = LspTextDiff.of(document.getText(), text);
        if (diff != null) {
            CommandProcessor.getInstance().newCommand()
                .project(project)
                .inWriteAction()
                .run(() -> document.replaceString(diff.start(), diff.oldEnd(), diff.newFragment()));
        }
    }

    /**
     * The tab stops are numbered in the order the template takes the user over its variables, which is not the one they have
     * in the text.
     */
    @RequiredUIAccess
    private static List<Stop> stops(TemplateStateImpl state) {
        Template template = state.getTemplate();
        List<Stop> stops = new ArrayList<>();
        int tabStop = 0;
        int current = state.getCurrentVariableNumber();
        for (int i = current; i < template.getVariableCount(); i++) {
            if (i == current || state.isTabStop(i)) {
                tabStop++;
                addSegments(state, tabStop, template.getVariableNameAt(i), state.getVariants(i), stops);
            }
        }
        addSegments(state, 0, Template.END, List.of(), stops);
        return stops;
    }

    private static void addSegments(TemplateStateImpl state, int tabStop, String name, List<String> variants, List<Stop> stops) {
        Template template = state.getTemplate();
        for (int i = 0; i < state.getSegmentsCount(); i++) {
            if (name.equals(template.getSegmentName(i))) {
                stops.add(new Stop(tabStop, name, state.getSegmentRange(i), variants));
            }
        }
    }

    private static String toSnippet(String text, int start, int end, List<Stop> stops) {
        List<Stop> ordered = new ArrayList<>(stops);
        ordered.sort(Comparator.comparingInt(stop -> stop.range().getStartOffset()));

        StringBuilder snippet = new StringBuilder();
        Set<Integer> defined = new HashSet<>();
        int position = start;
        for (Stop stop : ordered) {
            TextRange range = stop.range();
            if (range.getStartOffset() < position || range.getEndOffset() > end) {
                continue;
            }
            appendEscaped(snippet, text.substring(position, range.getStartOffset()), "$}\\");
            snippet.append("${").append(stop.tabStop());
            // another place of the same variable repeats the first one
            if (defined.add(stop.tabStop())) {
                appendValue(snippet, range.substring(text), stop.variants());
            }
            snippet.append('}');
            position = range.getEndOffset();
        }
        appendEscaped(snippet, text.substring(position, end), "$}\\");

        // the client indents the lines of a snippet as the line it is inserted in
        return snippet.toString().replace("\n" + indentAt(text, start), "\n");
    }

    /**
     * The value is the first of the choices, as the client starts with that one.
     */
    private static void appendValue(StringBuilder snippet, String value, List<String> variants) {
        Set<String> choices = new LinkedHashSet<>();
        if (!value.isEmpty()) {
            choices.add(value);
        }
        for (String variant : variants) {
            if (!variant.isEmpty() && variant.indexOf('\n') < 0) {
                choices.add(variant);
            }
        }

        if (choices.size() > 1 && value.indexOf('\n') < 0) {
            snippet.append('|');
            boolean first = true;
            for (String choice : choices) {
                if (!first) {
                    snippet.append(',');
                }
                first = false;
                appendEscaped(snippet, choice, ",|\\");
            }
            snippet.append('|');
        }
        else if (!value.isEmpty()) {
            snippet.append(':');
            appendEscaped(snippet, value, "$}\\");
        }
    }

    private static List<TemplateStop> toStops(String text, int start, Position startPosition, List<Stop> stops) {
        List<TemplateStop> result = new ArrayList<>();
        Set<Integer> known = new HashSet<>();
        for (Stop stop : stops) {
            if (stop.tabStop() != 0 && stop.range().getStartOffset() >= start && known.add(stop.tabStop())) {
                TemplateStop templateStop = new TemplateStop();
                templateStop.name = stop.name();
                templateStop.range.start = toPosition(text, start, startPosition, stop.range().getStartOffset());
                templateStop.range.end = toPosition(text, start, startPosition, stop.range().getEndOffset());
                result.add(templateStop);
            }
        }
        return result;
    }

    private static Position toPosition(String text, int start, Position startPosition, int offset) {
        Position position = new Position();
        position.line = startPosition.line;
        position.character = startPosition.character;
        for (int i = start; i < offset; i++) {
            if (text.charAt(i) == '\n') {
                position.line++;
                position.character = 0;
            }
            else {
                position.character++;
            }
        }
        return position;
    }

    private static String indentAt(String text, int offset) {
        int lineStart = text.lastIndexOf('\n', offset - 1) + 1;
        int indentEnd = lineStart;
        while (indentEnd < offset && (text.charAt(indentEnd) == ' ' || text.charAt(indentEnd) == '\t')) {
            indentEnd++;
        }
        return text.substring(lineStart, indentEnd);
    }

    private static void appendEscaped(StringBuilder builder, String text, String escaped) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (escaped.indexOf(c) >= 0) {
                builder.append('\\');
            }
            builder.append(c);
        }
    }
}
