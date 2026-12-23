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
package consulo.web.ui.impl.internal.base;

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.Focusable;
import com.vaadin.flow.component.HasSize;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.dom.ClassList;
import com.vaadin.flow.dom.DomListenerRegistration;
import com.vaadin.flow.dom.Element;
import com.vaadin.flow.dom.Style;
import consulo.application.util.matcher.NameUtilCore;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.ui.*;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.clipboard.DataTransfer;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import consulo.ui.cursor.Cursor;
import consulo.ui.event.*;
import consulo.ui.impl.BorderBuilderImpl;
import consulo.ui.impl.PaddingBuilderImpl;
import consulo.ui.impl.UIDataObject;
import consulo.ui.internal.BorderPosition;
import consulo.ui.internal.GradientColor;
import consulo.ui.internal.GradientColorBlob;
import consulo.ui.layout.Layout;
import consulo.util.dataholder.Key;
import consulo.web.ui.impl.internal.WebColors;
import consulo.web.ui.impl.internal.WebDragSession;
import consulo.web.ui.impl.internal.WebUIAccessImpl;
import consulo.web.ui.impl.internal.vaadin.AuraUtility;
import consulo.web.ui.impl.internal.vaadin.InitiableComponent;
import consulo.web.ui.impl.internal.vaadin.WebLength;
import consulo.web.ui.impl.internal.vaadin.WebSpace;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * @author VISTALL
 * @since 2019-02-17
 */
