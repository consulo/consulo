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

import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.dom.DomEvent;
import com.vaadin.flow.dom.Element;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ValueComponentEvent;
import consulo.ui.event.details.KeyCode;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.event.details.ModifiedInputDetails;
import consulo.ui.ex.KeyStrokeBox;
import consulo.ui.ex.action.util.ShortcutUtil;
import consulo.web.ui.impl.internal.base.FromVaadinComponentWrapper;
import consulo.web.ui.impl.internal.base.VaadinComponentDelegate;
import consulo.web.ui.impl.internal.base.WebShortcutDispatcher;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

import java.util.EnumSet;
import java.util.Objects;

/**
 * The key is taken in the browser, where alone it can be kept from the browser itself. What the browser does not let a
 * page have - ctrl w, ctrl t and ctrl n in a tab - cannot be entered.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public class WebKeyStrokeBoxImpl extends VaadinComponentDelegate<WebKeyStrokeBoxImpl.Vaadin> implements KeyStrokeBox {
    private static final String CAPTURE_KEYS = """
        if (!this.$consuloKeyStrokeBox) {
            this.$consuloKeyStrokeBox = true;
            this.addEventListener('keydown', event => {
                if (['Shift', 'Control', 'Alt', 'AltGraph', 'Meta'].includes(event.key)) {
                    return;
                }
                const command = event.ctrlKey || event.altKey || event.metaKey;
                if (!command && (event.key === 'Tab' || !event.shiftKey && (event.key === 'Enter' || event.key === 'Escape'))) {
                    return;
                }
                event.preventDefault();
                event.stopPropagation();
                if (event.keyCode && event.keyCode !== 229) {
                    this.dispatchEvent(new CustomEvent('consulo-key-stroke', {
                        detail: {
                            keyCode: event.keyCode,
                            alt: event.altKey,
                            ctrl: event.ctrlKey,
                            shift: event.shiftKey,
                            meta: event.metaKey
                        }
                    }));
                }
            }, true);
        }
        """;

    private static final String KEY_CODE = "event.detail.keyCode";
    private static final String ALT = "event.detail.alt";
    private static final String CTRL = "event.detail.ctrl";
    private static final String SHIFT = "event.detail.shift";
    private static final String META = "event.detail.meta";

    public class Vaadin extends TextField implements FromVaadinComponentWrapper {
        @Override
        public @Nullable Component toUIComponent() {
            return WebKeyStrokeBoxImpl.this;
        }
    }

    private @Nullable KeyStroke myValue;

    public WebKeyStrokeBoxImpl() {
        Vaadin field = getVaadinComponent();
        Element element = field.getElement();
        element.setAttribute("consulo-keyboard-capture", "");
        element.addAttachListener(event -> element.executeJs(CAPTURE_KEYS));
        element.addEventListener("consulo-key-stroke", this::onKeyStroke)
            .addEventData(KEY_CODE)
            .addEventData(ALT)
            .addEventData(CTRL)
            .addEventData(SHIFT)
            .addEventData(META);

        // the keys never type, but a paste from the menu of the browser does
        field.addValueChangeListener(event -> {
            if (event.isFromClient()) {
                updateText();
            }
        });
    }

    private void onKeyStroke(DomEvent event) {
        JsonNode data = event.getEventData();
        KeyCode keyCode = WebShortcutDispatcher.fromDomKeyCode(data.path(KEY_CODE).asInt(0));
        if (keyCode == KeyCode.UNDEFINED) {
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
        setValue(KeyStroke.of(keyCode, modifiers, false), true);
    }

    private void updateText() {
        getVaadinComponent().setValue(myValue == null ? "" : ShortcutUtil.getKeystrokeText(myValue));
    }

    @Override
    public Vaadin createVaadinComponent() {
        return new Vaadin();
    }

    @Override
    public @Nullable KeyStroke getValue() {
        return myValue;
    }

    @RequiredUIAccess
    @Override
    @SuppressWarnings("unchecked")
    public void setValue(@Nullable KeyStroke value, boolean fireListeners) {
        boolean changed = !Objects.equals(myValue, value);
        myValue = value;
        updateText();
        if (changed && fireListeners) {
            getListenerDispatcher(ValueComponentEvent.class).onEvent(new ValueComponentEvent(this, value));
        }
    }

    @Override
    public void setPlaceholder(LocalizeValue text) {
        getVaadinComponent().setPlaceholder(text.getNullIfEmpty());
    }
}
