/*
 * Copyright 2013-2023 consulo.io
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
package consulo.web.ui.impl.internal.vaadin;

import com.vaadin.flow.component.HasEnabled;
import com.vaadin.flow.component.HasSize;
import com.vaadin.flow.component.HasText;
import com.vaadin.flow.component.Tag;
import consulo.localize.LocalizeValue;
import com.vaadin.flow.dom.Element;
import consulo.ui.HorizontalAlignment;
import consulo.ui.LabelStyle;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.internal.LocalizeValueWithMnemonic;
import consulo.ui.image.Image;
import consulo.web.ui.impl.internal.WebColors;
import consulo.web.ui.impl.internal.WebSearchHighlight;
import consulo.web.ui.impl.internal.base.FromVaadinComponentWrapper;
import consulo.web.ui.impl.internal.image.WebImageConverter;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2023-05-27
 */
@Tag("span")
public abstract class VaadinLabelComponentBase extends SimpleComponent implements FromVaadinComponentWrapper, HasText, HasEnabled, HasSize {
    private Image myImage;
    private LocalizeValue myText;
    private HorizontalAlignment myHorizontalAlignment;
    private ColorValue myForegroundColor;
    private @Nullable String mySearchHighlight;
    private @Nullable LabelStyle myTrim;

    private static final String TRIM_CLASS = "web-label-trim";
    private static final String TRIM_HEAD_CLASS = "web-label-trim-head";
    private static final String TRIM_TAIL_CLASS = "web-label-trim-tail";

    /**
     * How much of the end of the text stays whole when the ellipsis goes in the middle of it.
     */
    private static final int TRIM_TAIL_LENGTH = 16;

    /**
     * Css can put an ellipsis where the text stops fitting, but not drop a text which has only a couple of
     * characters left, so that is watched here: the class hides the text and leaves the size alone.
     */
    private static final String TRIM_OBSERVER = """
        const label = this;
        if (label.__consuloTrim) {
            label.__consuloTrim.disconnect();
        }
        const update = () => {
            const head = label.querySelector('.web-label-trim-head');
            if (!head) {
                return;
            }
            const limit = parseFloat(getComputedStyle(label).fontSize) * 2.5;
            label.classList.toggle('web-label-trim-hidden', head.scrollWidth > head.clientWidth && head.clientWidth < limit);
        };
        label.__consuloTrim = new ResizeObserver(update);
        label.__consuloTrim.observe(label);
        label.__consuloTrimUpdate = update;
        update();
        """;

    public VaadinLabelComponentBase() {
        // a span wraps and nothing of the label api asks for more than one line - the status bar widget reporting a
        // selection broke over four lines and pushed the whole bar taller
        getStyle().set("white-space", "nowrap");
    }

    public void setImage(Image image) {
        myImage = image;

        updateContent();
    }

    public Image getImage() {
        return myImage;
    }

    public void setText(LocalizeValue text) {
        myText = text;

        updateContent();
    }

    /**
     * {@link HasText#setText} replaces every child of the element, so an icon and a text cannot both survive it.
     * The content is assembled here instead, and the interface method routes through the same path.
     */
    @Override
    public void setText(String text) {
        setText(LocalizeValue.of(text == null ? "" : text));
    }

    @Override
    public String getText() {
        return myText == null ? "" : LocalizeValueWithMnemonic.get(myText).getText();
    }

    public LocalizeValue getTextValue() {
        return myText;
    }

    public void setSearchHighlight(@Nullable String query) {
        mySearchHighlight = query;

        updateContent();
    }

    public @Nullable String getSearchHighlight() {
        return mySearchHighlight;
    }

    /**
     * @param trim {@link LabelStyle#TRIM_END} or {@link LabelStyle#TRIM_MIDDLE}
     */
    public void setTrim(LabelStyle trim) {
        boolean first = myTrim == null;
        myTrim = trim;

        getElement().getClassList().add(TRIM_CLASS);
        if (first) {
            addAttachListener(event -> getElement().executeJs(TRIM_OBSERVER));
            if (isAttached()) {
                getElement().executeJs(TRIM_OBSERVER);
            }
        }

        updateContent();
    }

    /**
     * The text of a trimmed label sits in a part which gives way and shows an ellipsis where it is cut; with the
     * ellipsis in the middle the end of the text is a second part, which keeps its width.
     */
    private void appendTrimmedText(String text) {
        int tailLength = myTrim == LabelStyle.TRIM_MIDDLE ? Math.min(TRIM_TAIL_LENGTH, text.length() / 2) : 0;
        int split = text.length() - tailLength;
        if (tailLength > 0 && Character.isLowSurrogate(text.charAt(split))) {
            split++;
        }

        Element head = new Element("span");
        head.getClassList().add(TRIM_HEAD_CLASS);
        WebSearchHighlight.appendText(head, text.substring(0, split), mySearchHighlight);
        getElement().appendChild(head);

        if (split < text.length()) {
            Element tail = new Element("span");
            tail.getClassList().add(TRIM_TAIL_CLASS);
            WebSearchHighlight.appendText(tail, text.substring(split), mySearchHighlight);
            getElement().appendChild(tail);
        }

        getElement().executeJs("if (this.__consuloTrimUpdate) { this.__consuloTrimUpdate(); }");
    }

    protected void updateContent() {
        getElement().removeAllChildren();

        if (myImage != null) {
            getElement().appendChild(WebImageConverter.getImage(myImage).getElement());
        }

        String text = getText();
        if (!text.isEmpty()) {
            if (myTrim != null) {
                appendTrimmedText(text);
            }
            else {
                WebSearchHighlight.appendText(getElement(), text, mySearchHighlight);
            }
        }

        getElement().getClassList().set("web-label-with-image", myImage != null && !text.isEmpty());
    }

    public void setHorizontalAlignment(HorizontalAlignment horizontalAlignment) {
        myHorizontalAlignment = horizontalAlignment;

        if (horizontalAlignment != null) {
            getStyle().set("text-align", switch (horizontalAlignment) {
                case LEFT -> "left";
                case CENTER -> "center";
                case RIGHT -> "right";
            });
            getStyle().set("justify-content", switch (horizontalAlignment) {
                case LEFT -> "flex-start";
                case CENTER -> "center";
                case RIGHT -> "flex-end";
            });
        }
    }

    @Override
    public void setHeight(@Nullable String height) {
        super.setHeight(height);
        getElement().getClassList().set("web-label-filled", height != null && !height.isEmpty());
    }

    public HorizontalAlignment getHorizontalAlignment() {
        return myHorizontalAlignment;
    }

    public void setForegroundColor(ColorValue foregroundColor) {
        myForegroundColor = foregroundColor;

        if (foregroundColor == null) {
            getStyle().remove("color");
        }
        else {
            getStyle().set("color", WebColors.toStyleCssColor(foregroundColor));
        }
    }

    public ColorValue getForegroundColor() {
        return myForegroundColor;
    }
}
