// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.skeleton;

import consulo.ui.color.RGBColor;

/**
 * Color operations for the editor skeleton that interpolate and adjust colors in Oklab.
 * <p>
 * Oklab is a perceptual color space: equal numeric changes are intended to look more nearly equal to a human observer than changes in
 * RGB. Its three components are {@code L} (perceived lightness), {@code a} (green-to-red opponent axis), and {@code b} (blue-to-yellow
 * opponent axis). This makes Oklab better suited than RGB to producing smooth-looking ramps and predictable lightness shifts.
 * <p>
 * Conversion follows this pipeline:
 * <p>
 * {@code sRGB -> linear sRGB -> CIE XYZ (D65) -> LMS -> cube root -> Oklab}
 * <p>
 * The reverse conversion applies the inverse matrices and cubes the LMS components. RGB channels outside the sRGB gamut are clipped to
 * {@code [0, 1]} on output.
 * <p>
 * The matrix constants below are the published Oklab and sRGB conversion transforms, not empirically chosen UI tuning values. Matrices are
 * stored in row-major order: each row calculates one destination component by weighting the three source components.
 *
 * @see <a href="https://bottosson.github.io/posts/oklab/">A perceptual color space for image processing</a>
 */
public final class EditorSkeletonOklab {
    // Revised Oklab transform from D65-relative XYZ to its LMS intermediate space.
    // Rows produce L, M, and S; columns consume X, Y, and Z.
    private static final double[] XYZ_D65_TO_LMS = {
        0.8190224379967030, 0.3619062600528904, -0.1288737815209879,
        0.0329836539323885, 0.9292868615863434, 0.0361446663506424,
        0.0481771893596242, 0.2642395317527308, 0.6335478284694309,
    };
    // Oklab opponent transform. Rows produce lightness, green-red a, and blue-yellow b from cube-rooted L, M, and S.
    private static final double[] LMS_TO_OKLAB = {
        0.2104542683093140, 0.7936177747023054, -0.0040720430116193,
        1.9779985324311684, -2.4285922420485799, 0.4505937096174110,
        0.0259040424655478, 0.7827717124575296, -0.8086757549230774,
    };
    // Inverse of XYZ_D65_TO_LMS. Rows produce X, Y, and Z from cubed L, M, and S.
    private static final double[] LMS_TO_XYZ_D65 = {
        1.2268798758459243, -0.5578149944602171, 0.2813910456659647,
        -0.0405757452148008, 1.1122868032803170, -0.0717110580655164,
        -0.0763729366746601, -0.4214933324022432, 1.5869240198367816,
    };
    // Inverse of LMS_TO_OKLAB. Rows produce cube-rooted L, M, and S from Oklab L, a, and b.
    private static final double[] OKLAB_TO_LMS = {
        1.0, 0.3963377773761749, 0.2158037573099136,
        1.0, -0.1055613458156586, -0.0638541728258133,
        1.0, -0.0894841775298119, -1.2914855480194092,
    };
    // Standard D65 linear-sRGB-to-XYZ transform. Rows produce X, Y, and Z; columns consume red, green, and blue.
    private static final double[] LINEAR_SRGB_TO_XYZ_D65 = {
        506752.0 / 1228815.0, 87881.0 / 245763.0, 12673.0 / 70218.0,
        87098.0 / 409605.0, 175762.0 / 245763.0, 12673.0 / 175545.0,
        7918.0 / 409605.0, 87881.0 / 737289.0, 1001167.0 / 1053270.0,
    };
    // Inverse of LINEAR_SRGB_TO_XYZ_D65. Rows produce linear red, green, and blue from X, Y, and Z.
    private static final double[] XYZ_D65_TO_LINEAR_SRGB = {
        12831.0 / 3959.0, -329.0 / 214.0, -1974.0 / 3959.0,
        -851781.0 / 878810.0, 1648619.0 / 878810.0, 36519.0 / 878810.0,
        705.0 / 12673.0, -2585.0 / 12673.0, 705.0 / 667.0,
    };

    private static final int MAX_CHANNEL_VALUE = 255;

    // Constants specified by the piecewise sRGB transfer function that converts between gamma-encoded and linear channel values.
    private static final double SRGB_LINEAR_THRESHOLD = 0.04045;
    private static final double SRGB_GAMMA_THRESHOLD = 0.0031308;
    private static final double LINEAR_SCALE = 12.92;
    private static final double TRANSFER_OFFSET = 0.055;
    private static final double TRANSFER_SCALE = 1.055;
    private static final double TRANSFER_EXPONENT = 2.4;
    private static final double INVERSE_TRANSFER_EXPONENT = 1.0 / TRANSFER_EXPONENT;

    private EditorSkeletonOklab() {
    }

