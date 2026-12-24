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

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.page.PendingJavaScriptResult;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.component.popover.PopoverPosition;
import com.vaadin.flow.component.popover.PopoverVariant;
import com.vaadin.flow.dom.Element;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Component;
import consulo.ui.ImageBox;
import consulo.ui.LightPopup;
import consulo.ui.Popup;
import consulo.ui.PopupOptions;
import consulo.ui.PopupPosition;
import consulo.ui.PopupStyle;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.event.PopupCloseEvent;
import consulo.ui.impl.PopupStyleState;
import consulo.ui.impl.ToastPresentation;
import consulo.ui.style.ComponentColors;
import consulo.web.ui.impl.internal.base.FromVaadinComponentWrapper;
import consulo.web.ui.impl.internal.base.TargetVaadin;
import consulo.web.ui.impl.internal.base.VaadinComponentDelegate;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;

/**
 * A popover rather than a dialog - it hangs off its target, it does not dim what is behind it, and it leaves the
 * focus where it was. A dialog is the wrong shape for this: it is placed in the middle of the frame and has to be
 * pushed into position afterwards, and it draws a curtain to catch the click which dismisses it.
 * <p/>
 * Positioning is the popover's own - it measures its target and turns itself around when there is no room, which is
 * work that cannot be done from the server without asking the browser for every box first.
 *
 * @author VISTALL
 * @since 2026-08-02
 */
public class WebLightPopupImpl extends VaadinComponentDelegate<WebLightPopupImpl.Vaadin> implements LightPopup {
    private static final Logger LOG = Logger.getInstance(WebLightPopupImpl.class);

    private static final String RESIZABLE_CLASS = "consulo-resizable-popup";
    private static final String DRAG_STRIP_CLASS = "consulo-popup-drag-strip";
    private static final String CLOSE_ROW_CLASS = "consulo-popup-close-row";
    private static final String CLOSE_BUTTON_CLASS = "consulo-popup-close";
    private static final String CLOSABLE_CLASS = "consulo-closable-popup";
    private static final String MIN_WIDTH_PROPERTY = "--consulo-popup-min-width";
    private static final String ARROW_ANCHOR_CLASS = "consulo-popup-arrow-anchor";
    private static final String BACKGROUND_PROPERTY = "--vaadin-popover-background";
    private static final String BORDER_COLOR_PROPERTY = "--vaadin-popover-border-color";
    private static final String GLASSY_CLASS = "consulo-glassy-popup";
    private static final String GLASSY_BLUR_PROPERTY = "--consulo-popup-glassy-blur";

    /** what is left between a popup and the popup it was opened beside */
    private static final int BESIDE_GAP = 5;

    @StyleSheet("/popup/webLightPopup.css")
    public class Vaadin extends Popover implements FromVaadinComponentWrapper {
        @Override
        public @Nullable Component toUIComponent() {
            return WebLightPopupImpl.this;
        }
    }

    /**
     * A zero sized element parked where the popup should hang from, for anchoring to a place inside a component
     * rather than to the component - a caret has no element of its own to point at.
     */
    private @Nullable Div myAnchor;

    private @Nullable Component myPointTarget;

    private final Div myTitle = new Div();

    private @Nullable Div myDragStrip;

    /**
     * A row of no height holding the close control of a popup which asked for one - the content leaves a strip free
     * at its end, and the control hangs out of the row into that strip.
     */
    private @Nullable Div myCloseRow;

    private @Nullable Component myContent;

    private @Nullable Popup myOwner;

    /**
     * Every popup currently open, innermost first, kept on the ui because a browser session has one of its own.
     * <p/>
     * Escape walks it for the innermost popup which asked to be closable by the key: a popup which never takes
     * the focus cannot answer the key by itself - the keymap owns escape, so the frontend hands it to the platform
     * before anything on the page sees it. {@link consulo.web.ui.impl.internal.base.WebShortcutDispatcher}
     * asks here first, which is the order the desktop already runs in - the hint manager takes escape ahead of the
     * editor action bound to it. The same list is what {@link #closeAll} drains when something opens a popup of
     * its own and everything standing has to go, the way the desktop uses {@code closeAllPopups()}.
     */
    private static final String OPEN_POPUPS = "consulo.open.popups";

