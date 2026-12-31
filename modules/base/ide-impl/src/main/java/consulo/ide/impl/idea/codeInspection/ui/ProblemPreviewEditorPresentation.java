// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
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
package consulo.ide.impl.idea.codeInspection.ui;

import consulo.codeEditor.EditorColors;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.FoldRegion;
import consulo.codeEditor.ScrollType;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.colorScheme.TextAttributes;
import consulo.diff.impl.internal.util.DiffDrawUtil;
import consulo.diff.impl.internal.viewer.FoldingModelSupport;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.ui.annotation.RequiredUIAccess;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * Highlights the problems in the preview, and if there are several, folds everything which is not near them.
 */
final class ProblemPreviewEditorPresentation {
    private static final int VIEW_ADDITIONAL_OFFSET = 4;
    private static final int SHOWN_LINES_COUNT = 2;

    private ProblemPreviewEditorPresentation() {
    }

    /**
     * @param problems where the problems are in the document
     */
    @RequiredUIAccess
    static void setupFoldingsAndHighlightProblems(EditorEx editor, List<TextRange> problems) {
        Document document = editor.getDocument();
        List<TextRange> ranges = new ArrayList<>();
        for (TextRange problem : problems) {
            // the document may be changed since the problems were read
            if (problem.getEndOffset() <= document.getTextLength()) {
                ranges.add(problem);
            }
        }

        SortedSet<PreviewEditorFoldingRegion> foldingRegions = new TreeSet<>();
        if (ranges.size() > 1) {
            foldingRegions.add(new PreviewEditorFoldingRegion(0, document.getLineCount()));
            for (TextRange range : ranges) {
                makeVisible(foldingRegions, range, document);
            }
        }
        setupFoldings(editor, foldingRegions);

        highlightProblems(editor, ranges);
    }

    @RequiredUIAccess
    private static void highlightProblems(EditorEx editor, List<TextRange> ranges) {
        TextAttributes attributes = editor.getColorsScheme().getAttributes(EditorColors.SEARCH_RESULT_ATTRIBUTES);
        for (TextRange range : ranges) {
            editor.getMarkupModel().addRangeHighlighter(
                range.getStartOffset(),
                range.getEndOffset(),
                HighlighterLayer.SELECTION,
                attributes,
                HighlighterTargetArea.EXACT_RANGE
            );
        }

        if (ranges.size() == 1) {
            Document document = editor.getDocument();
            int endOffset = ranges.getFirst().getEndOffset();
            int offset = Math.min(endOffset + VIEW_ADDITIONAL_OFFSET, document.getLineEndOffset(document.getLineNumber(endOffset)));
            editor.getScrollingModel().scrollTo(editor.offsetToLogicalPosition(offset), ScrollType.CENTER);
        }
        else if (!ranges.isEmpty()) {
            editor.getScrollingModel().scrollTo(editor.offsetToLogicalPosition(0), ScrollType.CENTER_UP);
        }
    }

    @RequiredUIAccess
    private static void setupFoldings(EditorEx editor, SortedSet<PreviewEditorFoldingRegion> foldingRegions) {
        editor.getFoldingModel().runBatchFoldingOperation(() -> {
            editor.getFoldingModel().clearFoldRegions();
            editor.getMarkupModel().removeAllHighlighters();
            for (PreviewEditorFoldingRegion region : foldingRegions) {
                if (region.endLine() - region.startLine() > 1) {
                    FoldRegion currentRegion = FoldingModelSupport.addFolding(editor, region.startLine(), region.endLine(), false);
                    if (currentRegion != null) {
                        DiffDrawUtil.createLineSeparatorHighlighter(
                            editor,
                            editor.getDocument().getLineStartOffset(region.startLine()),
                            editor.getDocument().getLineEndOffset(region.endLine() - 1),
                            () -> currentRegion.isValid() && !currentRegion.isExpanded()
                        );
                    }
                }
            }
        });
    }

    private static void makeVisible(SortedSet<PreviewEditorFoldingRegion> foldingRegions, TextRange toShowRange, Document document) {
        int startLine = Math.max(0, document.getLineNumber(toShowRange.getStartOffset()) - SHOWN_LINES_COUNT);
        int endLine = Math.min(document.getLineCount(), document.getLineNumber(toShowRange.getEndOffset()) + SHOWN_LINES_COUNT + 1);
        for (PreviewEditorFoldingRegion range : new ArrayList<>(foldingRegions)) {
            boolean startInRegion = range.contain(startLine);
            boolean endInRegion = range.contain(endLine);
            if (startInRegion && endInRegion) {
                foldingRegions.remove(range);
                if (range.startLine() != startLine) {
                    foldingRegions.add(new PreviewEditorFoldingRegion(range.startLine(), startLine));
                }
                if (endLine != range.endLine()) {
                    foldingRegions.add(new PreviewEditorFoldingRegion(endLine, range.endLine()));
                }
                return;
            }
            if (startInRegion) {
                foldingRegions.remove(range);
                if (range.startLine() != startLine) {
                    foldingRegions.add(new PreviewEditorFoldingRegion(range.startLine(), startLine));
                }
            }
            if (endInRegion) {
                foldingRegions.remove(range);
                if (endLine != range.endLine()) {
                    foldingRegions.add(new PreviewEditorFoldingRegion(endLine, range.endLine()));
                }
                return;
            }
        }
    }
}
