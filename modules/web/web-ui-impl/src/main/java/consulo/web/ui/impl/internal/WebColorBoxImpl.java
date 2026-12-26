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
package consulo.web.ui.impl.internal;

import com.vaadin.flow.component.dependency.StyleSheet;
import consulo.ui.ColorBox;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.event.ValueComponentEvent;
import consulo.ui.util.ColorValueUtil;
import consulo.web.ui.impl.internal.base.FromVaadinComponentWrapper;
import consulo.web.ui.impl.internal.base.VaadinComponentDelegate;
import org.jspecify.annotations.Nullable;
import org.vaadin.addons.tatu.ColorPicker;

/**
 * @author VISTALL
 * @since 2026-08-16
 */
public class WebColorBoxImpl extends VaadinComponentDelegate<WebColorBoxImpl.Vaadin> implements ColorBox {
    @StyleSheet("/colorBox/webColorBox.css")
    public class Vaadin extends ColorPicker implements FromVaadinComponentWrapper {
        @Override
        public @Nullable Component toUIComponent() {
            return WebColorBoxImpl.this;
        }
    }

    private @Nullable ColorValue myValue;

    @RequiredUIAccess
    public WebColorBoxImpl(@Nullable ColorValue colorValue) {
        Vaadin vaadin = getVaadinComponent();
        // the preset dropdown the addon puts beside the swatch lists nothing, as no preset is given, and is
        // the only way the colour could be emptied - it is a part, so only a rule reaches it
        vaadin.addClassName("consulo-color-box");
        vaadin.setNoClear(true);

        setValue(colorValue, false);

        vaadin.addValueChangeListener(event -> {
            // a value set from the code is reported by setValue, and only when it was asked for
            if (!event.isFromClient()) {
                return;
            }

            myValue = WebColors.fromCssColor(event.getValue());

            getListenerDispatcher(ValueComponentEvent.class).onEvent(new ValueComponentEvent(this, myValue));
        });
    }

    @Override
    public Vaadin createVaadinComponent() {
        return new Vaadin();
    }

    @Override
    public @Nullable ColorValue getValue() {
        return myValue;
    }

    @Override
    @RequiredUIAccess
    public void setValue(@Nullable ColorValue value, boolean fireListeners) {
        myValue = value;

        // the picker takes the full #RRGGBB form only, not the short one of css
        getVaadinComponent().setValue(value == null ? null : "#" + ColorValueUtil.toHex(value));

        if (fireListeners) {
            getListenerDispatcher(ValueComponentEvent.class).onEvent(new ValueComponentEvent(this, value));
        }
    }

    @Override
    public void setEditable(boolean editable) {
        getVaadinComponent().setReadOnly(!editable);
    }

    @Override
    public boolean isEditable() {
        return !getVaadinComponent().isReadOnly();
    }
}