    private boolean myRegistered;

    private final PopupOptions myOptions;

    private @Nullable ColorValue myBackgroundColor;

    private final PopupStyleState myStyle = new PopupStyleState();

    private boolean myDisposed;

    public WebLightPopupImpl(PopupOptions options) {
        myOptions = options;

        myTitle.addClassName("consulo-popup-title");
        myTitle.setVisible(false);

        Vaadin popover = getVaadinComponent();

        popover.setPosition(switch (options.getPosition()) {
            case END -> PopoverPosition.END_TOP;
            case START -> PopoverPosition.START_TOP;
            case TOP -> PopoverPosition.TOP_START;
            case BOTTOM -> PopoverPosition.BOTTOM_START;
        });
        popover.setOpenOnClick(false);
        popover.setCloseOnEsc(options.isCancelOnEscape());
        popover.setCloseOnOutsideClick(options.isCancelOnClickOutside());
        popover.setModal(false);
        // the popup reports on what the user is doing somewhere else - the lookup is driven from the editor, and the
        // caret has to stay there while it is up
        popover.setAutofocus(options.isRequestFocus());
        popover.getElement().setAttribute("consulo-keymap-passthrough", !options.isRequestFocus());
        popover.setFocusDelay(0);
        popover.setHoverDelay(0);

        if (options.isRequestFocus()) {
            WebPopupFocus.forwardToContent(popover.getElement(), ":scope > [" + WebPopupFocus.CONTENT_ATTRIBUTE + "]");
            WebPopupFocus.restoreOnClose(popover.getElement());
        }

        // a popover has no grip of its own, so the browser's is used. the box it draws is in the shadow root of the
        // popover and is only reachable as a part of it, which is why the class goes on the popover itself
        if (options.isResizable()) {
            popover.getElement().getClassList().add(RESIZABLE_CLASS);
        }

        if (options.isMovable()) {
            Div dragStrip = new Div();
            dragStrip.addClassName(DRAG_STRIP_CLASS);
            myDragStrip = dragStrip;

            popover.getElement().executeJs(
                """
                const popover = this;
                popover.addEventListener('pointerdown', event => {
                    const strip = event.target.closest && event.target.closest('.' + $0);
                    const overlay = popover.shadowRoot && popover.shadowRoot.querySelector('vaadin-popover-overlay');
                    if (!strip || !overlay || event.button !== 0) {
                        return;
                    }

                    const offset = (overlay.style.translate || '0px 0px').split(' ').map(value => parseFloat(value) || 0);
                    const originX = event.clientX - offset[0];
                    const originY = event.clientY - offset[1];

                    const move = moveEvent => {
                        overlay.style.translate = (moveEvent.clientX - originX) + 'px ' + (moveEvent.clientY - originY) + 'px';
                    };
                    const release = () => {
                        strip.removeEventListener('pointermove', move);
                        strip.removeEventListener('pointerup', release);
                        strip.removeEventListener('pointercancel', release);
                    };

                    strip.setPointerCapture(event.pointerId);
                    strip.addEventListener('pointermove', move);
                    strip.addEventListener('pointerup', release);
                    strip.addEventListener('pointercancel', release);
                    event.preventDefault();
                });
                """,
                DRAG_STRIP_CLASS
            );
        }

        if (options.hasCloseButton()) {
            Div closeButton = new Div(TargetVaadin.to(ImageBox.create(PlatformIconGroup.ideNotificationClose())));
            closeButton.addClassName(CLOSE_BUTTON_CLASS);
            // a press would move the browser focus onto the popup and, once it is closed, off the page's editor; the click
            // still arrives
            closeButton.getElement().addEventListener("mousedown", event -> {
            }).preventDefault();
            closeButton.addClickListener(event -> close());

            Div closeRow = new Div(closeButton);
            closeRow.addClassName(CLOSE_ROW_CLASS);
            myCloseRow = closeRow;
            // the content leaves a strip free at its end, which is where the control stands
            popover.getElement().getClassList().add(CLOSABLE_CLASS);
        }

        popover.addOpenedChangeListener(event -> {
            if (!event.isOpened()) {
                closed();
            }
        });
    }

