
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
package consulo.project.ui.action;

import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.dumb.DumbAware;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.localize.LocalizeValue;
import consulo.navigation.Navigatable;
import consulo.project.Project;
import consulo.project.ui.internal.ToolWindowManagerEx;
import consulo.project.ui.internal.WindowManagerEx;
import consulo.project.ui.wm.ContentManagerUtil;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.OccurenceNavigator;
import consulo.ui.ex.action.*;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.content.ContentManager;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.UIAction;
import consulo.ui.image.Image;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.util.LinkedList;

abstract class OccurenceNavigatorActionBase extends AnAction implements DumbAware, AnActionWithAsyncUpdate {
    protected OccurenceNavigatorActionBase(
        LocalizeValue text,
        LocalizeValue description,
        @Nullable Image icon
    ) {
        super(text, description, icon);
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        OccurenceNavigator navigator = getNavigator(e.getDataContext());
        if (navigator == null) {
            return;
        }
        if (!hasOccurenceToGo(navigator)) {
            return;
        }
        OccurenceNavigator.OccurenceInfo occurenceInfo = go(navigator);
        if (occurenceInfo == null) {
            return;
        }

        Navigatable descriptor = occurenceInfo.getNavigateable();
        if (descriptor != null && descriptor.calcNavigateOptions().canNavigate()) {
            NavigationRunner.navigate(e.getData(Project.KEY), descriptor, false);
        }
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent event) {
        return Coroutine.first(UIAction.apply(o -> {
            Presentation presentation = event.getPresentation();
            Project project = event.getData(Project.KEY);
            if (project == null) {
                presentation.setEnabled(false);
                // make it invisible only in main menu to avoid initial invisibility in toolbars
                presentation.setVisible(!ActionPlaces.MAIN_MENU.equals(event.getPlace()));
                return null;
            }

            OccurenceNavigator navigator = getNavigator(event.getDataContext());
            if (navigator == null) {
                presentation.setEnabled(false);
                // make it invisible only in main menu to avoid initial invisibility in toolbars
                presentation.setVisible(!ActionPlaces.MAIN_MENU.equals(event.getPlace()));
                return null;
            }

            presentation.setVisible(true);
            presentation.setEnabled(hasOccurenceToGo(navigator));
            presentation.setText(getDescription(navigator));
            return null;
        }));
    }

    protected abstract OccurenceNavigator.OccurenceInfo go(OccurenceNavigator navigator);

    @RequiredReadAction
    protected abstract boolean hasOccurenceToGo(OccurenceNavigator navigator);

    protected abstract String getDescription(OccurenceNavigator navigator);

    @RequiredUIAccess
    protected @Nullable OccurenceNavigator getNavigator(DataContext dataContext) {
        OccurenceNavigator published = dataContext.getData(OccurenceNavigator.KEY);
        if (published != null) {
            return published;
        }

        ContentManager contentManager = ContentManagerUtil.getContentManagerFromContext(dataContext, false);
        if (contentManager != null) {
            OccurenceNavigator navigator = findNavigator(contentManager);
            if (navigator != null) {
                return navigator;
            }
        }

        return getOccurenceNavigatorFromContext(dataContext);
    }

    /**
     * The navigator of the content shown: one a view publishes in the data of its content - which every frontend
     * answers for - or a swing component inside the content which is one.
     */
    @RequiredUIAccess
    private static @Nullable OccurenceNavigator findNavigator(ContentManager contentManager) {
        Content content = contentManager.getSelectedContent();
        if (content == null) {
            return null;
        }

        JComponent component = content.getComponent();
        OccurenceNavigator published = DataManager.getInstance().getDataContext(component).getData(OccurenceNavigator.KEY);
        return published != null ? published : findNavigator(component);
    }

    private static @Nullable OccurenceNavigator findNavigator(JComponent parent) {
        LinkedList<JComponent> queue = new LinkedList<>();
        queue.addLast(parent);
        while (!queue.isEmpty()) {
            JComponent component = queue.removeFirst();
            if (component instanceof OccurenceNavigator occurenceNavigator) {
                return occurenceNavigator;
            }
            if (component instanceof JTabbedPane tabbedPane) {
                JComponent selectedComponent = (JComponent) tabbedPane.getSelectedComponent();
                if (selectedComponent != null) {
                    queue.addLast(selectedComponent);
                }
            }
            else if (component != null) {
                for (int i = 0; i < component.getComponentCount(); i++) {
                    Component child = component.getComponent(i);
                    if (child instanceof JComponent jComponent) {
                        queue.addLast(jComponent);
                    }
                }
            }
        }
        return null;
    }

    @RequiredUIAccess
    private static @Nullable OccurenceNavigator getOccurenceNavigatorFromContext(DataContext dataContext) {
        // a frontend without an awt hierarchy has no window here
        Window window = TargetAWT.to(WindowManagerEx.getInstanceEx().getMostRecentFocusedWindow());
        if (window != null) {
            for (Component c = window.getFocusOwner(); c != null; c = c.getParent()) {
                if (c instanceof OccurenceNavigator occurenceNavigator) {
                    return occurenceNavigator;
                }
            }
        }

        Project project = dataContext.getData(Project.KEY);
        if (project == null) {
            return null;
        }

        // from the editor, the tool window used last which has occurrences is gone through - the problems of a failed build
        for (ToolWindow toolWindow : ToolWindowManagerEx.getInstanceEx(project).getLastActiveToolWindows()) {
            OccurenceNavigator navigator = findNavigator(toolWindow.getContentManager());
            if (navigator != null) {
                return navigator;
            }
        }
        return null;
    }
}
