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

import com.vaadin.flow.dom.Element;
import consulo.web.ui.impl.internal.base.VaadinComponentDelegate;

/**
 * @author VISTALL
 * @since 2026-10-01
 */
final class WebPopupFocus {
    static final String CONTENT_ATTRIBUTE = "consulo-popup-content";

    private WebPopupFocus() {
    }

    static void markContent(Element content) {
        content.setAttribute(CONTENT_ATTRIBUTE, true);
    }

    static void restoreOnClose(Element host) {
        host.executeJs(
            """
            const deepActive = () => {
                let active = document.activeElement;
                while (active && active.shadowRoot && active.shadowRoot.activeElement) {
                    active = active.shadowRoot.activeElement;
                }
                return active;
            };

            const owns = element => element && element !== document.body && !this.contains(element);

            const initial = deepActive();
            this.$consuloRestoreFocus = owns(initial) ? initial : null;

            this.addEventListener('opened-changed', event => {
                if (event.detail.value) {
                    if (!this.$consuloRestoreFocus) {
                        const active = deepActive();
                        this.$consuloRestoreFocus = owns(active) ? active : null;
                    }
                    return;
                }

                const target = this.$consuloRestoreFocus;
                this.$consuloRestoreFocus = null;

                const active = deepActive();
                if (target && target.isConnected && (!active || active === document.body || this.contains(active))) {
                    target.focus();
                }
            });
            """
        );
    }

    static void forwardToContent(Element host, String contentSelector) {
        host.executeJs(
            """
            this.addEventListener('focus', event => {
                if (event.target !== this) {
                    return;
                }

                const content = this.querySelector($0);
                if (!content) {
                    return;
                }

                // a component of the content which asked for the focus before the popup opened gets it
                const requested = content.querySelector('[' + $1 + ']');
                const target = requested || content;
                if (typeof target.focus === 'function') {
                    target.focus();
                }

                // a layout does not take the focus - the list it holds does, the rows of a popup with a hint under them
                const list = document.activeElement === this ? content.querySelector('vaadin-list-box') : null;
                if (list) {
                    list.focus();
                }
            });

            // the popover asks for the focus as its overlay opens. one opened in the same step it is attached in is not
            // drawn by then, and the request is lost - the keys would go on to what the popup was opened from
            const ensureFocus = () => requestAnimationFrame(() => requestAnimationFrame(() => {
                if (this.opened && this.isConnected && !this.contains(document.activeElement)) {
                    this.focus();
                }
            }));
            this.addEventListener('opened-changed', event => {
                if (event.detail.value) {
                    ensureFocus();
                }
            });
            if (this.opened) {
                ensureFocus();
            }
            """,
            contentSelector,
            VaadinComponentDelegate.FOCUS_REQUEST_ATTRIBUTE
        );
    }
}
