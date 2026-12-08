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
package consulo.ui.ex.internal;

import java.util.function.ToIntFunction;

/**
 * Cuts a line of text to the width a label was given, the way {@code LabelStyle.TRIM_END} and
 * {@code LabelStyle.TRIM_MIDDLE} describe it. The frontend only tells how wide a string is.
 *
 * @author VISTALL
 * @since 2026-12-08
 */
public final class LabelTrim {
    public static final String ELLIPSIS = "…";

    /**
     * Fewer characters than this on a side of the ellipsis read as noise, so the text is dropped instead.
     */
    public static final int MIN_SIDE_LENGTH = 3;

    private LabelTrim() {
    }

    /**
     * @return the text itself when it fits, the text with an ellipsis in it when a readable piece fits,
     * and an empty string when not even that does
     */
    public static String trim(String text, boolean middle, int width, ToIntFunction<String> measurer) {
        if (text.isEmpty() || width <= 0) {
            return "";
        }

        if (measurer.applyAsInt(text) <= width) {
            return text;
        }

        int minimum = middle ? MIN_SIDE_LENGTH * 2 : MIN_SIDE_LENGTH;

        int low = 0;
        int high = text.length() - 1;
        while (low < high) {
            int kept = (low + high + 1) >>> 1;
            if (measurer.applyAsInt(cut(text, middle, kept)) <= width) {
                low = kept;
            }
            else {
                high = kept - 1;
            }
        }

        if (low < minimum) {
            return "";
        }
        return cut(text, middle, low);
    }

    private static String cut(String text, boolean middle, int kept) {
        if (!middle) {
            return text.substring(0, headEnd(text, kept)).stripTrailing() + ELLIPSIS;
        }

        int head = kept - kept / 2;
        int tail = kept / 2;
        return text.substring(0, headEnd(text, head)).stripTrailing() + ELLIPSIS + text.substring(tailStart(text, tail)).stripLeading();
    }

    private static int headEnd(String text, int length) {
        return length > 0 && Character.isHighSurrogate(text.charAt(length - 1)) ? length - 1 : length;
    }

    private static int tailStart(String text, int length) {
        int start = text.length() - length;
        return start < text.length() && Character.isLowSurrogate(text.charAt(start)) ? start + 1 : start;
    }
}
