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
package consulo.fileEditor.impl.internal.largeFileEditor.search.action;

import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.ui.Component;
import consulo.ui.HtmlView;
import consulo.ui.Hyperlink;
import consulo.ui.LightPopup;
import consulo.ui.PopupOptions;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.CustomUIComponentAction;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.Presentation;
import consulo.ui.layout.ScrollableLayout;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

/**
 * The link next to the regex option, which shows the syntax of the regular expressions.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
public final class RegexHelpAction extends DumbAwareAction implements CustomUIComponentAction {
    private static final Logger LOG = Logger.getInstance(RegexHelpAction.class);

    private static final String HELP = "/consulo/fileEditor/impl/internal/largeFileEditor/search/regexHelp.html";

    private static final int WIDTH = 600;
    private static final int HEIGHT = 300;

    @Override
    @RequiredUIAccess
    public Component createCustomComponent(Presentation presentation, String place) {
        return Hyperlink.create(LocalizeValue.of("?"), event -> showHelp(event.getComponent()));
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
    }

    @RequiredUIAccess
    private static void showHelp(Component target) {
        String html;
        try (InputStream stream = Objects.requireNonNull(RegexHelpAction.class.getResourceAsStream(HELP), HELP)) {
            html = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        catch (IOException e) {
            LOG.error(e);
            return;
        }

        HtmlView view = HtmlView.create();
        view.render(new HtmlView.RenderData(html, "", new URL[0], Map.of()));

        ScrollableLayout content = ScrollableLayout.create(view);
        content.setWidth(WIDTH);
        content.setHeight(HEIGHT);

        LightPopup popup = LightPopup.create(PopupOptions.builder().resizable().movable().closeButton().disableCancelOnClickOutside().build());
        popup.setContent(content);
        popup.showBy(target);
    }
}
