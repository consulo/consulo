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
package consulo.lsp.ui.impl.internal;

import consulo.headless.ui.impl.HeadlessLayoutBase;
import consulo.headless.ui.impl.HeadlessPopupBase;
import consulo.headless.ui.impl.HeadlessPopupListBox;
import consulo.headless.ui.impl.HeadlessTextItemPresentation;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.ui.Component;
import consulo.ui.TextAttribute;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.model.FlatDataModel;
import consulo.ui.style.ComponentColors;
import consulo.ui.style.StandardColors;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A popup which offers a list - a chooser, a menu of steps - is asked through the client as a choice among its rows:
 * the row chosen there is the one clicked here, the choice dismissed closes the popup. What else a popup holds the
 * client cannot show.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
final class LspPopupChooser {
    private static final Logger LOG = Logger.getInstance(LspPopupChooser.class);

    private LspPopupChooser() {
    }

    @RequiredUIAccess
    static void offer(HeadlessPopupBase popup) {
        LspClientPrompter prompter = LspUIAccess.INSTANCE.getPrompter();
        HeadlessPopupListBox<?> list = findList(popup.getContent());
        if (prompter == null || list == null) {
            return;
        }
        offer(prompter, popup, list);
    }

    /**
     * A title as the client shows it, in plain text: choosers of the platform often title themselves in HTML.
     */
    private static @Nullable String plainTitle(@Nullable String title) {
        return title == null ? null : StringUtil.stripHtml(title, false).trim();
    }

    @RequiredUIAccess
    private static <E> void offer(LspClientPrompter prompter, HeadlessPopupBase popup, HeadlessPopupListBox<E> list) {
        FlatDataModel<E> model = list.getDataModel();
        E selected = list.getValue();

        List<E> values = new ArrayList<>(model.getSize());
        List<LspClientPrompter.QuickPickItem> items = new ArrayList<>(model.getSize());
        int activeIndex = -1;
        for (int i = 0; i < model.getSize(); i++) {
            E value = model.get(i);
            boolean separator = list.isSeparatorItem(value);
            HeadlessTextItemPresentation presentation = list.render(value, i, value == selected);
            if (!separator && value == selected) {
                activeIndex = items.size();
            }
            values.add(value);
            items.add(toItem(presentation, separator));
        }

        prompter.showQuickPick(plainTitle(popup.getTitle()), items, activeIndex).whenComplete((index, throwable) -> LspUIAccess.INSTANCE.give(() -> {
            if (popup.isDisposed()) {
                return;
            }
            if (throwable != null) {
                LOG.warn("The client failed to choose from the popup", throwable);
            }
            if (throwable != null || index == null || index < 0 || index >= values.size()) {
                popup.close();
                return;
            }
            list.setValue(values.get(index));
            list.click();
        }));
    }

    /**
     * The plain text of the row is its label, the grayed one - a shortcut, a location - its description.
     */
    private static LspClientPrompter.QuickPickItem toItem(HeadlessTextItemPresentation presentation, boolean separator) {
        StringBuilder label = new StringBuilder();
        StringBuilder description = new StringBuilder();
        List<LocalizeValue> texts = presentation.getTexts();
        List<TextAttribute> attributes = presentation.getAttributes();
        for (int i = 0; i < texts.size(); i++) {
            String text = texts.get(i).get();
            if (isGrayed(attributes.get(i))) {
                description.append(text);
            }
            else {
                label.append(text);
            }
        }
        String suffix = presentation.getSuffix().get();
        if (!suffix.isEmpty()) {
            description.append(' ').append(suffix);
        }

        String descriptionText = description.toString().trim();
        return new LspClientPrompter.QuickPickItem(
            label.toString().trim(),
            descriptionText.isEmpty() ? null : descriptionText,
            presentation.getIcon(),
            separator
        );
    }

    private static boolean isGrayed(TextAttribute attribute) {
        ColorValue color = attribute.getForegroundColor();
        return color == ComponentColors.DISABLED_TEXT || color == StandardColors.GRAY;
    }

    private static @Nullable HeadlessPopupListBox<?> findList(@Nullable Component component) {
        if (component instanceof HeadlessPopupListBox<?> list) {
            return list;
        }
        if (component instanceof HeadlessLayoutBase<?> layout) {
            AtomicReference<@Nullable HeadlessPopupListBox<?>> found = new AtomicReference<>();
            layout.forEachChild(child -> {
                if (found.get() == null) {
                    found.set(findList(child));
                }
            });
            return found.get();
        }
        return null;
    }
}
