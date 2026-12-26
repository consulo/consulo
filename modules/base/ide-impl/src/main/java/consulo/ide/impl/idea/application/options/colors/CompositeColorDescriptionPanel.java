/*
 * Copyright 2000-2017 JetBrains s.r.o.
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

import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.ui.ColorDescriptionPanel;
import consulo.colorScheme.ui.EditorSchemeAttributeDescriptor;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.WrappedLayout;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Shows the description panel which fits the selected option.
 */
public class CompositeColorDescriptionPanel implements ColorDescriptionPanel {
    protected final List<ColorDescriptionPanel> myDescriptionPanels = new ArrayList<>();
    protected final List<Predicate<? super EditorSchemeAttributeDescriptor>> myConditions = new ArrayList<>();

    private final List<Listener> myListeners = new ArrayList<>();
    private final WrappedLayout myLayout;

    private @Nullable ColorDescriptionPanel myActive;

    @RequiredUIAccess
    public CompositeColorDescriptionPanel() {
        myLayout = WrappedLayout.create();
    }

    public void addDescriptionPanel(ColorDescriptionPanel descriptionPanel, Predicate<? super EditorSchemeAttributeDescriptor> condition) {
        myDescriptionPanels.add(descriptionPanel);
        myConditions.add(condition);

        for (Listener listener : myListeners) {
            descriptionPanel.addListener(listener);
        }
    }

    @Override
    public Component getUIComponent() {
        return myLayout;
    }

    @Override
    @RequiredUIAccess
    public void resetDefault() {
        setActive(null);
    }

    @Override
    @RequiredUIAccess
    public void reset(EditorSchemeAttributeDescriptor descriptor) {
        ColorDescriptionPanel panel = getPanelForDescriptor(descriptor);
        setActive(panel);
        if (panel != null) {
            panel.reset(descriptor);
        }
    }

    @RequiredUIAccess
    private void setActive(@Nullable ColorDescriptionPanel panel) {
        if (myActive != panel) {
            myActive = panel;
            myLayout.set(panel == null ? null : panel.getUIComponent());
        }
    }

    private @Nullable ColorDescriptionPanel getPanelForDescriptor(EditorSchemeAttributeDescriptor descriptor) {
        for (int i = myConditions.size() - 1; i >= 0; i--) {
            if (myConditions.get(i).test(descriptor)) {
                return myDescriptionPanels.get(i);
            }
        }
        return null;
    }

    @Override
    public void apply(EditorSchemeAttributeDescriptor descriptor, EditorColorsScheme scheme) {
        if (myActive != null) {
            myActive.apply(descriptor, scheme);
        }
    }

    @Override
    public void addListener(Listener listener) {
        for (ColorDescriptionPanel panel : myDescriptionPanels) {
            panel.addListener(listener);
        }
        myListeners.add(listener);
    }
}
