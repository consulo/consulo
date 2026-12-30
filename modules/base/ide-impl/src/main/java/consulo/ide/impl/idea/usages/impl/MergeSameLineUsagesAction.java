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

import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.event.details.KeyCode;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.event.details.ModifiedInputDetails.Modifier;
import consulo.ui.ex.action.CustomShortcutSet;
import consulo.usage.RuleAction;
import consulo.usage.UsageViewSettings;
import consulo.usage.localize.UsageLocalize;

/**
 * Shows the usages of one line as one.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
class MergeSameLineUsagesAction extends RuleAction {
    MergeSameLineUsagesAction() {
        super(UsageLocalize.actionMergeSameLine(), PlatformIconGroup.toolbarFilterdups());
        setShortcutSet(new CustomShortcutSet(KeyStroke.pressed(KeyCode.F, Modifier.CTRL)));
    }

    @Override
    protected boolean getOptionValue() {
        return UsageViewSettings.getInstance().isFilterDuplicatedLine();
    }

    @Override
    protected void setOptionValue(boolean value) {
        UsageViewSettings.getInstance().setFilterDuplicatedLine(value);
    }
}