    @Override
    public Vaadin createVaadinComponent() {
        return new Vaadin();
    }

    @Override
    @RequiredUIAccess
    public void setTitle(@Nullable String title) {
        getVaadinComponent().setAriaLabel(title);

        myTitle.setText(title == null ? "" : title);
        myTitle.setVisible(title != null && !title.isEmpty());
    }

    @Override
    public @Nullable ColorValue getBackgroundColor() {
        return myBackgroundColor;
    }

    @Override
    @RequiredUIAccess
    public void setBackgroundColor(@Nullable ColorValue background) {
        myBackgroundColor = background;

        updateColors();
    }

    @Override
    @RequiredUIAccess
    public void addStyle(PopupStyle style) {
        myStyle.add(style);

        updateColors();
    }

    private void updateColors() {
        Element element = getVaadinComponent().getElement();
        ColorValue background = myStyle.background(myBackgroundColor);
        if (myStyle.isGlassy()) {
            String fill = WebColors.toStyleCssColor(background != null ? background : ComponentColors.LAYOUT);
            int opacity = Math.round(ToastPresentation.GLASSY_OPACITY * 100);
            element.getStyle().set(BACKGROUND_PROPERTY, "color-mix(in srgb, " + fill + " " + opacity + "%, transparent)");
            element.getStyle().set(GLASSY_BLUR_PROPERTY, ToastPresentation.GLASSY_BLUR + "px");
            element.getClassList().add(GLASSY_CLASS);
        }
        else {
            element.getStyle().set(BACKGROUND_PROPERTY, WebColors.toStyleCssColor(background));
        }
        element.getStyle().set(BORDER_COLOR_PROPERTY, WebColors.toStyleCssColor(myStyle.border()));
    }

    @Override
    @RequiredUIAccess
    public void setMinimumWidth(int width) {
        // the overlay lives in the shadow root, so it is reached through a property the part it exposes reads
        getVaadinComponent().getElement().getStyle().set(MIN_WIDTH_PROPERTY, width <= 0 ? null : width + "px");
    }

    @Override
    @RequiredUIAccess
    public void setContent(Component content) {
        Vaadin popover = getVaadinComponent();

        com.vaadin.flow.component.Component contentComponent = TargetVaadin.to(content);
        WebPopupFocus.markContent(contentComponent.getElement());

        popover.removeAll();
        Div closeRow = myCloseRow;
        if (closeRow != null) {
            popover.add(closeRow);
        }
        Div dragStrip = myDragStrip;
        if (dragStrip != null) {
            popover.add(dragStrip);
        }
        popover.add(myTitle);
        popover.add(contentComponent);

        myContent = content;
    }

    @Override
    @RequiredUIAccess
    public void showBy(Component target) {
        checkNotDisposed();

        myPointTarget = null;

        Element ownerContent = contentElementOf(target);
        if (target instanceof Popup owner && ownerContent != null) {
            myOwner = owner;
            showBesideSelection(ownerContent);
            return;
        }

        Vaadin popover = getVaadinComponent();

        boolean arrow = myOptions.hasArrow();
        showArrow(arrow);
        if (arrow) {
            popover.setPosition(switch (myOptions.getPosition()) {
                case END -> PopoverPosition.END;
                case START -> PopoverPosition.START;
                case TOP -> PopoverPosition.TOP;
                case BOTTOM -> PopoverPosition.BOTTOM;
            });
        }

        attachToUI();

        popover.setTarget(TargetVaadin.to(target));
        popover.setOpened(true);
        registerOpen();
    }

