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
package consulo.ide.impl.idea.codeInspection.ex;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.util.NotNullLazyValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowId;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.content.ContentManager;
import consulo.ui.ex.localize.UILocalize;
import consulo.ui.ex.toolWindow.ContentManagerWatcher;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.ex.toolWindow.ToolWindowAnchor;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The tool window with the results of inspections and the contexts whose results are open there.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
public class InspectionContextManager {
    private final Project myProject;
    private final NotNullLazyValue<ContentManager> myContentManager;
    private final Set<GlobalInspectionContextImpl> myShownContexts = new HashSet<>();

    @Inject
    public InspectionContextManager(Project project) {
        myProject = project;
        myContentManager = new NotNullLazyValue<>() {
            @Override
            @RequiredUIAccess
            protected ContentManager compute() {
                return createToolWindow();
            }
        };
    }

    public static InspectionContextManager getInstance(Project project) {
        return project.getInstance(InspectionContextManager.class);
    }

    @RequiredUIAccess
    private ContentManager createToolWindow() {
        ToolWindow toolWindow = ToolWindowManager.getInstance(myProject)
            .registerToolWindow(ToolWindowId.INSPECTION, true, ToolWindowAnchor.BOTTOM, myProject, true);
        ContentManager contentManager = toolWindow.getContentManager();
        toolWindow.setDisplayName(UILocalize.toolWindowNameInspection());
        toolWindow.setIcon(PlatformIconGroup.toolwindowsProblems());
        ContentManagerWatcher.watchContentManager(toolWindow, contentManager);
        return contentManager;
    }

    public GlobalInspectionContextImpl createContext() {
        return new GlobalInspectionContextImpl(myProject, myContentManager);
    }

    void resultsShown(GlobalInspectionContextImpl context) {
        myShownContexts.add(context);
    }

    void resultsClosed(GlobalInspectionContextImpl context) {
        myShownContexts.remove(context);
    }

    /**
     * @return the contexts whose results are open in the tool window
     */
    public Collection<GlobalInspectionContextImpl> getShownContexts() {
        return List.copyOf(myShownContexts);
    }
}
