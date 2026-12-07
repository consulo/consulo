// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.daemon;

import consulo.codeEditor.markup.GutterIconRenderer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.ui.color.ColorValue;
import consulo.ui.image.Image;
import consulo.ui.image.ImageKey;
import org.jspecify.annotations.Nullable;

record HighlightingLimb(
    int startOffset,
    int endOffset,
    int layer,
    HighlighterTargetArea targetArea,
    @Nullable TextAttributesKey textAttributesKey,
    @Nullable TextAttributes textAttributes,
    @Nullable Image gutterIcon,
    @Nullable ColorValue errorStripeColor,
    boolean thinErrorStripeMark
) {
    static HighlightingLimb create(RangeHighlighter highlighter, int highlighterLayer, EditorColorsScheme colorsScheme) {
        return new HighlightingLimb(
            highlighter.getStartOffset(),
            highlighter.getEndOffset(),
            highlighterLayer,
            highlighter.getTargetArea(),
            highlighter.getTextAttributesKey(),
            highlighter.getTextAttributes(colorsScheme),
            gutterIcon(highlighter),
            highlighter.getErrorStripeMarkColor(colorsScheme),
            highlighter.isThinErrorStripeMark()
        );
    }

    private static @Nullable Image gutterIcon(RangeHighlighter highlighter) {
        GutterIconRenderer renderer = highlighter.getGutterIconRenderer();
        // only an image of an icon library can be found again when the limb is read
        return renderer != null && renderer.getIcon() instanceof ImageKey imageKey ? imageKey : null;
    }
}