    /**
     * The anchor is laid over the box of the owner, a gap wider at both sides, and the popover hangs off the end of
     * it with the tops aligned - turning to the start when the end has no room stays the popover's own. The box is
     * only measurable once the owner is open, and an owner raised a moment ago still is not, so that is waited for.
     * <p/>
     * The page keeps the overlays it has open in a stack and lets only the last of them answer a click outside or
     * escape. This popup is opened after its owner, so while it is up the owner is never the last: a click in this
     * popup cannot dismiss the owner, and neither can anything else. What this popup is offered and does not take
     * itself - a click outside every popup, escape - is therefore handed on to the owner, which answers it as if it
     * were the last.
     * <p/>
     * A press moves the focus of the browser into this popup even when its options do not ask for it - the popover can
     * hold the focus, and an editor in it takes it. The keys belong to the owner then, so the focus goes back to what
     * had it there once the press is over, which leaves a selection made with the mouse alone.
     */
    @Override
    @RequiredUIAccess
    public void showBeside(Popup owner) {
        checkNotDisposed();

        myPointTarget = null;
        myOwner = owner;

        Div anchor = anchor();

        showArrow(false);

        Vaadin popover = getVaadinComponent();
        popover.setPosition(PopoverPosition.END_TOP);

        attachToUI();

        TargetVaadin.to(owner).getElement().executeJs(
            """
            const owner = this;
            const anchor = $0;
            const popover = $1;
            const gap = $2;
            const requestFocus = $3;

            const overlayOf = host => host._overlayElement || (host.shadowRoot && host.shadowRoot.querySelector('#overlay'));
            const boxOf = host => {
                const overlay = overlayOf(host);
                return overlay && overlay.$ ? overlay.$.overlay : null;
            };

            const place = () => {
                const box = boxOf(owner);
                const rect = box ? box.getBoundingClientRect() : null;
                if (!owner.opened || !rect || rect.width === 0 || rect.height === 0) {
                    return false;
                }

                anchor.style.left = (rect.left - gap) + 'px';
                anchor.style.top = rect.top + 'px';
                anchor.style.width = (rect.width + 2 * gap) + 'px';
                anchor.style.height = rect.height + 'px';

                const overlay = overlayOf(popover);
                if (overlay && overlay._updatePosition) {
                    overlay._updatePosition();
                }
                return true;
            };

            const handOn = (type, declined) => event => {
                const state = popover.$consuloBeside;
                const source = event.detail && event.detail.sourceEvent;
                if (!state || !source || !declined() || !state.owner.opened) {
                    return;
                }

                const ownerOverlay = overlayOf(state.owner);
                if (!ownerOverlay) {
                    return;
                }

                // a click in another popup is that popup's business, the way it is without this one
                if (type === 'vaadin-overlay-outside-click' && source.composedPath().some(
                    node => node.getAttribute && node.getAttribute('part') === 'overlay')) {
                    return;
                }

                const handed = new CustomEvent(type, {cancelable: true, detail: {sourceEvent: source}});
                ownerOverlay.dispatchEvent(handed);
                if (ownerOverlay.opened && !handed.defaultPrevented) {
                    ownerOverlay.close(source);
                }
            };

            const returnFocus = () => {
                let pressed = false;

                const giveBack = () => setTimeout(() => {
                    const state = popover.$consuloBeside;
                    if (!state || pressed || !state.owner.opened || !popover.contains(document.activeElement)) {
                        return;
                    }

                    const keyboard = state.keyboard;
                    const target = keyboard && state.owner.contains(keyboard) ? keyboard : state.owner;
                    target.focus({preventScroll: true});
                });

                const released = () => {
                    window.removeEventListener('pointerup', released, true);
                    window.removeEventListener('pointercancel', released, true);
                    pressed = false;
                    giveBack();
                };

                popover.addEventListener('pointerdown', () => {
                    pressed = true;
                    window.addEventListener('pointerup', released, true);
                    window.addEventListener('pointercancel', released, true);
                }, true);

                popover.addEventListener('focusin', event => {
                    const state = popover.$consuloBeside;
                    if (state && event.relatedTarget && state.owner.contains(event.relatedTarget)) {
                        state.keyboard = event.relatedTarget;
                    }
                    giveBack();
                });
            };

            const watch = () => {
                const previous = popover.$consuloBeside;
                if (previous) {
                    previous.observer.disconnect();
                }

                // the owner grows and shrinks with what it lists, and this popup is held by its edge
                const observer = new ResizeObserver(() => place());
                observer.observe(boxOf(owner));
                popover.$consuloBeside = {owner: owner, observer: observer, keyboard: previous ? previous.keyboard : null};

                if (popover.$consuloBesideInstalled) {
                    return;
                }
                popover.$consuloBesideInstalled = true;

                popover.addEventListener('opened-changed', event => {
                    const state = popover.$consuloBeside;
                    if (state && !event.detail.value) {
                        state.observer.disconnect();
                        popover.$consuloBeside = null;
                    }
                });

                if (!requestFocus) {
                    returnFocus();
                }

                (popover.updateComplete || Promise.resolve()).then(() => {
                    const overlay = overlayOf(popover);
                    if (!overlay) {
                        return;
                    }
                    overlay.addEventListener('vaadin-overlay-outside-click',
                        handOn('vaadin-overlay-outside-click', () => popover.noCloseOnOutsideClick));
                    overlay.addEventListener('vaadin-overlay-escape-press',
                        handOn('vaadin-overlay-escape-press', () => popover.noCloseOnEsc));
                });
            };

            return new Promise(resolve => {
                let attempts = 100;
                const attempt = () => {
                    if (place()) {
                        watch();
                        resolve(true);
                    }
                    else if (--attempts > 0) {
                        setTimeout(attempt, 20);
                    }
                    else {
                        resolve(false);
                    }
                };
                attempt();
            });
            """,
            anchor.getElement(), popover.getElement(), BESIDE_GAP, myOptions.isRequestFocus()
        ).then(Boolean.class, placed -> {
            // a popup which is already up was only moved - opening it again would build the overlay anew
            if (myDisposed || !Boolean.TRUE.equals(placed) || popover.isOpened()) {
                return;
            }

            popover.setTarget(anchor);
            popover.setOpened(true);
            registerOpen();
        }, error -> LOG.error("Failed to position popup: " + error));
    }

