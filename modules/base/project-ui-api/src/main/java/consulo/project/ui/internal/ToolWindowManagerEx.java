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
package consulo.project.ui.internal;

import consulo.annotation.DeprecationInfo;
import consulo.dataContext.DataContext;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowFactory;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.project.ui.wm.ToolWindowManagerListener;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.ex.toolWindow.ToolWindowAnchor;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

public abstract class ToolWindowManagerEx extends ToolWindowManager {
    @RequiredUIAccess
    public abstract void initToolWindow(ToolWindowFactory toolWindowFactory);

    public static ToolWindowManagerEx getInstanceEx(Project project) {
        return (ToolWindowManagerEx) getInstance(project);
    }

    @Deprecated
    @DeprecationInfo("Use ToolWindowManagerListener#TOPIC")
    public abstract void addToolWindowManagerListener(ToolWindowManagerListener l);

    @Deprecated
    @DeprecationInfo("Use ToolWindowManagerListener#TOPIC")
    public abstract void addToolWindowManagerListener(ToolWindowManagerListener l, Disposable parentDisposable);

    @Deprecated
    @DeprecationInfo("Use ToolWindowManagerListener#TOPIC")
    public abstract void removeToolWindowManagerListener(ToolWindowManagerListener l);

    /**
     * @return <code>ID</code> of tool window that was activated last time.
     */
    @RequiredUIAccess
    public @Nullable String getLastActiveToolWindowId() {
        List<ToolWindow> toolWindows = getLastActiveToolWindows();
        return toolWindows.isEmpty() ? null : toolWindows.get(0).getId();
    }

    /**
     * @return the available tool windows which were activated, the one activated last coming first
     */
    @RequiredUIAccess
    public abstract List<ToolWindow> getLastActiveToolWindows();

    /**
     * @return layout of tool windows.
     */
    @RequiredUIAccess
    
    public abstract ToolWindowLayout getLayout();

    public abstract void setLayoutToRestoreLater(ToolWindowLayout layout);

    public abstract ToolWindowLayout getLayoutToRestoreLater();

    /**
     * Copied <code>layout</code> into internal layout and rearranges tool windows.
     */
    @RequiredUIAccess
    public abstract void setLayout(ToolWindowLayout layout);

    public abstract void clearSideStack();

    @RequiredUIAccess
    public abstract void hideToolWindow(String id, boolean hideSide);

    @RequiredUIAccess
    public void hideToolWindow(String id, boolean hideSide, boolean moveFocus) {
        hideToolWindow(id, hideSide);
    }

    public abstract List<String> getIdsOn(ToolWindowAnchor anchor);

    public abstract List<ToolWindow> getToolWindows();

    public abstract void doContentRename(DataContext dataContext,
                                         ToolWindow toolWindow,
                                         @Nullable Content content,
                                         LocalizeValue labelText,
                                         BiConsumer<Content, String>consumer);

    // TODO [VISTALL] AWT & Swing dependency
    // region AWT & Swing dependency

    /**
     * @return <code>ID</code> of tool window which was last activated among tool windows satisfying the current condition
     */
    @RequiredUIAccess
    @Deprecated
    @DeprecationInfo("Use #getLastActiveToolWindows()")
    public @Nullable String getLastActiveToolWindowId(@Nullable Predicate<JComponent> condition) {
        for (ToolWindow toolWindow : getLastActiveToolWindows()) {
            JComponent component = toolWindow.getComponent();
            if (condition == null || component != null && condition.test(component)) {
                return toolWindow.getId();
            }
        }
        return null;
    }
    // endregion
}
