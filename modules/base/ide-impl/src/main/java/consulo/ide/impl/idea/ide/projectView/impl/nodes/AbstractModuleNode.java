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
package consulo.ide.impl.idea.ide.projectView.impl.nodes;

import consulo.navigation.NavigateOptions;
import consulo.navigation.Navigatable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.localize.LocalizeValue;
import consulo.module.Module;
import consulo.module.content.ModuleRootManager;
import consulo.navigation.NavigatableWithText;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.view.internal.ProjectSettingsService;
import consulo.project.ui.view.localize.ProjectUIViewLocalize;
import consulo.project.ui.view.tree.ProjectViewNode;
import consulo.project.ui.view.tree.ViewSettings;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.ex.tree.PresentationData;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.archive.ArchiveFileSystem;
import consulo.virtualFileSystem.util.VirtualFileUtil;

import java.util.Arrays;
import java.util.Collection;

public abstract class AbstractModuleNode extends ProjectViewNode<Module> implements NavigatableWithText {
    protected AbstractModuleNode(Project project, Module module, ViewSettings viewSettings) {
        super(project, module, viewSettings);
    }

    @Override
    public void update(PresentationData presentation) {
        if (getValue().isDisposed()) {
            setValue(null);
            return;
        }
        presentation.setPresentableText(getValue().getName());
        if (showModuleNameInBold()) {
            presentation.addText(getValue().getName(), SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES);
        }

        presentation.setIcon(PlatformIconGroup.nodesModule());
    }

    protected boolean showModuleNameInBold() {
        return true;
    }

    @Override
    public String getTestPresentation() {
        return "Module";
    }

    @Override
    public Collection<VirtualFile> getRoots() {
        return Arrays.asList(ModuleRootManager.getInstance(getValue()).getContentRoots());
    }

    @Override
    public boolean contains(VirtualFile file) {
        Module module = getValue();
        if (module == null || module.isDisposed()) {
            return false;
        }

        VirtualFile testee;
        if (file.getFileSystem() instanceof ArchiveFileSystem archiveFileSystem) {
            testee = archiveFileSystem.getLocalVirtualFileFor(file);
            if (testee == null) {
                return false;
            }
        }
        else {
            testee = file;
        }
        for (VirtualFile root : ModuleRootManager.getInstance(module).getContentRoots()) {
            if (VirtualFileUtil.isAncestor(root, testee, false)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String getToolTip() {
        return "tooltip";
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.uiNavigation(request -> {
            Module module = getValue();
            if (module != null) {
                ProjectSettingsService.getInstance(myProject).openModuleSettings(module);
            }
        });
    }

    
    @Override
    public LocalizeValue getNavigateActionText(boolean focusEditor) {
        return ProjectUIViewLocalize.actionOpenModuleSettingsText();
    }

    @Override
    public NavigateOptions calcNavigateOptions() {
        return NavigateOptions.of(ProjectSettingsService.getInstance(myProject).canOpenModuleSettings() && getValue() != null, false);
    }
}
