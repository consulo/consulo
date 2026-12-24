// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.language.editor.impl.internal.intention.preview;

import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.EditorGutterComponentEx;
import consulo.codeEditor.EditorSettings;
import consulo.codeEditor.LineNumberConverter;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.MarkupModel;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributesKey;
import consulo.diff.DiffColors;
import consulo.document.Document;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.editor.ui.EditorBoxStyle;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.PseudoComponent;
import consulo.ui.Separator;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The changed pieces of a file one under another, each in an editor of its own, with a line between them.
 */
final class IntentionPreviewEditorsPanel implements PseudoComponent {
    /**
     * The longest line an editor is made wide enough for; a longer one is scrolled.
     */
    private static final int MAX_COLUMNS = 100;
    /**
     * Room left after the longest line.
     */
    private static final int ADDITIONAL_COLUMNS = 4;
    /**
     * Room of the line numbers beside their digits.
     */
    private static final int GUTTER_COLUMNS = 4;
    private static final int TAB_COLUMNS = 4;

    private final VerticalLayout myPanel;

    @RequiredUIAccess
    IntentionPreviewEditorsPanel(List<EditorBox> editors) {
        myPanel = VerticalLayout.create(Space.NONE);
        for (int index = 0; index < editors.size(); index++) {
            myPanel.add(editors.get(index));
            if (index < editors.size() - 1) {
                myPanel.add(Separator.horizontal());
            }
        }
        // an editor does not have to fill the panel, and what it leaves is not told apart from it
        myPanel.setBackgroundColor(EditorColorsManager.getInstance().getGlobalScheme().getDefaultBackground());
        myPanel.paddingBuilder().allSet(Space.SMALL).apply();
    }

    @Override
    public Component getComponent() {
        return myPanel;
    }

    @RequiredUIAccess
    static List<EditorBox> createEditors(Project project, @Nullable IntentionPreviewDiffResult result) {
        if (result == null) {
            return List.of();
        }

        List<IntentionPreviewDiffResult.DiffInfo> diffs = result.getDiffs();
        if (diffs.isEmpty()) {
            return List.of();
        }

        int maxLine = 0;
        for (IntentionPreviewDiffResult.DiffInfo diff : diffs) {
            maxLine = Math.max(maxLine, diff.startLine() == -1 ? 0 : diff.startLine() + diff.length());
        }
        int visibleLength = getVisibleLength(diffs, maxLine);

        List<EditorBox> editors = new ArrayList<>(diffs.size());
        for (IntentionPreviewDiffResult.DiffInfo diff : diffs) {
            editors.add(createEditor(project, diff, maxLine, visibleLength));
        }
        return editors;
    }

    /**
     * The width all the editors get, in characters, so that they end at the same place: the longest line of them
     * all, and the line numbers when any of them shows them.
     */
    private static int getVisibleLength(List<IntentionPreviewDiffResult.DiffInfo> diffs, int maxLine) {
        int longestLine = 0;
        boolean lineNumbersShown = false;
        for (IntentionPreviewDiffResult.DiffInfo diff : diffs) {
            longestLine = Math.max(longestLine, getLongestLine(diff.fileText()));
            lineNumbersShown |= diff.startLine() != -1;
        }
        int gutterColumns = lineNumbersShown ? String.valueOf(maxLine).length() + GUTTER_COLUMNS : 0;
        return Math.min(longestLine, MAX_COLUMNS) + ADDITIONAL_COLUMNS + gutterColumns;
    }

    private static int getLongestLine(String text) {
        int longestLine = 0;
        int line = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                longestLine = Math.max(longestLine, line);
                line = 0;
            }
            else {
                line += c == '\t' ? TAB_COLUMNS : 1;
            }
        }
        return Math.max(longestLine, line);
    }

    @RequiredUIAccess
    private static EditorBox createEditor(Project project, IntentionPreviewDiffResult.DiffInfo diff, int maxLine, int visibleLength) {
        Document document = EditorFactory.getInstance().createDocument(diff.fileText());
        boolean scrolled = getLongestLine(diff.fileText()) > MAX_COLUMNS;

        // the editor of a box lives only while the box is shown, and the box is shown again each time its item is
        // selected - so all that makes the editor a preview is done by the customization, for each editor anew
        EditorBox editor = project.getApplication().getInstance(EditorBoxBuilderFactory.class).create(project)
            .document(document)
            .fileType(diff.fileType())
            .viewer()
            .multiline()
            .editorFont()
            .customize(editorEx -> customizeEditor(editorEx, diff, maxLine, scrolled))
            .build();
        editor.addStyle(EditorBoxStyle.INPLACE);
        editor.setVisibleLength(visibleLength);
        return editor;
    }

    private static void customizeEditor(EditorEx editor, IntentionPreviewDiffResult.DiffInfo diff, int maxLine, boolean scrolled) {
        int lineShift = diff.startLine();

        editor.setRendererMode(true);
        editor.setCaretEnabled(false);
        editor.setVerticalScrollbarVisible(false);
        editor.setHorizontalScrollbarVisible(scrolled);

        EditorSettings settings = editor.getSettings();
        settings.setLineNumbersShown(lineShift != -1);
        settings.setCaretRowShown(false);
        settings.setLineMarkerAreaShown(false);
        settings.setFoldingOutlineShown(false);
        settings.setAdditionalLinesCount(0);
        settings.setRightMarginShown(false);
        settings.setUseSoftWraps(false);
        settings.setAdditionalPageAtBottom(false);
        settings.setShowIntentionBulb(false);

        editor.setBackgroundColor(EditorColorsManager.getInstance().getGlobalScheme().getDefaultBackground());
        EditorColorsScheme colorsScheme = editor.getColorsScheme();
        colorsScheme.setColor(EditorColors.LINE_NUMBER_ON_CARET_ROW_COLOR, colorsScheme.getColor(EditorColors.LINE_NUMBERS_COLOR));

        editor.getScrollingModel().disableAnimation();

        EditorGutterComponentEx gutter = editor.getGutterComponentEx();
        gutter.setPaintBackground(false);
        if (lineShift != -1) {
            gutter.setLineNumberConverter(new LineNumberConverter() {
                @Override
                public Integer convert(Editor editor, int lineNumber) {
                    return lineNumber + lineShift;
                }

                @Override
                public Integer getMaxLineNumber(Editor editor) {
                    return maxLine;
                }
            });
        }

        MarkupModel markupModel = editor.getMarkupModel();
        int textLength = editor.getDocument().getTextLength();
        for (IntentionPreviewDiffResult.Fragment fragment : diff.fragments()) {
            TextAttributesKey attr = switch (fragment.type()) {
                case UPDATED -> DiffColors.DIFF_MODIFIED;
                case ADDED -> DiffColors.DIFF_INSERTED;
                case DELETED -> DiffColors.DIFF_DELETED;
            };
            int start = Math.min(fragment.start(), textLength);
            int end = Math.min(fragment.end(), textLength);
            if (start < end) {
                markupModel.addRangeHighlighter(attr, start, end, HighlighterLayer.ERROR + 1, HighlighterTargetArea.EXACT_RANGE);
            }
        }
    }
}
