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
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.HtmlLabel;
import consulo.ui.LabelOptions;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.HyperlinkEvent;
import consulo.ui.image.Image;
import consulo.web.ui.impl.internal.base.WebInputDetails;
import consulo.web.ui.impl.internal.image.WebImageConverter;
import consulo.web.ui.impl.internal.vaadin.VaadinLabelComponentBase;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2026-08-23
 */
public class WebHtmlLabelImpl extends WebLabelBase<WebHtmlLabelImpl.Vaadin> implements HtmlLabel {
    public class Vaadin extends VaadinLabelComponentBase {
        public Vaadin() {
            // unlike a plain label, a longer text goes on in the next line
            getStyle().set("white-space", "normal");
        }

        /**
         * The markup is the content, so it replaces the text node the base would build.
         */
        @Override
        protected void updateContent() {
            LocalizeValue text = getTextValue();
            String html = WebSearchHighlight.markupHtml(text == null ? "" : text.get(), getSearchHighlight());

            getElement().removeAllChildren();

            Image image = getImage();
            if (image == null) {
                getElement().setProperty("innerHTML", html);
                return;
            }

            getElement().removeProperty("innerHTML");

            Element icon = WebImageConverter.getImage(image).getElement();
            icon.getStyle().set("vertical-align", "middle");
            icon.getClassList().add("me-xs");

            Element markup = new Element("span");
            markup.setProperty("innerHTML", html);

            getElement().appendChild(icon, markup);
        }

        @Override
        public @Nullable Component toUIComponent() {
            return WebHtmlLabelImpl.this;
        }
    }

    @RequiredUIAccess
    public WebHtmlLabelImpl(LocalizeValue html, LabelOptions options) {
        super(html, options);

        WebInputDetails.addClickEventListener(getVaadinComponent().getElement(), "click", (event, details) -> {
            String href = event.getEventData().path("event.target.closest('a').getAttribute('href')").asString("");
            getListenerDispatcher(HyperlinkEvent.class).onEvent(new HyperlinkEvent(this, href, details));
        })
            .setFilter("event.target.closest('a') != null")
            .addEventData("event.target.closest('a').getAttribute('href')")
            .preventDefault();
    }

    @Override
    public Vaadin createVaadinComponent() {
        return new Vaadin();
    }
}
