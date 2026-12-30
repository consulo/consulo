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
package consulo.ide.impl.idea.usages.impl;

import consulo.application.dumb.IndexNotReadyException;
import consulo.codeEditor.Editor;
import consulo.find.FindManager;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.CustomShortcutSet;
import consulo.ui.ex.action.KeyboardShortcut;
import consulo.ui.ex.action.LegacyAnAction;
import consulo.usage.ConfigurableUsageTarget;
import consulo.usage.UsageTarget;
import consulo.usage.UsageViewUtil;
import consulo.usage.localize.UsageLocalize;

/**
 * Asks for the settings of the search for the targets of the view, and searches again.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
class ShowUsageViewSettingsAction extends LegacyAnAction {
    private final Project myProject;
    private final UsageTarget[] myTargets;

    ShowUsageViewSettingsAction(Project project, UsageTarget[] targets) {
        super(UsageLocalize.actionTextUsageViewSettings(), LocalizeValue.empty(), PlatformIconGroup.generalGearplain());
        myProject = project;
        myTargets = targets;

        ConfigurableUsageTarget configurableTarget = UsageViewUtil.getConfigurableTarget(targets);
        getTemplatePresentation().setDescription(getDescription(configurableTarget));

        KeyboardShortcut shortcut = configurableTarget == null
            ? UsageViewUtil.getShowUsagesWithSettingsShortcut()
            : configurableTarget.getShortcut();
        if (shortcut != null) {
            setShortcutSet(new CustomShortcutSet(shortcut));
        }
    }

    static boolean isAvailable(UsageTarget[] targets) {
        return UsageViewUtil.getConfigurableTarget(targets) != null;
    }

    private static LocalizeValue getDescription(ConfigurableUsageTarget configurableTarget) {
        if (configurableTarget == null) {
            return LocalizeValue.empty();
        }
        try {
            return UsageLocalize.actionShowsettingsShowSettingsForDescription(configurableTarget.getLongDescriptiveName());
        }
        catch (IndexNotReadyException ignored) {
            return UsageLocalize.actionShowsettingsShowFindUsagesSettingsDialogDescription();
        }
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabled(!e.hasData(Editor.KEY));
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        FindManager.getInstance(myProject).showSettingsAndFindUsages(myTargets);
    }
}