    /**
     * A popover is not a dialog: it does not put itself on the page when it opens, so an unattached one opens into
     * nothing at all.
     */
    @RequiredUIAccess
    private void attachToUI() {
        Vaadin popover = getVaadinComponent();
        if (popover.getParent().isPresent()) {
            return;
        }

        UI ui = ui();
        if (ui == null) {
            return;
        }

        if (ui.hasModalComponent()) {
            ui.addToModalComponent(popover);
        }
        else {
            ui.add(popover);
        }
    }

    @RequiredUIAccess
    private void registerOpen() {
        if (myRegistered) {
            return;
        }

        Deque<WebLightPopupImpl> popups = openPopups(ui());
        if (popups != null) {
            popups.push(this);
            myRegistered = true;
        }
    }

    /**
     * Only a popup which asked not to take the focus answers escape from here - one which has it is given the key
     * by the browser and the popover closes itself.
     */
    private boolean isEscapable() {
        return myOptions.isCancelOnEscape() && !myOptions.isRequestFocus();
    }

    private @Nullable UI ui() {
        return getVaadinComponent().getUI().orElseGet(UI::getCurrent);
    }

    @SuppressWarnings("unchecked")
    private static @Nullable Deque<WebLightPopupImpl> openPopups(@Nullable UI ui) {
        if (ui == null) {
            return null;
        }

        Deque<WebLightPopupImpl> popups = (Deque<WebLightPopupImpl>) ComponentUtil.getData(ui, OPEN_POPUPS);
        if (popups == null) {
            popups = new ArrayDeque<>();
            ComponentUtil.setData(ui, OPEN_POPUPS, popups);
        }
        return popups;
    }

    /**
     * Closes the innermost popup escape belongs to.
     *
     * @return whether the key was taken, so the caller leaves it alone rather than passing it to the keymap
     */
    @RequiredUIAccess
    public static boolean closeTopEscapable(@Nullable UI ui) {
        Deque<WebLightPopupImpl> popups = openPopups(ui);
        if (popups == null) {
            return false;
        }

        for (WebLightPopupImpl popup : popups) {
            if (popup.isEscapable()) {
                popup.close();
                return true;
            }
        }
        return false;
    }

