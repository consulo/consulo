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

import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.util.ActionUtil;
import consulo.usage.UsageView;
import consulo.usage.UsageViewSettings;
import consulo.usage.rule.UsageFilteringRule;
import consulo.usage.rule.UsageFilteringRuleProvider;
import consulo.usage.rule.UsageGroupingRule;
import consulo.usage.rule.UsageGroupingRuleProvider;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * The rules a usage view groups and filters by, and the actions which turn them on and off.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
final class UsageViewRules {
    private UsageViewRules() {
    }

    static UsageFilteringRule[] getActiveFilteringRules(Project project) {
        List<UsageFilteringRule> list = new ArrayList<>();
        project.getApplication().getExtensionPoint(UsageFilteringRuleProvider.class)
            .forEach(provider -> Collections.addAll(list, provider.getActiveRules(project)));
        return list.toArray(UsageFilteringRule.EMPTY_ARRAY);
    }

    static UsageGroupingRule[] getActiveGroupingRules(Project project, UsageViewSettings usageViewSettings) {
        List<UsageGroupingRule> list = new ArrayList<>();
        project.getApplication().getExtensionPoint(UsageGroupingRuleProvider.class)
            .forEach(provider -> Collections.addAll(list, provider.getActiveRules(project, usageViewSettings)));
        list.sort(Comparator.comparingInt(UsageGroupingRule::getRank));
        return list.toArray(UsageGroupingRule.EMPTY_ARRAY);
    }

    /**
     * An action which has a shortcut is to be registered on the component of the view.
     */
    @RequiredUIAccess
    static List<AnAction> createGroupingActions(Project project, UsageView view) {
        List<AnAction> list = new ArrayList<>();
        project.getApplication().getExtensionPoint(UsageGroupingRuleProvider.class)
            .forEach(provider -> Collections.addAll(list, provider.createGroupingActions(view)));
        ActionUtil.sortAlphabetically(list);
        ActionUtil.moveActionTo(list, "Module", "Flatten Modules", true);
        return list;
    }

    /**
     * An action which has a shortcut is to be registered on the component of the view.
     */
    @RequiredUIAccess
    static List<AnAction> createFilteringActions(Project project, UsageView view) {
        List<AnAction> list = new ArrayList<>();
        project.getApplication().getExtensionPoint(UsageFilteringRuleProvider.class)
            .forEach(provider -> Collections.addAll(list, provider.createFilteringActions(view)));
        return list;
    }
}
