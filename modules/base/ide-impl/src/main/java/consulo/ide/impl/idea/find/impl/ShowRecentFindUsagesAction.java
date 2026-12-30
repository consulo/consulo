/*
 * Copyright 2000-2014 JetBrains s.r.o.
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

package consulo.ide.impl.idea.find.impl;

import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionRef;
import consulo.find.FindManager;
import consulo.find.localize.FindLocalize;
import consulo.ide.impl.idea.find.findUsages.FindUsagesManager;
import consulo.ide.impl.idea.usages.impl.UsageViewImpl;
import consulo.navigation.ItemPresentation;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.action.LegacyAnAction;
import consulo.ui.ex.popup.BaseListPopupStep;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.PopupStep;
import consulo.ui.image.Image;
import consulo.usage.ConfigurableUsageTarget;
import consulo.usage.UsageView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @author cdr
 */
@ActionImpl(id = UsageViewImpl.SHOW_RECENT_FIND_USAGES_ACTION_ID, shortcutFrom = @ActionRef(id = IdeActions.ACTION_RECENT_FILES))
public class ShowRecentFindUsagesAction extends LegacyAnAction {
  public ShowRecentFindUsagesAction() {
    super(
      ActionLocalize.actionUsageviewShowrecentfindusagesText(),
      ActionLocalize.actionUsageviewShowrecentfindusagesDescription(),
      PlatformIconGroup.actionsBack()
    );
  }

  @Override
  public void update(AnActionEvent e) {
      e.getPresentation().setEnabled(e.hasData(UsageView.USAGE_VIEW_KEY) && e.hasData(Project.KEY));
  }

  @Override
  @RequiredUIAccess
  public void actionPerformed(AnActionEvent e) {
    Project project = e.getRequiredData(Project.KEY);
    final FindUsagesManager findUsagesManager = ((FindManagerImpl)FindManager.getInstance(project)).getFindUsagesManager();
    List<ConfigurableUsageTarget> history = new ArrayList<>(findUsagesManager.getHistory().getAll());

    if (!history.isEmpty()) {
      // skip most recent find usage, it's under your nose
      history.remove(history.size() - 1);
      Collections.reverse(history);
    }
    if (history.isEmpty()) {
      history.add(null); // to fill the popup
    }

    BaseListPopupStep<ConfigurableUsageTarget> step =
      new BaseListPopupStep<ConfigurableUsageTarget>(FindLocalize.recentFindUsagesActionTitle().get(), history) {
        @Override
        public Image getIconFor(ConfigurableUsageTarget data) {
          ItemPresentation presentation = data == null ? null : data.getPresentation();
          return presentation == null ? null : presentation.getIcon();
        }

        @Override
        
        public String getTextFor(ConfigurableUsageTarget data) {
          return data == null ? FindLocalize.recentFindUsagesActionNothing().get() : data.getLongDescriptiveName();
        }

        @Override
        public PopupStep onChosen(ConfigurableUsageTarget selectedValue, boolean finalChoice) {
          return doFinalStep(() -> {
            if (selectedValue != null) {
              findUsagesManager.rerunAndRecallFromHistory(selectedValue);
            }
          });
        }
      };
    JBPopupFactory.getInstance().createListPopup(step).showInBestPositionFor(e.getDataContext());
  }
}
