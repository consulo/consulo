// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.language.editor.impl.internal.intention.preview;

import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.ui.Component;
import consulo.ui.HtmlView;
import consulo.ui.Label;
import consulo.ui.PseudoComponent;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.RGBColor;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.layout.WrappedLayout;
import consulo.ui.style.ComponentColors;
import consulo.ui.util.ColorValueUtil;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import java.net.URL;

/**
 * What the preview popup shows: one panel at a time - the preview of the selected item, or the text which stands in
 * for it. The panels are made here and kept by {@link IntentionPreviewPopupUpdateProcessor}, which outlives the popup.
 */
final class IntentionPreviewComponent implements PseudoComponent {
    private static final Logger LOG = Logger.getInstance(IntentionPreviewComponent.class);

    private static final Key<Boolean> NO_PREVIEW_PANEL = Key.create("intention.preview.no.preview");
    private static final Key<HtmlContent> HTML_CONTENT = Key.create("intention.preview.html.content");

    private static final RGBColor TRANSPARENT = new RGBColor(0, 0, 0, 0);

    /**
     * The view of an html panel and the document it draws.
     */
    private record HtmlContent(HtmlView view, HtmlView.RenderData renderData) {
    }

    private final VerticalLayout myRoot;
    private final WrappedLayout myMultiPanel;
    private final Runnable myResized;
    private @Nullable Component mySelected;

    /**
     * @param resized called on the UI thread when the shown panel got its size after it was selected
     */
    @RequiredUIAccess
    IntentionPreviewComponent(@RequiredUIAccess Runnable resized) {
        myResized = resized;
        myMultiPanel = WrappedLayout.create();

        // a row of no height which is as wide as the popup is at least: the popup takes the size of its content,
        // and a panel of one short line would make it a narrow one which changes its width with every item
        VerticalLayout minWidth = VerticalLayout.create(Space.NONE);
        minWidth.setWidth(IntentionPreviewPopupUpdateProcessor.MIN_WIDTH);
        minWidth.setHeight(0);

        myRoot = VerticalLayout.create(Space.NONE);
        myRoot.add(minWidth);
        myRoot.add(myMultiPanel);
    }

    @Override
    public Component getComponent() {
        return myRoot;
    }

    /**
     * Shows the panel in place of the one shown before.
     */
    @RequiredUIAccess
    void select(Component panel) {
        if (mySelected == panel) {
            return;
        }
        mySelected = panel;
        myMultiPanel.set(panel);

        HtmlContent html = panel.getUserData(HTML_CONTENT);
        if (html != null) {
            // drawn each time the panel is shown: what a view was told to draw does not have to outlive its removal
            html.view().render(html.renderData()).whenCompleteAsync((result, error) -> {
                if (error != null) {
                    LOG.warn("Cannot render an intention preview", error);
                }
                myResized.run();
            }, UIAccess.current());
        }
    }

    /**
     * Takes the shown panel out, so that it is not gone together with the popup this component is the content of.
     */
    @RequiredUIAccess
    void release() {
        mySelected = null;
        myMultiPanel.set((Component) null);
    }

    @RequiredUIAccess
    static Component createLoadingPanel() {
        return createTextPanel(CodeInsightLocalize.intentionPreviewLoadingPreview());
    }

    @RequiredUIAccess
    static Component createNoPreviewPanel() {
        Component panel = createTextPanel(CodeInsightLocalize.intentionPreviewNoAvailableText());
        panel.putUserData(NO_PREVIEW_PANEL, Boolean.TRUE);
        return panel;
    }

    static boolean isNoPreviewPanel(Component component) {
        return component.getUserData(NO_PREVIEW_PANEL) != null;
    }

    @RequiredUIAccess
    static Component createHtmlPanel(IntentionPreviewInfo.Html htmlInfo) {
        HtmlView view = HtmlView.create();
        view.setSizeToContent(true);
        view.setBackgroundColor(TRANSPARENT);

        DockLayout panel = wrapToPanel(view);
        if (htmlInfo.infoKind() == IntentionPreviewInfo.InfoKind.ERROR) {
            panel.setBackgroundColor(ComponentColors.NOTIFICATION_ERROR_BACKGROUND);
        }
        panel.putUserData(
            HTML_CONTENT,
            new HtmlContent(view, new HtmlView.RenderData(htmlInfo.content().toString(), getHtmlCss(), new URL[0]))
        );
        return panel;
    }

    @RequiredUIAccess
    private static Component createTextPanel(LocalizeValue text) {
        return wrapToPanel(Label.create(text));
    }

    @RequiredUIAccess
    private static DockLayout wrapToPanel(Component component) {
        DockLayout panel = DockLayout.create(Space.NONE);
        panel.center(component);
        panel.paddingBuilder().verticalSet(Space.SMALL).horizontalSet(Space.MEDIUM).apply();
        return panel;
    }

    /**
     * The document is drawn on the background of the panel, in the text colour of the popup.
     */
    private static String getHtmlCss() {
        return "html, body { margin: 0; padding: 0; background-color: transparent; color: "
            + ColorValueUtil.toCssColor(ComponentColors.TEXT_FOREGROUND) + "; }";
    }
}
