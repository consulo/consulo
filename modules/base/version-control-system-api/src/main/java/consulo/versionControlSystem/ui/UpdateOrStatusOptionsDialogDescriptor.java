/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package consulo.versionControlSystem.ui;

import consulo.configurable.ConfigurationException;
import consulo.configurable.UnnamedConfigurable;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.CommonLocalize;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.Tab;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.TabbedLayout;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.VcsShowSettingOption;
import consulo.versionControlSystem.localize.VcsLocalize;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The options an update, a status check or an integration is run with, a tab for each version control system when
 * there are several of them.
 */
public final class UpdateOrStatusOptionsDialogDescriptor extends DialogDescriptor {
    private final String myActionId;
    private final List<Map.Entry<UnnamedConfigurable, AbstractVcs>> myConfigurables;
    private final @Nullable VcsShowSettingOption myShowOption;

    private final Map<Tab, UnnamedConfigurable> myTabs = new HashMap<>();
    private @Nullable TabbedLayout myTabbedLayout;
    private @Nullable CheckBox myDoNotShowBox;

    /**
     * @param actionId   what the size of the dialog is remembered under
     * @param showOption whether the dialog is shown, null when the user cannot turn it off
     */
    public UpdateOrStatusOptionsDialogDescriptor(
        LocalizeValue title,
        String actionId,
        Map<UnnamedConfigurable, AbstractVcs> configurables,
        @Nullable VcsShowSettingOption showOption
    ) {
        super(title);
        myActionId = actionId;
        myShowOption = showOption;
        myConfigurables = new ArrayList<>(configurables.entrySet());
        myConfigurables.sort(Map.Entry.comparingByValue(AbstractVcs.DISPLAY_NAME_COMPARATOR));
    }

    @Override
    public String getDimensionServiceKey() {
        return "consulo.versionControlSystem.ui.UpdateOrStatusOptionsDialog" + myActionId;
    }

    @Override
    public boolean hasHelp() {
        return myConfigurables.stream().anyMatch(entry -> entry.getKey().getHelpTopic() != null);
    }

    /**
     * The help of the tab which is shown, or of the first system which has some.
     */
    @Override
    public @Nullable String getHelpId() {
        Tab tab = myTabbedLayout == null ? null : myTabbedLayout.getSelectedTab();
        UnnamedConfigurable selected = tab == null ? null : myTabs.get(tab);
        String helpTopic = selected == null ? null : selected.getHelpTopic();
        if (helpTopic != null) {
            return helpTopic;
        }

        for (Map.Entry<UnnamedConfigurable, AbstractVcs> entry : myConfigurables) {
            helpTopic = entry.getKey().getHelpTopic();
            if (helpTopic != null) {
                return helpTopic;
            }
        }
        return null;
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        DockLayout layout = DockLayout.create(Space.LARGE);

        if (myConfigurables.size() == 1) {
            Component component = createComponent(myConfigurables.getFirst().getKey(), uiDisposable);
            if (component != null) {
                layout.center(component);
            }
        }
        else {
            TabbedLayout tabbedLayout = TabbedLayout.create();
            for (Map.Entry<UnnamedConfigurable, AbstractVcs> entry : myConfigurables) {
                Component component = createComponent(entry.getKey(), uiDisposable);
                if (component != null) {
                    myTabs.put(tabbedLayout.addTab(entry.getValue().getDisplayName(), component), entry.getKey());
                }
            }
            myTabbedLayout = tabbedLayout;
            layout.center(tabbedLayout);
        }

        if (myShowOption != null) {
            CheckBox doNotShowBox = CheckBox.create(CommonLocalize.dialogOptionsDoNotShowShort(), !myShowOption.getValue());
            myDoNotShowBox = doNotShowBox;
            layout.bottom(doNotShowBox);
        }
        return layout;
    }

    @RequiredUIAccess
    private static @Nullable Component createComponent(UnnamedConfigurable configurable, Disposable uiDisposable) {
        Component component = configurable.createUIComponent(uiDisposable);
        configurable.reset();
        Disposer.register(uiDisposable, configurable::disposeUIResources);
        return component;
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        if (value != getOkValue()) {
            return true;
        }

        for (Map.Entry<UnnamedConfigurable, AbstractVcs> entry : myConfigurables) {
            try {
                entry.getKey().apply();
            }
            catch (ConfigurationException e) {
                MessageBoxes.okError(VcsLocalize.messgeTextCannotSaveSettings(e.getLocalizedMessage()))
                    .title(getTitle())
                    .showAsync(window);
                return false;
            }
        }

        if (myShowOption != null && myDoNotShowBox != null) {
            myShowOption.setValue(!myDoNotShowBox.getValueOrError());
        }
        return true;
    }
}
