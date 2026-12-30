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

import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.ThemableLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.internal.LocalizeValueWithMnemonic;
import consulo.ui.layout.LabeledLayout;
import consulo.web.ui.impl.internal.base.FromVaadinComponentWrapper;
import consulo.web.ui.impl.internal.base.TargetVaadin;
import consulo.web.ui.impl.internal.base.VaadinComponentDelegate;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * A small caption with a line next to it, and the content below, moved to the right - as the titled border of the swing frontend. The
 * geometry is in {@code webLabeledLayout.css}.
 *
 * @author VISTALL
 * @since 2019-02-18
 */
public class WebLabeledLayoutImpl extends VaadinComponentDelegate<WebLabeledLayoutImpl.Vaadin> implements LabeledLayout {
    private static final String CLASS_NAME = "web-labeled-layout";

    @StyleSheet("/labeledLayout/webLabeledLayout.css")
    public class Vaadin extends VerticalLayout implements FromVaadinComponentWrapper {
        private LocalizeValue myLabelValue = LocalizeValue.empty();

        private final Div myHeader;
        private final Span myCaption;

        public Vaadin() {
            setMargin(false);
            setPadding(false);
            setSpacing(false);
            addClassName(CLASS_NAME);

            myCaption = new Span("");
            myCaption.addClassName(CLASS_NAME + "-caption");

            Div line = new Div();
            line.addClassName(CLASS_NAME + "-line");

            myHeader = new Div(myCaption, line);
            myHeader.addClassName(CLASS_NAME + "-header");
            add(myHeader);
        }

        public LocalizeValue getLabelValue() {
            return myLabelValue;
        }

        public void setLabelValue(LocalizeValue labelValue) {
            myLabelValue = labelValue;

            myCaption.setText(LocalizeValueWithMnemonic.get(myLabelValue).getText());
        }

        public void setContent(com.vaadin.flow.component.Component content) {
            removeAll();

            add(myHeader);
            if (content != null) {
                if (content instanceof ThemableLayout themableLayout) {
                    themableLayout.setMargin(false);
                    themableLayout.setPadding(false);
                }

                add(content);
                setHorizontalComponentAlignment(Alignment.STRETCH, content);
                setFlexGrow(1, content);
            }
        }

        @Override
        public @Nullable Component toUIComponent() {
            return WebLabeledLayoutImpl.this;
        }
    }

    public WebLabeledLayoutImpl(LocalizeValue label) {
        getVaadinComponent().setLabelValue(label);
    }

    @Override
    public void addStyle(LabeledLayoutStyle style) {
        switch (style) {
            case TRANSPARENT_BACKGROUND -> {
                // nothing is painted behind the content
            }
            case NO_INDENT -> getVaadinComponent().addClassName(CLASS_NAME + "-no-indent");
        }
    }

    @Override
    public LocalizeValue getLabel() {
        return getVaadinComponent().getLabelValue();
    }

    @Override
    public void forEachChild(@RequiredUIAccess Consumer<Component> consumer) {
        getVaadinComponent().getChildren().toList().forEach(child -> WebLayoutChildren.accept(child, consumer));
    }

    @Override
    public void remove(Component component) {
        if (component.getParent() == this) {
            toVaadinComponent().setContent(null);
        }
    }

    @Override
    @RequiredUIAccess
    public void removeAll() {
        getVaadinComponent().setContent(null);
    }

    @Override
    @RequiredUIAccess
    public LabeledLayout set(Component component) {
        getVaadinComponent().setContent(TargetVaadin.to(component));
        return this;
    }

    @Override
    public WebLabeledLayoutImpl.Vaadin createVaadinComponent() {
        return new Vaadin();
    }
}
