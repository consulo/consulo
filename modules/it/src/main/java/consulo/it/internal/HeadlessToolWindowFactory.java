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
package consulo.it.internal;

import consulo.annotation.component.ExtensionImpl;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowFactory;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.ex.toolWindow.ToolWindowAnchor;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Tool window used by the tool window integration tests: not registered unless a test sets the validator which allows it.
 *
 * @author VISTALL
 */
@ExtensionImpl
public class HeadlessToolWindowFactory implements ToolWindowFactory {
    public static final String ID = "HeadlessToolWindow";

    private static volatile @Nullable Predicate<Project> ourValidator;

    public static void setValidator(@Nullable Predicate<Project> validator) {
        ourValidator = validator;
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public boolean validate(Project project) {
        Predicate<Project> validator = ourValidator;
        return validator != null && validator.test(project);
    }

    @Override
    @RequiredUIAccess
    public void createToolWindowContent(Project project, ToolWindow toolWindow) {
    }

    @Override
    public ToolWindowAnchor getAnchor() {
        return ToolWindowAnchor.BOTTOM;
    }

    @Override
    public Image getIcon() {
        return PlatformIconGroup.nodesFolder();
    }

    @Override
    public LocalizeValue getDisplayName() {
        return LocalizeValue.of(ID);
    }
}