public abstract class VaadinComponentDelegate<T extends com.vaadin.flow.component.Component & FromVaadinComponentWrapper>
    implements consulo.ui.Component, consulo.ui.HasSize, DataObjectHolder, ToVaadinComponentWrapper {
    /**
     * Marks an element which asked for the focus when it could not take it - one in a popup not open yet.
     */
    public static final String FOCUS_REQUEST_ATTRIBUTE = "consulo-focus-request";

    private static final String KEY_LEFT_BY_DESCENDANT = "!event.defaultPrevented && (target => !target"
        + " || !(target.tagName === 'TEXTAREA' || target.isContentEditable || (target.tagName === 'INPUT'"
        + " && !event.ctrlKey && !event.altKey && !event.metaKey && (event.key.length === 1"
        + " || ['Backspace', 'Delete', 'ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)))))"
        + "(event.composedPath()[0])";

    /**
     * The focus moving between two parts of a component - from the box of a drop-down to an item of its list - is
     * not the component gaining or losing it, and only a move across its edge is reported.
     */
    private static final String FOCUS_CROSSES_COMPONENT = "!element.contains(event.relatedTarget)";

    private T myVaadinComponent;

    private Cursor myCursor;

    private @Nullable ColorValue myBackgroundColor;

    private @Nullable DropHandler myDropHandler;
    private boolean myDropTargetInstalled;

    /**
     * The web frontend has one ui per browser session, so the access is the one of the ui this component is
     * attached to - a component that is not attached has none, and whatever wanted to push into it has no ui
     * to push into yet.
     */
    @Override
    public @Nullable UIAccess getUIAccess() {
        return toVaadinComponent().getUI().map(VaadinComponentDelegate::getUIAccess).orElse(null);
    }

    /**
     * The access of a ui, created once and kept on the ui itself - the same instance
     * {@code UIInternal#_UIAccess_get} answers for the ui that is current.
     */
    public static UIAccess getUIAccess(UI ui) {
        WebUIAccessImpl uiAccess = ComponentUtil.getData(ui, WebUIAccessImpl.class);
        if (uiAccess == null) {
            uiAccess = new WebUIAccessImpl(ui);
            ComponentUtil.setData(ui, WebUIAccessImpl.class, uiAccess);
        }
        return uiAccess;
    }

    public VaadinComponentDelegate(boolean noBody) {
    }

    private String myClassNamePrefix;

    private boolean myKeyPressedInstalled;

    /**
     * A component which raises the click itself - a button does - sets this so the dom listener below is not put on
     * top of its own and the press does not arrive twice.
     */
    protected boolean myClickInstalled;
    private boolean myContextMenuInstalled;
    private boolean myMousePressInstalled;
    private boolean myKeyReleasedInstalled;
    private boolean myFocusInstalled;
    private boolean myBlurInstalled;

    public VaadinComponentDelegate() {
        String[] impls = NameUtilCore.splitNameIntoWords(getClass().getSimpleName().replace("Impl", ""));
        myVaadinComponent = createVaadinComponent();

        myClassNamePrefix = String.join("-", impls).toLowerCase(Locale.ROOT);
        myVaadinComponent.addClassName(myClassNamePrefix);
        myVaadinComponent.setId(getClass().getSimpleName() + "." + hashCode());

        // every vaadin small variant - ButtonVariant.SMALL, MenuBarVariant.SMALL, TabsVariant.SMALL and the rest -
        // is this one theme name. the default sizing is meant for touch and is far too big for an ide, and setting
        // it here covers every component instead of every wrapper repeating addThemeVariants
        myVaadinComponent.getElement().getThemeList().add("small");

        if (myVaadinComponent instanceof InitiableComponent initiableComponent) {
            initiableComponent.init(myClassNamePrefix);
        }

        myVaadinComponent.addAttachListener(event -> getListenerDispatcher(AttachEvent.class).onEvent(new AttachEvent(this)));
        myVaadinComponent.addDetachListener(event -> getListenerDispatcher(DetachEvent.class).onEvent(new DetachEvent(this)));
    }

    public String getClassNamePrefix() {
        return myClassNamePrefix;
    }

    public abstract T createVaadinComponent();

    @Override
    public void setToolTip(@Nullable ToolTip toolTip) {
        WebToolTipMarkup.apply(toVaadinComponent(), toolTip);
    }

    protected T getVaadinComponent() {
        return myVaadinComponent;
    }

    @Override
    public T toVaadinComponent() {
        return myVaadinComponent;
    }

    @Override
    public UIDataObject dataObject() {
        UIDataObject data = ComponentUtil.getData(myVaadinComponent, UIDataObject.class);
        if (data == null) {
            ComponentUtil.setData(myVaadinComponent, UIDataObject.class, data = new UIDataObject());
        }
        return data;
    }

    @Override
    public consulo.ui.@Nullable Component getParent() {
        Optional<com.vaadin.flow.component.Component> parent = myVaadinComponent.getParent();
        while (parent.isPresent()) {
            com.vaadin.flow.component.Component component = parent.get();
            if (component instanceof UI) {
                return null;
            }

            if (component instanceof FromVaadinComponentWrapper componentWrapper) {
                return componentWrapper.toUIComponent();
            }

            parent = component.getParent();
        }

        return null;
    }

    @RequiredUIAccess
    @Override
    public void setWidth(Length width) {
        ((HasSize) getVaadinComponent()).setWidth(WebLength.toCss(width));
    }

    @RequiredUIAccess
    @Override
    public void setHeight(Length height) {
        ((HasSize) getVaadinComponent()).setHeight(WebLength.toCss(height));
    }

    @RequiredUIAccess
    @Override
    public void setMinWidth(Length width) {
        ((HasSize) getVaadinComponent()).setMinWidth(WebLength.toCss(width));
    }

    @RequiredUIAccess
    @Override
    public void setMinHeight(Length height) {
        ((HasSize) getVaadinComponent()).setMinHeight(WebLength.toCss(height));
    }

    @RequiredUIAccess
    public void setAccessibleName(LocalizeValue name) {
        toVaadinComponent().getElement().setAttribute("aria-label", name.get());
    }

    @RequiredUIAccess
    public void setAccessibleDescription(LocalizeValue description) {
        toVaadinComponent().getElement().setAttribute("aria-description", description.get());
    }

    @Override
    public <T> void putUserData(Key<T> key, @Nullable T value) {
        dataObject().putUserData(key, value);

        // a component that publishes data is exactly the granularity the data context is built at, so it is also
        // the granularity the browser side focus is tracked at
        if (key == UiDataProvider.KEY && value != null) {
            WebFocusTracker.register(this);
        }
    }

    @Override
    public <T> @Nullable T getUserData(Key<T> key) {
        return dataObject().getUserData(key);
    }

    @Override
    public <C extends Component, E extends ComponentEvent<C>> Disposable addListener(Class<? extends E> eventClass,
                                                                                     ComponentEventListener<C, E> listener) {
        if (eventClass == ClickEvent.class && !myClickInstalled) {
            myClickInstalled = true;

            DomListenerRegistration registration = WebInputDetails.addClickListener(
                toVaadinComponent().getElement(),
                details -> getListenerDispatcher(ClickEvent.class).onEvent(new ClickEvent(this, details))
            ).stopPropagation();

            String filter = clickFilter();
            if (filter != null) {
                registration.setFilter(filter);
            }
        }

        if (eventClass == MousePressedEvent.class && !myMousePressInstalled) {
            myMousePressInstalled = true;

            WebInputDetails.addClickListener(
                toVaadinComponent().getElement(),
                "mousedown",
                details -> getListenerDispatcher(MousePressedEvent.class).onEvent(new MousePressedEvent(this, details))
            );
        }

        if (eventClass == ContextMenuEvent.class && !myContextMenuInstalled) {
            myContextMenuInstalled = true;

            String condition = contextMenuCondition();
            DomListenerRegistration registration = WebInputDetails.addClickEventListener(
                toVaadinComponent().getElement(),
                "contextmenu",
                (event, details) -> {
                    if (condition == null || event.getEventData().path(condition).asBoolean(false)) {
                        getListenerDispatcher(ContextMenuEvent.class).onEvent(new ContextMenuEvent(this, details));
                    }
                }
            ).stopPropagation().preventDefault();

            if (condition != null) {
                registration.addEventData(condition);
            }
        }

        if (eventClass == KeyPressedEvent.class && !myKeyPressedInstalled) {
            myKeyPressedInstalled = true;

            scopeKeys(WebInputDetails.addKeyListener(
                toVaadinComponent().getElement(),
                "keydown",
                details -> getListenerDispatcher(KeyPressedEvent.class).onEvent(new KeyPressedEvent(this, details))
            ));
        }

        if (eventClass == KeyReleasedEvent.class && !myKeyReleasedInstalled) {
            myKeyReleasedInstalled = true;

            scopeKeys(WebInputDetails.addKeyListener(
                toVaadinComponent().getElement(),
                "keyup",
                details -> getListenerDispatcher(KeyReleasedEvent.class).onEvent(new KeyReleasedEvent(this, details))
            ));
        }

        if (eventClass == FocusEvent.class && !myFocusInstalled && this instanceof HasFocus hasFocus) {
            myFocusInstalled = true;

            toVaadinComponent().getElement()
                .addEventListener("focusin", event -> {
                    ComponentEventListener<HasFocus, FocusEvent> dispatcher = getListenerDispatcher(FocusEvent.class);
                    dispatcher.onEvent(new FocusEvent(hasFocus));
                })
                .setFilter(FOCUS_CROSSES_COMPONENT);
        }

        if (eventClass == BlurEvent.class && !myBlurInstalled && this instanceof HasFocus hasFocus) {
            myBlurInstalled = true;

            toVaadinComponent().getElement()
                .addEventListener("focusout", event -> {
                    ComponentEventListener<HasFocus, BlurEvent> dispatcher = getListenerDispatcher(BlurEvent.class);
                    dispatcher.onEvent(new BlurEvent(hasFocus));
                })
                .setFilter(FOCUS_CROSSES_COMPONENT);
        }

        return dataObject().addListener(eventClass, listener);
    }

    protected @Nullable String contextMenuCondition() {
        return null;
    }

    protected @Nullable String clickFilter() {
        return null;
    }

    private void scopeKeys(DomListenerRegistration registration) {
        if (this instanceof Layout) {
            registration.setFilter(KEY_LEFT_BY_DESCENDANT);
        }
        else if (keyListenersKeepKeymapKeys()) {
            keepKeysFromShortcuts();
        }
    }

    /**
     * Whether a key listener added to the component takes the keys of the keymap for it, see {@link #keepKeysFromShortcuts()}.
     * A component which runs the keymap itself answers no - its listeners only watch, and get the keys the keymap leaves.
     */
    protected boolean keyListenersKeepKeymapKeys() {
        return true;
    }

    /**
     * {@code shortcuts.js} takes the keys the keymap owns from a document level capture listener, so a stroke
     * bound to an action never reaches the component it was typed in. The terminal marks itself the same way to
     * keep the keys its process reads.
     */
    private void keepKeysFromShortcuts() {
        toVaadinComponent().getElement().setAttribute("consulo-keyboard-capture", "");
    }

    @Override
    public <C extends Component, E extends ComponentEvent<C>> ComponentEventListener<C, E> getListenerDispatcher(Class<E> eventClass) {
        return dataObject().getDispatcher(eventClass);
    }

    @RequiredUIAccess
    @Override
    public BorderBuilder borderBuilder() {
        return new BorderBuilderImpl(dataObject(), this::bordersChanged);
    }

    @RequiredUIAccess
    @Override
    public PaddingBuilder paddingBuilder() {
        return new PaddingBuilderImpl(dataObject(), this::bordersChanged);
    }


    @Override
    public boolean isVisible() {
        return myVaadinComponent.isVisible();
    }

    @RequiredUIAccess
    @Override
    public void setVisible(boolean value) {
        myVaadinComponent.setVisible(value);
    }

    @Override
    public boolean isEnabled() {
        return myVaadinComponent.getElement().isEnabled();
    }

    @RequiredUIAccess
    @Override
    public void setEnabled(boolean value) {
        // HasEnabled is a mixin over the element's own state, and not every component carries it - a progress
        // bar has none, and asking one for it used to end the request rather than the call
        myVaadinComponent.getElement().setEnabled(value);
    }

    @Override
    public @Nullable ColorValue getBackgroundColor() {
        return myBackgroundColor;
    }

    @Override
    public void setBackgroundColor(@Nullable ColorValue background) {
        myBackgroundColor = background;

        Style style = myVaadinComponent.getStyle();
        String cssColor = WebColors.toStyleCssColor(background);
        if (cssColor == null) {
            style.remove("background-color");
        }
        else {
            style.set("background-color", cssColor);
        }

        if (background instanceof GradientColor gradient) {
            style.set("background-image", toCssGradient(gradient));
        }
        else {
            style.remove("background-image");
        }
    }

    private static String toCssGradient(GradientColor gradient) {
        StringBuilder builder = new StringBuilder();
        for (GradientColorBlob blob : gradient.getBlobs()) {
            if (!builder.isEmpty()) {
                builder.append(", ");
            }

            RGBColor rgb = blob.getColor().toRGB();
            String color = rgb.getRed() + ", " + rgb.getGreen() + ", " + rgb.getBlue();
            float centerX = blob.getCenterX();
            float centerY = blob.getCenterY();
            float farthestSide = Math.max(Math.max(centerX, 1 - centerX), Math.max(centerY, 1 - centerY));
            float scale = blob.getRadius() / farthestSide;
            builder.append("radial-gradient(circle farthest-side at ")
                .append(Math.round(centerX * 100)).append("% ")
                .append(Math.round(centerY * 100)).append("%");
            for (float offset : GradientColorBlob.FALLOFF_OFFSETS) {
                float alpha = rgb.getAlpha() / 255f * GradientColorBlob.falloff(offset);
                builder.append(", rgba(").append(color).append(", ").append(alpha).append(") ")
                    .append(Math.round(offset * scale * 100)).append('%');
            }
            builder.append(')');
        }
        return builder.toString();
    }

    @Override
    public void setCursor(@Nullable Cursor cursor) {
        myCursor = cursor;
        // TODO CursorConverter.setCursor(toVaadinComponent(), cursor);
    }

    @Override
    public @Nullable Cursor getCursor() {
        return myCursor;
    }

    @Override
    @RequiredUIAccess
    public void setDropHandler(@Nullable DropHandler handler) {
        myDropHandler = handler;
        if (handler == null || myDropTargetInstalled) {
            return;
        }
        myDropTargetInstalled = true;

        Element element = toVaadinComponent().getElement();
        element.addEventListener("drop", event -> onDrop())
            .addEventData("event.preventDefault()")
            .addEventData("event.stopPropagation()");

        String script = "if (this.__consuloDropTarget) { return; } this.__consuloDropTarget = true;"
            + "this.addEventListener('dragover', e => {"
            + "  if (e.dataTransfer && e.dataTransfer.types.includes('" + WebDragSession.DRAG_TYPE + "')) { e.preventDefault(); }"
            + "});";

        element.executeJs(script);
        element.addAttachListener(event -> element.executeJs(script));
    }

    @RequiredUIAccess
    private void onDrop() {
        DropHandler handler = myDropHandler;
        UI ui = toVaadinComponent().getUI().orElse(null);
        if (handler == null || ui == null) {
            return;
        }

        DataTransfer transfer = WebDragSession.getTransfer(ui);
        if (handler.drop(this, transfer, true)) {
            handler.drop(this, transfer, false);
        }
    }

    /** Where the browser focus is, as the page last reported it - a focus moved in this very request is seen next time. */
    public boolean hasFocus() {
        return WebFocusTracker.isFocusWithin(myVaadinComponent.getElement());
    }

    public void focus() {
        if (myVaadinComponent instanceof Focusable<?> focusable) {
            focusable.focus();
        }
        else {
            myVaadinComponent.getElement().callJsFunction("focus");
        }

        // asked before the popup it sits in is open, the focus does not land - and the popup takes the focus itself when
        // it opens, so the request is left on the element for the popup to hand its focus on to
        myVaadinComponent.getElement().executeJs(
            """
            const attribute = $0;
            if (this.matches(':focus-within')) {
                this.removeAttribute(attribute);
                return;
            }
            this.setAttribute(attribute, '');
            this.addEventListener('focusin', () => this.removeAttribute(attribute), { once: true });
            """,
            FOCUS_REQUEST_ATTRIBUTE
        );
    }

    public void setFocusable(boolean focusable) {
        if (myVaadinComponent instanceof com.vaadin.flow.component.Focusable<?> focusableComponent) {
            focusableComponent.setTabIndex(focusable ? 0 : -1);
        }
    }

    public boolean isFocusable() {
        return !(myVaadinComponent instanceof com.vaadin.flow.component.Focusable<?> focusableComponent)
            || focusableComponent.getTabIndex() >= 0;
    }

    public void bordersChanged() {
        Map<BorderPosition, ColorValue> borders = dataObject().getBorders();
        Map<BorderPosition, Space> paddings = dataObject().getPaddings();

        if (!borders.isEmpty() || !paddings.isEmpty()) {
            myVaadinComponent.getStyle().set("box-sizing", "border-box");
        }

        if (!borders.isEmpty() && myVaadinComponent instanceof com.vaadin.flow.component.shared.InputField) {
            // swing answers the same borders by replacing the one the look and feel gave the component, and its
            // insets are counted inside the size. a vaadin field keeps its own border in the shadow dom, where a
            // class on the host cannot reach it, so it is turned off through the properties it reads
            Style style = myVaadinComponent.getStyle();
            style.set("--vaadin-input-field-border-width", "0");
            style.set("--vaadin-input-field-border-radius", "0");
            style.set("--vaadin-input-field-background", "transparent");

            // the shadow under the field is written into the theme rather than read from a property, so it takes
            // a rule reaching the part itself
            myVaadinComponent.getElement().getClassList().add("consulo-flat-input");
        }

        for (BorderPosition position : BorderPosition.values()) {
            applyBorder(position, borders);
            applyPadding(position, paddings);
        }

        // a corner is shared by two sides, so only a component asking for every side is rounded
        if (borders.size() == BorderPosition.values().length) {
            myVaadinComponent.getElement().getClassList().add(AuraUtility.BorderRadius.MEDIUM);
        }
    }

    private void applyBorder(BorderPosition position, Map<BorderPosition, ColorValue> borders) {
        ClassList classList = myVaadinComponent.getElement().getClassList();

        String edge = switch (position) {
            case TOP -> AuraUtility.Border.TOP;
            case BOTTOM -> AuraUtility.Border.BOTTOM;
            case LEFT -> AuraUtility.Border.LEFT;
            case RIGHT -> AuraUtility.Border.RIGHT;
        };

        boolean present = borders.containsKey(position);
        classList.set(edge, present);

        if (present) {
            classList.add(AuraUtility.BorderColor.CONTRAST_10); // TODO support color
        }
    }

    private void applyPadding(BorderPosition position, Map<BorderPosition, Space> paddings) {
        ClassList classList = myVaadinComponent.getElement().getClassList();

        WebSpace.allPaddingClasses(position).forEach(classList::remove);

        Space space = paddings.get(position);
        if (space != null) {
            classList.add(WebSpace.toPaddingClass(position, space));
        }
    }
}
