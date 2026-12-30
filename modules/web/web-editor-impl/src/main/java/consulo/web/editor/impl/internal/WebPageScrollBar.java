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
package consulo.web.editor.impl.internal;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.html.Div;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.web.ui.impl.internal.base.FromVaadinComponentWrapper;
import consulo.web.ui.impl.internal.base.VaadinComponentDelegate;
import org.jspecify.annotations.Nullable;

import java.util.function.IntConsumer;

/**
 * The scroll bar of a {@link WebPagedEditorImpl}. An empty element which scrolls over a spacer, as only an element which
 * scrolls has a bar drawn by the browser.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
class WebPageScrollBar extends VaadinComponentDelegate<WebPageScrollBar.Vaadin> {
    public class Vaadin extends Div implements FromVaadinComponentWrapper {
        @Override
        public @Nullable Component toUIComponent() {
            return WebPageScrollBar.this;
        }

        @Override
        protected void onAttach(AttachEvent attachEvent) {
            super.onAttach(attachEvent);

            getElement().executeJs(INSTALL);
            push();
        }
    }

    private static final String PAGE_EVENT = "consulo-page-selected";

    /**
     * How many pixels stand for a page. Browsers limit the height of an element, a text with more pages gets less of them.
     */
    private static final int MAX_PAGE_PIXELS = 40;
    private static final int MAX_PIXELS = 4_000_000;

    /**
     * While the user scrolls the bar stays where they hold it, what the server says meanwhile is applied afterwards.
     */
    private static final String INSTALL = """
        const bar = this;
        if (bar.$consuloPages) {
            return;
        }
        const state = bar.$consuloPages = { page: 0, step: 1, sent: 0, sendTimer: 0, idleTimer: 0 };
        const spacer = document.createElement('div');
        spacer.style.width = '1px';
        bar.appendChild(spacer);
        state.apply = () => {
            spacer.style.height = 'calc(100% + ' + (state.count * state.step) + 'px)';
            state.expected = Math.round(state.page * state.step);
            bar.scrollTop = state.expected;
        };
        const send = () => {
            state.sendTimer = 0;
            const page = Math.round(bar.scrollTop / state.step);
            if (page !== state.sent) {
                state.sent = page;
                bar.dispatchEvent(new CustomEvent('consulo-page-selected', { detail: { page: page } }));
            }
        };
        bar.addEventListener('scroll', () => {
            if (Math.abs(bar.scrollTop - state.expected) < 1) {
                return;
            }
            state.expected = -1;
            if (!state.sendTimer) {
                state.sendTimer = setTimeout(send, 80);
            }
            clearTimeout(state.idleTimer);
            state.idleTimer = setTimeout(() => {
                state.idleTimer = 0;
                state.apply();
            }, 700);
        });
        """;

    private static final String UPDATE = """
        const state = this.$consuloPages;
        state.page = $0;
        state.count = $1;
        state.step = $2;
        state.sent = state.page;
        if (!state.idleTimer) {
            state.apply();
        }
        """;

    private int myPage;
    private int myPageCount;

    WebPageScrollBar(@RequiredUIAccess IntConsumer pageConsumer) {
        Vaadin vaadin = getVaadinComponent();
        vaadin.addClassName("web-page-scroll-bar");
        vaadin.getElement()
            .addEventListener(PAGE_EVENT, event -> pageConsumer.accept(event.getEventData().path("event.detail.page").asInt(0)))
            .addEventData("event.detail.page");
    }

    @Override
    public Vaadin createVaadinComponent() {
        return new Vaadin();
    }

    @RequiredUIAccess
    void setPage(int page, int pageCount) {
        if (myPage == page && myPageCount == pageCount) {
            return;
        }

        myPage = page;
        myPageCount = pageCount;

        if (getVaadinComponent().isAttached()) {
            push();
        }
    }

    private void push() {
        double pagePixels = Math.min(MAX_PAGE_PIXELS, (double) MAX_PIXELS / Math.max(1, myPageCount));
        getVaadinComponent().getElement().executeJs(UPDATE, myPage, myPageCount, pagePixels);
    }
}
