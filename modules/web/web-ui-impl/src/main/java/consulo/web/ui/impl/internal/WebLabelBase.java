/*
 * Copyright 2013-2019 consulo.io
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
package consulo.web.ui.impl.internal;

import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.LabelOptions;
import consulo.ui.LabelStyle;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.image.Image;
import consulo.ui.internal.SearchHighlightUtil;
import consulo.web.ui.impl.internal.base.VaadinComponentDelegate;
import consulo.web.ui.impl.internal.vaadin.VaadinLabelComponentBase;
import consulo.ui.Length;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2019-02-19
 */
public abstract class WebLabelBase<V extends VaadinLabelComponentBase> extends VaadinComponentDelegate<V> implements Label {
    private Component myLabeledComponent;

    @RequiredUIAccess
    public WebLabelBase(LocalizeValue text, LabelOptions options) {
        setText(text);
        getVaadinComponent().setHorizontalAlignment(options.getHorizontalAlignment());
    }

    @Override
    public void setForegroundColor(@Nullable ColorValue foreground) {
        getVaadinComponent().setForegroundColor(foreground);
    }

    @Override
    public LocalizeValue getText() {
        return getVaadinComponent().getTextValue();
    }

    @Override
    public void addStyle(LabelStyle style) {
        switch (style) {
            case TRANSPARENT_BACKGROUND -> {
            }
            case TRIM_END, TRIM_MIDDLE -> getVaadinComponent().setTrim(style);
            case FONT_BOLD -> getVaadinComponent().getStyle().set("font-weight", "bold");
            default -> {
                int delta = style.getFontPointDelta();
                getVaadinComponent().getStyle().set("font-size", delta == 0 ? "1em" : "calc(1em " + (delta < 0 ? "- " : "+ ") + Math.abs(delta) + "pt)");
            }
        }
    }

    @Override
    @RequiredUIAccess
    public void setText(LocalizeValue text) {
        getVaadinComponent().setText(text);
    }

    @Override
    public void setImage(@Nullable Image icon) {
        toVaadinComponent().setImage(icon);
    }

    @Override
    public Image getImage() {
        return toVaadinComponent().getImage();
    }

    @Override
    public void setTarget(@Nullable Component component) {
        myLabeledComponent = component;
    }

    @Override
    public @Nullable Component getTarget() {
        return myLabeledComponent;
    }

    @RequiredUIAccess
    @Override
    public void setWidth(Length width) {
        throw new UnsupportedOperationException();
    }

    @RequiredUIAccess
    @Override
    public void setHeight(Length height) {
        throw new UnsupportedOperationException();
    }

    @RequiredUIAccess
    @Override
    public void setMinHeight(Length height) {
        throw new UnsupportedOperationException();
    }

    @RequiredUIAccess
    @Override
    public void setSearchHighlight(@Nullable String query) {
        getVaadinComponent().setSearchHighlight(SearchHighlightUtil.normalizeQuery(query));
    }

    @Override
    public @Nullable String getSearchHighlight() {
        return getVaadinComponent().getSearchHighlight();
    }
}