    /**
     * Adds {@code delta} to the Oklab lightness of {@code color}, clamping lightness to {@code [0, 1]} and preserving alpha.
     * <p>
     * The resulting RGB color is clipped if the adjusted Oklab color lies outside the sRGB gamut.
     */
    public static RGBColor shiftLightness(RGBColor color, double delta) {
        double[] components = fromRgb(color);
        components[0] = Math.clamp(components[0] + delta, 0.0, 1.0);
        return colorFrom(components, color.getAlpha());
    }

    /**
     * Returns true when the Oklab lightness of the color is below the middle.
     */
    public static boolean isDark(RGBColor color) {
        return fromRgb(color)[0] < 0.5;
    }

    /**
     * A perceptually smooth interpolation of the Oklab components and the alpha between two colors.
     */
    public static final class Ramp {
        private final RGBColor myFirst;
        private final RGBColor mySecond;
        private final double[] myFirstComponents;
        private final double[] mySecondComponents;

        public Ramp(RGBColor first, RGBColor second) {
            myFirst = first;
            mySecond = second;
            myFirstComponents = fromRgb(first);
            mySecondComponents = fromRgb(second);
        }

        /**
         * Returns the color at {@code fraction}, where {@code 0.0} is the first color and {@code 1.0} is the second color.
         * <p>
         * Intermediate alpha values are interpolated linearly. RGB output is clipped to the sRGB gamut.
         */
        public RGBColor colorAt(double fraction) {
            if (Double.isNaN(fraction) || fraction <= 0.0) {
                return myFirst;
            }
            if (fraction >= 1.0) {
                return mySecond;
            }
            double[] components = new double[3];
            for (int i = 0; i < components.length; i++) {
                components[i] = interpolate(myFirstComponents[i], mySecondComponents[i], fraction);
            }
            int alpha = (int) Math.round(interpolate(myFirst.getAlpha(), mySecond.getAlpha(), fraction));
            return colorFrom(components, alpha);
        }
    }

    private static double[] toRgb(double[] colorValue) {
        double[] nonlinearLms = multiply3x3(OKLAB_TO_LMS, colorValue);
        double[] lms = new double[3];
        for (int i = 0; i < lms.length; i++) {
            lms[i] = nonlinearLms[i] * nonlinearLms[i] * nonlinearLms[i];
        }
        double[] xyz = multiply3x3(LMS_TO_XYZ_D65, lms);
        double[] linearRgb = multiply3x3(XYZ_D65_TO_LINEAR_SRGB, xyz);
        double[] rgb = new double[3];
        for (int i = 0; i < rgb.length; i++) {
            rgb[i] = Math.clamp(fromLinear(linearRgb[i]), 0.0, 1.0);
        }
        return rgb;
    }

    private static double[] fromRgb(RGBColor color) {
        double[] linearRgb = {
            toLinear(color.getRed() / (double) MAX_CHANNEL_VALUE),
            toLinear(color.getGreen() / (double) MAX_CHANNEL_VALUE),
            toLinear(color.getBlue() / (double) MAX_CHANNEL_VALUE),
        };
        double[] xyz = multiply3x3(LINEAR_SRGB_TO_XYZ_D65, linearRgb);
        double[] lms = multiply3x3(XYZ_D65_TO_LMS, xyz);
        double[] nonlinearLms = {Math.cbrt(lms[0]), Math.cbrt(lms[1]), Math.cbrt(lms[2])};
        return multiply3x3(LMS_TO_OKLAB, nonlinearLms);
    }

    private static RGBColor colorFrom(double[] components, int alpha) {
        double[] rgb = toRgb(components);
        return new RGBColor(
            (int) Math.round(rgb[0] * MAX_CHANNEL_VALUE),
            (int) Math.round(rgb[1] * MAX_CHANNEL_VALUE),
            (int) Math.round(rgb[2] * MAX_CHANNEL_VALUE),
            alpha
        );
    }

    private static double[] multiply3x3(double[] matrix, double[] vector) {
        return new double[]{
            matrix[0] * vector[0] + matrix[1] * vector[1] + matrix[2] * vector[2],
            matrix[3] * vector[0] + matrix[4] * vector[1] + matrix[5] * vector[2],
            matrix[6] * vector[0] + matrix[7] * vector[1] + matrix[8] * vector[2],
        };
    }

    private static double toLinear(double value) {
        double absolute = Math.abs(value);
        if (absolute <= SRGB_LINEAR_THRESHOLD) {
            return value / LINEAR_SCALE;
        }
        return Math.copySign(Math.pow((absolute + TRANSFER_OFFSET) / TRANSFER_SCALE, TRANSFER_EXPONENT), value);
    }

    private static double fromLinear(double value) {
        double absolute = Math.abs(value);
        if (absolute <= SRGB_GAMMA_THRESHOLD) {
            return LINEAR_SCALE * value;
        }
        return Math.copySign(TRANSFER_SCALE * Math.pow(absolute, INVERSE_TRANSFER_EXPONENT) - TRANSFER_OFFSET, value);
    }

    private static double interpolate(double first, double second, double fraction) {
        return first + fraction * (second - first);
    }
}
