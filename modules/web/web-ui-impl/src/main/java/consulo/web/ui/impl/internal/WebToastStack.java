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

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.notification.Notification;
import consulo.ui.Toast;
import consulo.ui.internal.ToastInternal;
import consulo.web.ui.impl.internal.base.TargetVaadin;
import org.jspecify.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The toasts floating over one window of a tab: every toast in a notification of its own in the bottom right corner -
 * vaadin stacks them, the newest at the bottom, above dialogs too - with the card of the notification taken away, the
 * toast draws itself. The corner is the one of the area of the window: the browser keeps how far it is from the corner
 * of the page in {@code --consulo-toast-right} and {@code --consulo-toast-bottom}, which pad the notifications.
 * <p/>
 * The notifications belong to the window: vaadin puts a notification without a parent into the modal dialog which is
 * open at the moment, and it would close together with the dialog. While a modal dialog is up the toasts of the
 * window under it are inert, as the window is, and stay below the dialog even when they come later than it - they would
 * cover its buttons otherwise.
 *
 * @author VISTALL
 * @since 2026-10-16
 */
public final class WebToastStack {
    /**
     * Vaadin lifts the container of the notifications over everything when it opens and with every notification which is
     * added. It is kept open from the start by an invisible child, so a dialog comes above it, and is not lifted while a
     * modal dialog is up.
     */
    private static final String KEEP_BELOW_DIALOGS = """
        customElements.whenDefined('vaadin-notification').then(() => {
            const Notification = customElements.get('vaadin-notification');
            if (Notification._container && Notification._container.consuloBelowDialogs) {
                return;
            }

            let container = Notification._container;
            if (!container) {
                container = Notification._container = document.createElement('vaadin-notification-container');
                document.body.appendChild(container);
            }
            container.consuloBelowDialogs = true;

            const keeper = document.createElement('div');
            keeper.hidden = true;
            container.appendChild(keeper);

            const bringToFront = container.bringToFront;
            container.bringToFront = () => {
                if (!document.querySelector('vaadin-dialog[opened][aria-modal="true"]')) {
                    bringToFront.call(container);
                }
            };
            container.opened = true;
        });
        """;

    private static final String LIFT_ABOVE_DIALOGS = """
        const container = document.querySelector('vaadin-notification-container');
        if (container && container.matches(':popover-open')) {
            container.hidePopover();
            container.showPopover();
        }
        """;

    private final Component myOwner;
    private final boolean myOwnerIsDialog;
    private final Map<Toast, Notification> myNotifications = new IdentityHashMap<>();

    /**
     * @param owner         the root of the window - the notifications are its children
     * @param ownerIsDialog whether the window is a dialog, its toasts are above it
     */
    public WebToastStack(Component owner, boolean ownerIsDialog) {
        myOwner = owner;
        myOwnerIsDialog = ownerIsDialog;

        if (!ownerIsDialog) {
            if (owner.isAttached()) {
                keepBelowDialogs();
            }
            // the page is a new one
            owner.addAttachListener(event -> keepBelowDialogs());
        }
    }

    private void keepBelowDialogs() {
        myOwner.getElement().executeJs(KEEP_BELOW_DIALOGS);
    }

    public void show(Toast toast) {
        if (myNotifications.containsKey(toast)) {
            return;
        }
        if (toast instanceof ToastInternal internal) {
            internal.setShadow(true);
        }
        Notification notification = new Notification();
        notification.setPosition(Notification.Position.BOTTOM_END);
        notification.setDuration(0);
        notification.addThemeName("consulo-toast");
        notification.add(TargetVaadin.to(toast));
        myNotifications.put(toast, notification);
        myOwner.getElement().appendChild(notification.getElement());
        notification.open();
        if (myOwnerIsDialog) {
            notification.getElement().executeJs(LIFT_ABOVE_DIALOGS);
        }
    }

    public void setArea(@Nullable Component area) {
        if (area != null) {
            area.getElement().executeJs(
                "const area = this;" +
                    "if (window.consuloToastArea) { window.consuloToastArea.disconnect(); }" +
                    "const style = document.documentElement.style;" +
                    "const update = () => {" +
                    "  if (!area.isConnected) { return; }" +
                    "  const bounds = area.getBoundingClientRect();" +
                    "  const page = document.documentElement;" +
                    "  style.setProperty('--consulo-toast-right', Math.max(0, page.clientWidth - bounds.right) + 'px');" +
                    "  style.setProperty('--consulo-toast-bottom', Math.max(0, page.clientHeight - bounds.bottom) + 'px');" +
                    "};" +
                    "const observer = new ResizeObserver(update);" +
                    "observer.observe(area);" +
                    "observer.observe(document.body);" +
                    "window.consuloToastArea = observer;" +
                    "update();"
            );
            return;
        }

        UI ui = UI.getCurrent();
        if (ui != null) {
            ui.getPage().executeJs(
                "if (window.consuloToastArea) { window.consuloToastArea.disconnect(); window.consuloToastArea = null; }" +
                    "document.documentElement.style.removeProperty('--consulo-toast-right');" +
                    "document.documentElement.style.removeProperty('--consulo-toast-bottom');"
            );
        }
    }

    public void hide(Toast toast) {
        Notification notification = myNotifications.remove(toast);
        if (notification != null) {
            notification.close();
            notification.getElement().removeFromParent();
        }
    }
}
