/*
 * Copyright 2013-2016 consulo.io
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

import consulo.localize.LocalizeValue;
import consulo.ui.color.ColorValue;
import consulo.ui.font.Font;
import consulo.ui.image.Image;

import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2016-06-12
 */
public interface TextItemPresentation {
    default TextItemPresentation withIcon(@Nullable Image image) {
        // unwarranted action
        return this;
    }

    default TextItemPresentation withAntialiasingType(AntialiasingType type) {
        // unwarranted action
        return this;
    }

    default TextItemPresentation withFont(Font font) {
        // unwarranted action
        return this;
    }

    /**
     * The fill of the item as a whole - the file colour of a project view row, the colour a tab carries. The
     * background of a {@link TextAttribute} belongs to the run of text it is appended with; this one belongs
     * to the surface the item is drawn on.
     */
    default TextItemPresentation withBackgroundColor(@Nullable ColorValue color) {
        // unwarranted action
        return this;
    }

    /**
     * Text and icon pinned to the trailing edge of the item, past whatever {@link #append} has written -
     * the module, library or sdk a navigation target sits in. A frontend which has nowhere to put it
     * leaves it out.
     */
    default TextItemPresentation withSuffix(LocalizeValue text, @Nullable Image icon) {
        // unwarranted action
        return this;
    }

    default TextItemPresentation withTooltip(LocalizeValue tooltip) {
        return this;
    }

    void clearText();

    default void append(String text) {
        append(text, TextAttribute.REGULAR);
    }

    default void append(String text, TextAttribute textAttribute) {
        append(LocalizeValue.of(text), textAttribute);
    }

    default void append(LocalizeValue text) {
        append(text, TextAttribute.REGULAR);
    }

    void append(LocalizeValue text, TextAttribute textAttribute);

    /**
     * What is appended next stands on a new line of the item, for the items of a tree with
     * {@link TreeStyle#UNSTABLE_HEIGHT}. An item which has only one line shows a space instead of the break.
     *
     * @param alignedWith the number of the appended part, from zero and with the icons counted, of the first line
     *                    under which the new line starts
     */
    default TextItemPresentation newLine(int alignedWith) {
        append(" ");
        return this;
    }

    /**
     * An icon drawn in the flow of the text, between the runs appended before and after it - a marker which belongs
     * to the words around it rather than to the item as a whole.
     */
    default TextItemPresentation appendIcon(Image icon) {
        // unwarranted action
        return this;
    }
}
