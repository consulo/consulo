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

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.dom.DomEvent;
import com.vaadin.flow.dom.Element;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ValueComponentEvent;
import consulo.ui.event.details.ModifiedInputDetails;
import consulo.ui.ex.MouseShortcutBox;
import consulo.ui.ex.action.MouseShortcut;
import consulo.ui.style.ComponentColors;
import consulo.web.ui.impl.internal.base.FromVaadinComponentWrapper;
import consulo.web.ui.impl.internal.base.VaadinComponentDelegate;
import consulo.web.ui.impl.internal.image.WebImageConverter;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

import java.util.EnumSet;
import java.util.Objects;

/**
 * @author VISTALL
 * @since 2026-12-26
 */
public class WebMouseShortcutBoxImpl extends VaadinComponentDelegate<WebMouseShortcutBoxImpl.Vaadin> implements MouseShortcutBox {
    private static final String CAPTURE_CLICKS = """
        if (!this.$consuloMouseShortcutBox) {
            this.$consuloMouseShortcutBox = true;
            let pressed = null;
            const take = (event, button, clicks) => this.dispatchEvent(new CustomEvent('consulo-mouse-shortcut', {
                detail: {
                    button: button,
                    clicks: clicks,
                    alt: event.altKey,
                    ctrl: event.ctrlKey,
                    shift: event.shiftKey,
                    meta: event.metaKey
                }
            }));
            const stop = event => {
                event.preventDefault();
                event.stopPropagation();
            };
            this.addEventListener('mousedown', event => {
                stop(event);
                pressed = {button: event.button, clicks: event.detail || 1};
            });
            this.addEventListener('mouseup', event => {
                stop(event);
                if (pressed && pressed.button === event.button) {
                    take(event, event.button + 1, pressed.clicks);
                }
                pressed = null;
            });
            this.addEventListener('wheel', event => {
                stop(event);
                const turn = event.deltaY || event.deltaX;
                if (turn) {
                    take(event, turn < 0 ? $0 : $1, 1);
                }
            }, {passive: false});
            ['click', 'dblclick', 'auxclick', 'contextmenu'].forEach(type => this.addEventListener(type, stop));
        }
        """;

    private static final String BUTTON = "event.detail.button";
    private static final String CLICKS = "event.detail.clicks";
    private static final String ALT = "event.detail.alt";
    private static final String CTRL = "event.detail.ctrl";
    private static final String SHIFT = "event.detail.shift";
    private static final String META = "event.detail.meta";

    public class Vaadin extends Div implements FromVaadinComponentWrapper {
        @Override
        public @Nullable Component toUIComponent() {
            return WebMouseShortcutBoxImpl.this;
        }
    }

    private final int myMaxClickCount;
    private final Span myText = new Span();

    private @Nullable MouseShortcut myValue;

    public WebMouseShortcutBoxImpl(boolean allowDoubleClick) {
        myMaxClickCount = allowDoubleClick ? 2 : 1;

        Vaadin pad = getVaadinComponent();
        pad.getStyle()
            .set("display", "flex")
            .set("flex-direction", "column")
            .set("align-items", "center")
            .set("gap", "8px")
            .set("padding", "16px")
            .set("box-sizing", "border-box")
            .set("width", "100%")
            .set("cursor", "default")
            .set("user-select", "none")
            .set("text-align", "center")
            .set("border", "1px solid " + WebColors.toStyleCssColor(ComponentColors.BORDER));
        pad.add(WebImageConverter.getImage(PlatformIconGroup.generalMouse()), myText);

        Element element = pad.getElement();
        element.addAttachListener(event ->
            element.executeJs(CAPTURE_CLICKS, MouseShortcut.BUTTON_WHEEL_UP, MouseShortcut.BUTTON_WHEEL_DOWN));
        element.addEventListener("consulo-mouse-shortcut", this::onMouseShortcut)
            .addEventData(BUTTON)
            .addEventData(CLICKS)
            .addEventData(ALT)
            .addEventData(CTRL)
            .addEventData(SHIFT)
            .addEventData(META);

        updateText();
    }

    private void onMouseShortcut(DomEvent event) {
        JsonNode data = event.getEventData();
        int button = data.path(BUTTON).asInt(0);
        int clickCount = data.path(CLICKS).asInt(1);
        if (button <= 0 || clickCount < 1 || clickCount > myMaxClickCount) {
            return;
        }

        EnumSet<ModifiedInputDetails.Modifier> modifiers = EnumSet.noneOf(ModifiedInputDetails.Modifier.class);
        if (data.path(ALT).asBoolean(false)) {
            modifiers.add(ModifiedInputDetails.Modifier.ALT);
        }
        if (data.path(CTRL).asBoolean(false)) {
            modifiers.add(ModifiedInputDetails.Modifier.CTRL);
        }
        if (data.path(SHIFT).asBoolean(false)) {
            modifiers.add(ModifiedInputDetails.Modifier.SHIFT);
        }
        if (data.path(META).asBoolean(false)) {
            modifiers.add(ModifiedInputDetails.Modifier.META);
        }
        setValue(new MouseShortcut(button, modifiers, clickCount), true);
    }

    private void updateText() {
        myText.setText(MouseShortcutBox.getPresentableText(myValue).get());
    }

    @Override
    public Vaadin createVaadinComponent() {
        return new Vaadin();
    }

    @Override
    public @Nullable MouseShortcut getValue() {
        return myValue;
    }

    @RequiredUIAccess
    @Override
    @SuppressWarnings("unchecked")
    public void setValue(@Nullable MouseShortcut value, boolean fireListeners) {
        boolean changed = !Objects.equals(myValue, value);
        myValue = value;
        updateText();
        if (changed && fireListeners) {
            getListenerDispatcher(ValueComponentEvent.class).onEvent(new ValueComponentEvent(this, value));
        }
    }
}
