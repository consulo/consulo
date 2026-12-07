// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.folding;

import consulo.application.util.registry.Registry;
import consulo.codeEditor.FoldRegion;
import consulo.codeEditor.FoldingGroup;
import org.jspecify.annotations.Nullable;

import java.text.BreakIterator;

record FoldLimb(
    int startOffset,
    int endOffset,
    String placeholderText,
    @Nullable Long groupId,
    boolean neverExpands,
    boolean isExpanded,
    boolean isCollapsedByDefault
) {
    private static final String PLACEHOLDER_SYMBOL = " ";

    static FoldLimb create(FoldRegion foldRegion) {
        FoldingGroup group = foldRegion.getGroup();
        return new FoldLimb(
            foldRegion.getStartOffset(),
            foldRegion.getEndOffset(),
            createPlaceholderText(foldRegion.getPlaceholderText()),
            group == null ? null : group.getId(),
            foldRegion.shouldNeverExpand(),
            foldRegion.isExpanded(),
            Boolean.TRUE.equals(foldRegion.getUserData(UpdateFoldRegionsOperation.COLLAPSED_BY_DEFAULT))
        );
    }

    @Override
    public String toString() {
        String groupStr = groupId == null ? "" : " " + groupId + ",";
        String expandedStr = isExpanded ? "-" : "+";
        String defaultStr = "def:" + (isCollapsedByDefault ? "+" : "-");
        return "(" + startOffset + "-" + endOffset + "," + groupStr + " '" + placeholderText + "', " + expandedStr + ", " + defaultStr + ")";
    }

    private static String createPlaceholderText(String text) {
        if (Registry.is("cache.folding.model.hide.placeholder")) {
            return PLACEHOLDER_SYMBOL.repeat(graphemeCount(text));
        }
        else {
            return text;
        }
    }

    private static int graphemeCount(String text) {
        BreakIterator iterator = BreakIterator.getCharacterInstance();
        iterator.setText(text);
        int count = 0;
        while (iterator.next() != BreakIterator.DONE) {
            count++;
        }
        return count;
    }
}