    /**
     * Closes every popup standing, outermost last. What the desktop reaches through
     * {@code IdeEventQueueProxy.closeAllPopups()} - something is about to put a popup of its own up, and whatever
     * is open belongs to a click that is no longer the current one.
     */
    @RequiredUIAccess
    public static void closeAll(@Nullable UI ui) {
        Deque<WebLightPopupImpl> popups = openPopups(ui);
        if (popups == null) {
            return;
        }

        for (WebLightPopupImpl popup : new ArrayList<>(popups)) {
            popup.close();
        }
    }

    @Override
    @RequiredUIAccess
    public void showAt(Component target, int x, int y, int anchorHeight) {
        checkNotDisposed();

        // the anchor is put where the point is and the popover hangs off that, so the placement - and the turning
        // around when there is no room below - stays the popover's own rather than being computed here.
        // it cannot live inside the target: a component which owns its light dom - a grid does - drops whatever it
        // does not recognise, so it is placed on the page and moved to where the target is instead
        Div anchor = anchor();

        anchor.getStyle().set("height", Math.max(anchorHeight, 1) + "px");

        boolean arrow = myOptions.hasArrow();
        showArrow(arrow);
        if (arrow) {
            switch (myOptions.getPosition()) {
                case END -> getVaadinComponent().setPosition(PopoverPosition.END);
                case START -> getVaadinComponent().setPosition(PopoverPosition.START);
                default -> {
                }
            }
        }

        // a popup which is already up is only moved. re-targeting an open popover tears the overlay down and builds
        // it again, which is every row of the list back over the wire for one typed character
        Vaadin popover = getVaadinComponent();
        boolean open = !popover.isOpened();

        // an element which is not on the page yet cannot be passed to a script, and the popover is one of the two
        // the placement below needs
        attachToUI();

        myPointTarget = target;

        Div anchorToShow = anchor;
        // only the browser knows where the target ended up, and the popover has to be opened against an anchor
        // which is already in place - opening first would measure it at the top left of the page
        placeAnchor(target, anchorToShow, x, y).then(Boolean.class, positioned -> {
            if (myDisposed || !open) {
                return;
            }

            popover.setTarget(anchorToShow);
            popover.setOpened(true);
            registerOpen();
        }, error -> LOG.error("Failed to position popup: " + error));
    }

    @Override
    @RequiredUIAccess
    public void moveTo(int x, int y, int anchorHeight) {
        Component target = myPointTarget;
        Div anchor = myAnchor;
        if (myDisposed || target == null || anchor == null) {
            return;
        }

        anchor.getStyle().set("height", Math.max(anchorHeight, 1) + "px");

        placeAnchor(target, anchor, x, y).then(Boolean.class, positioned -> {
        }, error -> LOG.error("Failed to move popup: " + error));
    }

    /**
     * vaadin-overlay only re-measures its position target from scroll, resize and its own observeMove, and none of
     * those see a target moved by a style change - PositionMixin leaves the overlay at the last place it computed, so
     * an open popup has to be told to measure again
     */
    private PendingJavaScriptResult placeAnchor(Component target, Div anchor, int x, int y) {
        return TargetVaadin.to(target).getElement().executeJs(
            """
            const rect = this.getBoundingClientRect();
            $0.style.left = (rect.left + $1) + 'px';
            $0.style.top = (rect.top + $2) + 'px';
            const overlay = $3.shadowRoot && $3.shadowRoot.querySelector('vaadin-popover-overlay');
            if (overlay && overlay._updatePosition) {
                overlay._updatePosition();
            }
            return true;
            """,
            anchor.getElement(), x, y, getVaadinComponent().getElement()
        );
    }

    private static @Nullable Element contentElementOf(Component popup) {
        if (popup instanceof WebLightPopupImpl light) {
            return light.contentElement();
        }
        if (popup instanceof WebHeavyPopupImpl heavy) {
            return heavy.contentElement();
        }
        return null;
    }

    @Nullable Element contentElement() {
        return myContent == null ? null : TargetVaadin.to(myContent).getElement();
    }

