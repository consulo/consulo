/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.project.ui.wm;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.application.dumb.DumbAware;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.ex.toolWindow.ToolWindowAnchor;
import consulo.ui.image.Image;

/**
 * Performs lazy initialization of a toolwindow.
 * Please implement {@link DumbAware} marker interface to indicate that the toolwindow content should be
 * available during indexing process.
 *
 * @author yole
 * @author Konstantin Bulenkov
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface ToolWindowFactory {
    
    String getId();

    @RequiredUIAccess
    void createToolWindowContent(Project project, ToolWindow toolWindow);

    ToolWindowAnchor getAnchor();

    Image getIcon();

    LocalizeValue getDisplayName();

    default boolean activateOnProjectOpening() {
        return false;
    }

    default boolean isSecondary() {
        return false;
    }

    default boolean canCloseContents() {
        return false;
    }

    /**
     * Perform additional initialisation routine here
     *
     * @param toolWindow Tool Window
     */
    @RequiredUIAccess
    default void init(Project project, ToolWindow toolWindow) {
        init(toolWindow);
    }

    @Deprecated
    default void init(ToolWindow window) {
    }

    /**
     * Tool Window saves its state on project close and restore on when project opens
     * In some cases, it is useful to postpone Tool Window activation until user explicitly activates it.
     * Example: Tool Window initialisation takes huge amount of time and makes project loading slower.
     *
     * @return {@code true} if Tool Window should not be activated on start even if was opened previously.
     * {@code false} otherwise.
     */
    default boolean isDoNotActivateOnStart() {
        return false;
    }

    /**
     * Check if toolwindow (and its stripe button) should be visible after startup.
     *
     * @see ToolWindow#isAvailable()
     */
    default boolean shouldBeAvailable(Project project) {
        return true;
    }

    /**
     * If return false - toolwindow will be unregistered
     * <p>
     * Called in a background thread under a read action, which is restarted when a write action interrupts it.
     */
    @RequiredReadAction
    default boolean validate(Project project) {
        return true;
    }
}
