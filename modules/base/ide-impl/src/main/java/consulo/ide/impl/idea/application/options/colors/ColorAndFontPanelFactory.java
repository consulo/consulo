/*
 * Copyright 2000-2012 JetBrains s.r.o.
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

package consulo.ide.impl.idea.application.options.colors;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.language.editor.colorScheme.setting.ColorSettingsPage;
import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

/**
 * Generalises {@link ColorSettingsPage} in a way that allows to provide custom {@link PreviewPanel preview panel}.
 *
 * @author yole
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface ColorAndFontPanelFactory {
    @RequiredUIAccess
    NewColorAndFontPanel createPanel(ColorAndFontOptions options);

    LocalizeValue getPanelDisplayName();

    /**
     * Last part of the id of the page. Must not depend on the language of the user.
     */
    default String getPanelId() {
        ColorSettingsPage page = getSettingsPage();
        return page != null ? page.getClass().getName() : getClass().getName();
    }

    default @Nullable ColorSettingsPage getSettingsPage() {
        return null;
    }
}