    @RequiredUIAccess
    private void showBesideSelection(Element ownerContent) {
        Div anchor = anchor();

        showArrow(false);

        Vaadin popover = getVaadinComponent();

        attachToUI();

        ownerContent.executeJs(
            """
            const row = this.querySelector('[selected]') || this;
            const rect = row.getBoundingClientRect();
            $0.style.left = (rect.right - 1) + 'px';
            $0.style.top = rect.top + 'px';
            $0.style.height = Math.max(rect.height, 1) + 'px';
            return true;
            """,
            anchor.getElement()
        ).then(Boolean.class, positioned -> {
            if (myDisposed) {
                return;
            }

            popover.setTarget(anchor);
            popover.setOpened(true);
            registerOpen();
        }, error -> LOG.error("Failed to position popup: " + error));
    }

    @RequiredUIAccess
    private void showArrow(boolean arrow) {
        Vaadin popover = getVaadinComponent();
        if (arrow) {
            popover.addThemeVariants(PopoverVariant.ARROW);
        }
        else {
            popover.removeThemeVariants(PopoverVariant.ARROW);
        }

        Div anchor = myAnchor;
        if (anchor != null) {
            PopupPosition position = myOptions.getPosition();
            anchor.setClassName(ARROW_ANCHOR_CLASS, arrow && (position == PopupPosition.TOP || position == PopupPosition.BOTTOM));
        }
    }

    @RequiredUIAccess
    private Div anchor() {
        Div anchor = myAnchor;
        if (anchor == null) {
            anchor = new Div();
            anchor.getStyle()
                .set("position", "fixed")
                .set("width", "1px")
                .set("pointer-events", "none");

            UI.getCurrent().add(anchor);
            myAnchor = anchor;
        }
        return anchor;
    }

    @RequiredUIAccess
    private void checkNotDisposed() {
        if (myDisposed) {
            throw new IllegalArgumentException("LightPopup already disposed");
        }
    }

    @Override
    @RequiredUIAccess
    public void close() {
        if (myDisposed) {
            return;
        }

        getVaadinComponent().setOpened(false);

        closed();
    }

    /**
     * Runs for both an api close and a dismissal from the browser, so anything registered through
     * {@link #addCloseListener} sees every close.
     */
    @RequiredUIAccess
    private void closed() {
        if (leavePage()) {
            Disposer.dispose(this);
        }
    }

    /**
     * Takes the popup off the page and tells whoever listens for the close, once - a popup which never opened is
     * closed the same way.
     *
     * @return {@code false} when the popup was closed already
     */
    @RequiredUIAccess
    private boolean leavePage() {
        if (myDisposed) {
            return false;
        }

        myDisposed = true;

        if (myRegistered) {
            myRegistered = false;

            Deque<WebLightPopupImpl> popups = openPopups(ui());
            if (popups != null) {
                popups.remove(this);
            }
        }

        if (myAnchor != null) {
            myAnchor.getElement().removeFromParent();
            myAnchor = null;
        }
        myPointTarget = null;

        getVaadinComponent().getElement().removeFromParent();

        Popup owner = myOwner;
        Element ownerContent = owner == null ? null : contentElementOf(owner);
        if (owner != null && ownerContent != null && owner.isVisible() && myOptions.isRequestFocus()) {
            ownerContent.executeJs("if (typeof this.focus === 'function') { this.focus(); }");
        }

        getListenerDispatcher(PopupCloseEvent.class).onEvent(new PopupCloseEvent(this));

        return true;
    }

    @Override
    public boolean isVisible() {
        return !myDisposed && getVaadinComponent().isOpened();
    }

    @Override
    public void dispose() {
        if (myDisposed) {
            return;
        }

        // disposed by what it was registered under rather than closed, which need not happen inside a request of the
        // ui the popup is on - and nothing of a page may be touched from outside of one
        UI ui = getVaadinComponent().getUI().orElse(null);
        if (ui == null || ui == UI.getCurrent()) {
            closeDisposed();
        }
        else {
            getUIAccess(ui).give(this::closeDisposed);
        }
    }

    @RequiredUIAccess
    private void closeDisposed() {
        // the popup is marked closed before the popover is, so the popover closing is not taken for a close of its own
        if (leavePage()) {
            getVaadinComponent().setOpened(false);
        }
    }
}
