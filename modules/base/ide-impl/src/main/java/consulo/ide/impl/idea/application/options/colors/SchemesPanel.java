/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

import consulo.application.localize.ApplicationLocalize;
import consulo.configurable.internal.ConfigurableSearchWalker;
import consulo.localize.LocalizeValue;
import consulo.proxy.EventDispatcher;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.impl.internal.scheme.SchemeBar;
import consulo.ui.layout.DockLayout;

import java.util.List;

public class SchemesPanel {
    private final ColorAndFontOptions myOptions;

    private final EventDispatcher<ColorAndFontSettingsListener> myDispatcher = EventDispatcher.create(ColorAndFontSettingsListener.class);

    private final DockLayout myLayout;
    private final SchemeBar<String> myBar;

    @RequiredUIAccess
    public SchemesPanel(ColorAndFontOptions options) {
        myOptions = options;

        myBar = SchemeBar.<String>builder(
                () -> List.of(options.getSchemeNames()),
                () -> options.getSelectedScheme().getName(),
                LocalizeValue::of,
                this::select
            )
            .label(ApplicationLocalize.comboboxSchemeName())
            .builtIn(options::isBundled)
            .duplicate(name -> true, (name, newName) -> options.saveSchemeAs(newName))
            .rename(name -> !options.isBundled(name), options::renameScheme)
            .reset(options::isBundled, options::differsFromBundled, options::restoreBundled)
            .delete(name -> !options.isBundled(name), options::removeScheme)
            .build();

        myLayout = DockLayout.create();
        myLayout.paddingBuilder().horizontalSet(Space.MEDIUM).bottomSet(Space.MEDIUM).apply();
        myLayout.top(myBar.getComponent());
        // the same bar is on every page, a search for its texts would find all of them
        myLayout.putUserData(ConfigurableSearchWalker.SKIP_SEARCH, Boolean.TRUE);
    }

    @RequiredUIAccess
    private void select(String name) {
        myOptions.selectScheme(name);
        myDispatcher.getMulticaster().schemeChanged(this);
    }

    public Component getComponent() {
        return myLayout;
    }

    @RequiredUIAccess
    public void resetSchemesCombo(Object source) {
        if (this == source) {
            return;
        }

        myBar.update();
        myDispatcher.getMulticaster().schemeChanged(this);
    }

    public void addListener(ColorAndFontSettingsListener listener) {
        myDispatcher.addListener(listener);
    }
}
