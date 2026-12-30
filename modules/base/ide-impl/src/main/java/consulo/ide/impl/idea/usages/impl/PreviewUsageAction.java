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
package consulo.ide.impl.idea.usages.impl;

import consulo.application.dumb.DumbAware;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.ToggleAction;
import consulo.usage.UsageViewPresentation;
import consulo.usage.UsageViewSettings;
import consulo.usage.localize.UsageLocalize;

/**
 * Shows and hides the preview of the selected usage. It is remembered apart for the views of a replace.
 *
 * @author cdr
 */
class PreviewUsageAction extends ToggleAction implements DumbAware {
    private final UsageViewPresentation myPresentation;
    @RequiredUIAccess
    private final Runnable myPreviewUpdater;

    PreviewUsageAction(UsageViewPresentation presentation, @RequiredUIAccess Runnable previewUpdater) {
        super(UsageLocalize.previewUsagesActionText(), LocalizeValue.empty(), PlatformIconGroup.actionsPreviewdetails());
        myPresentation = presentation;
        myPreviewUpdater = previewUpdater;
    }

    static boolean isPreviewUsages(UsageViewPresentation presentation) {
        UsageViewSettings settings = UsageViewSettings.getInstance();
        return presentation.isReplaceMode() ? settings.isReplacePreviewUsages() : settings.isPreviewUsages();
    }

    @Override
    public boolean isSelected(AnActionEvent e) {
        return isPreviewUsages(myPresentation);
    }

    @Override
    @RequiredUIAccess
    public void setSelected(AnActionEvent e, boolean state) {
        if (myPresentation.isReplaceMode()) {
            UsageViewSettings.getInstance().setReplacePreviewUsages(state);
        }
        else {
            UsageViewSettings.getInstance().setPreviewUsages(state);
        }
        myPreviewUpdater.run();
    }
}
