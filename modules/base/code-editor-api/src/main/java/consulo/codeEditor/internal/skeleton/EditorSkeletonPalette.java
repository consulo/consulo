// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.skeleton;

import consulo.ui.color.RGBColor;

/**
 * The colors of the skeleton blocks on one editor background.
 * <p>
 * At full contrast, the blocks differ from the background by 0.13 in Oklab lightness.
 * The blocks are lighter on a dark background and darker on a light background.
 */
public final class EditorSkeletonPalette {
    private static final double SKELETON_LIGHTNESS_DELTA = 0.13;

    private final RGBColor myBackground;
    private final EditorSkeletonOklab.Ramp myRamp;

    public EditorSkeletonPalette(RGBColor background) {
        myBackground = background;
        double delta = EditorSkeletonOklab.isDark(background) ? SKELETON_LIGHTNESS_DELTA : -SKELETON_LIGHTNESS_DELTA;
        myRamp = new EditorSkeletonOklab.Ramp(background, EditorSkeletonOklab.shiftLightness(background, delta));
    }

    public RGBColor getBackground() {
        return myBackground;
    }

    /**
     * Returns the color of the blocks in the given state, the opacity of the state is put to the alpha of the color.
     */
    public RGBColor blocksColor(EditorSkeletonFrameState state) {
        RGBColor color = myRamp.colorAt(state.fadeProgress());
        if (state.opacity() >= 1.0) {
            return color;
        }
        return new RGBColor(color.getRed(), color.getGreen(), color.getBlue(), (int) Math.round(color.getAlpha() * state.opacity()));
    }
}
