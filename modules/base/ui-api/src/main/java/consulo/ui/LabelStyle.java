/*
 * Copyright 2013-2025 consulo.io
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
package consulo.ui;

import consulo.ui.internal.FontSizeStyle;

/**
 * @author VISTALL
 * @since 2025-12-21
 */
public enum LabelStyle implements ComponentStyle, FontSizeStyle {
    TRANSPARENT_BACKGROUND(0),
    FONT_XX_SMALL(-3),
    FONT_X_SMALL(-2),
    FONT_SMALL(-1),
    FONT_MEDIUM(0),
    FONT_LARGE(1),
    FONT_X_LARGE(3),
    FONT_XX_LARGE(5),
    FONT_BOLD(0),
    /**
     * The label may be given less room than its text needs: the end of the text is then replaced by an ellipsis, and
     * nothing is drawn at all once there is no room for a readable piece of it. The label still asks for the room of
     * the whole text.
     */
    TRIM_END(0),
    /**
     * Same as {@link #TRIM_END}, but the ellipsis replaces the middle of the text, so the start and the end stay visible.
     */
    TRIM_MIDDLE(0);

    private final int myFontPointDelta;

    LabelStyle(int fontPointDelta) {
        myFontPointDelta = fontPointDelta;
    }

    @Override
    public int getFontPointDelta() {
        return myFontPointDelta;
    }
}
