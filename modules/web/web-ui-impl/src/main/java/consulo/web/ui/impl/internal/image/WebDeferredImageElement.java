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
package consulo.web.ui.impl.internal.image;

import com.vaadin.flow.dom.Element;
import com.vaadin.flow.dom.ElementAttachEvent;
import com.vaadin.flow.dom.ElementAttachListener;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;

/**
 * Keeps an element on the base of a deferred image until the image is evaluated, and puts the answer into it then.
 * The element holds the picture as its child, since the tag of an element cannot be changed afterwards.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
class WebDeferredImageElement implements ElementAttachListener {
    private final Element myElement;
    private final WebDeferredImageImpl myImage;

    private boolean myEvaluatedShown;

    private WebDeferredImageElement(Element element, WebDeferredImageImpl image) {
        myElement = element;
        myImage = image;
    }

    static void install(Element element, WebDeferredImageImpl image) {
        WebDeferredImageElement deferredElement = new WebDeferredImageElement(element, image);
        deferredElement.show(image.getBase());

        // the evaluation does not wait for the element to reach a page
        image.request();

        element.addAttachListener(deferredElement);
    }

    /**
     * The ui the answer goes to is only known here, and an element can be moved to another one.
     */
    @Override
    public void onAttach(ElementAttachEvent event) {
        if (myEvaluatedShown) {
            return;
        }

        UIAccess uiAccess = UIAccess.current();
        myImage.request().thenAccept(evaluated -> {
            if (evaluated != null && uiAccess.isValid()) {
                uiAccess.give(() -> showEvaluated(evaluated));
            }
        });
    }

    @RequiredUIAccess
    private void showEvaluated(Image evaluated) {
        if (myEvaluatedShown) {
            return;
        }
        myEvaluatedShown = true;

        // the base is mostly the last answer for the same element, there is nothing to send then
        WebImageSpec spec = WebImageUrl.toSpec(evaluated);
        if (spec == null || !spec.equals(WebImageUrl.toSpec(myImage.getBase()))) {
            show(evaluated);
        }
    }

    private void show(Image image) {
        myElement.removeAllChildren();
        myElement.setAttribute("width", String.valueOf(sizeOrDefault(image.getWidth())));
        myElement.setAttribute("height", String.valueOf(sizeOrDefault(image.getHeight())));

        Element content = WebImageElement.toElement(image);
        if (content != null) {
            myElement.appendChild(content);
        }
    }

    private static int sizeOrDefault(int size) {
        return size > 0 ? size : WebImageSpec.DEFAULT_SIZE;
    }
}
