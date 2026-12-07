// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.daemon;

import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import org.jspecify.annotations.Nullable;

record HighlightingLimb(
    int startOffset,
    int endOffset,
    int layer,
    HighlighterTargetArea targetArea,
    @Nullable TextAttributesKey textAttributesKey,
    @Nullable TextAttributes textAttributes
) {
    static HighlightingLimb create(RangeHighlighter highlighter, int highlighterLayer, EditorColorsScheme colorsScheme) {
        return new HighlightingLimb(
            highlighter.getStartOffset(),
            highlighter.getEndOffset(),
            highlighterLayer,
            highlighter.getTargetArea(),
            highlighter.getTextAttributesKey(),
            highlighter.getTextAttributes(colorsScheme)
        );
    }
}
