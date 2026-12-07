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

import com.vaadin.flow.component.Tag;
import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.dom.Style;
import consulo.codeEditor.internal.skeleton.EditorSkeletonFrameState;
import consulo.codeEditor.internal.skeleton.EditorSkeletonLayout;
import consulo.codeEditor.internal.skeleton.EditorSkeletonPalette;
import consulo.codeEditor.internal.skeleton.EditorSkeletonTimeline;
import consulo.ui.Component;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import consulo.web.ui.impl.internal.base.FromVaadinComponentWrapper;
import consulo.web.ui.impl.internal.base.VaadinComponentDelegate;
import consulo.web.ui.impl.internal.vaadin.SimpleComponent;
import org.jspecify.annotations.Nullable;

/**
 * The editor skeleton of the web frontend: the layout, the durations and the colors are shared with other frontends,
 * the blocks are elements and the timeline is a CSS animation, which starts again on every showing.
 *
 * @author VISTALL
 * @since 2026-12-07
 */
public class WebEditorSkeletonImpl extends VaadinComponentDelegate<WebEditorSkeletonImpl.Vaadin> {
    /**
     * The browser lays the page out, so the blocks are made for an area which is bigger than any editor, the rest is clipped
     */
    private static final int AREA_WIDTH = 1200;
    private static final int AREA_HEIGHT = 2200;

    @Tag("div")
    @StyleSheet("/editorSkeleton/webEditorSkeleton.css")
    public class Vaadin extends SimpleComponent implements FromVaadinComponentWrapper {
        @Override
        public @Nullable Component toUIComponent() {
            return WebEditorSkeletonImpl.this;
        }
    }

    public WebEditorSkeletonImpl() {
        Vaadin vaadin = getVaadinComponent();
        vaadin.addClassName("consulo-editor-skeleton");

        Style style = vaadin.getStyle();
        style.set("--consulo-editor-skeleton-fade-in", EditorSkeletonTimeline.DEFAULT_FADE_IN_MS + "ms");
        style.set("--consulo-editor-skeleton-pulse", EditorSkeletonTimeline.DEFAULT_PULSE_DURATION_MS + "ms");

        Div blocks = new Div();
        blocks.addClassName("consulo-editor-skeleton-blocks");
        EditorSkeletonLayout.layout(AREA_WIDTH, AREA_HEIGHT, new EditorSkeletonLayout.Painter() {
            @Override
            public void block(int x, int y, int width, int height) {
                blocks.getElement().appendChild(element("consulo-editor-skeleton-block", x, y, width, height).getElement());
            }

            @Override
            public void border(int x, int y, int width, int height) {
                blocks.getElement().appendChild(element("consulo-editor-skeleton-border", x, y, width, height).getElement());
            }
        });
        vaadin.getElement().appendChild(blocks.getElement());
    }

    private static Div element(String className, int x, int y, int width, int height) {
        Div div = new Div();
        div.addClassName(className);
        Style style = div.getStyle();
        style.set("left", x + "px");
        style.set("top", y + "px");
        style.set("width", width + "px");
        style.set("height", height + "px");
        return div;
    }

    @Override
    public Vaadin createVaadinComponent() {
        return new Vaadin();
    }

    @Override
    public void setBackgroundColor(@Nullable ColorValue background) {
        super.setBackgroundColor(background);

        Style style = getVaadinComponent().getStyle();
        if (background == null) {
            style.remove("--consulo-editor-skeleton-block");
        }
        else {
            // the color of the blocks at full contrast, the fade-in and the pulse are the opacity of the blocks
            RGBColor blocks = new EditorSkeletonPalette(background.toRGB()).blocksColor(new EditorSkeletonFrameState(1.0, 1.0));
            style.set("--consulo-editor-skeleton-block", "rgb(" + blocks.getRed() + ", " + blocks.getGreen() + ", " + blocks.getBlue() + ")");
        }
    }
}
