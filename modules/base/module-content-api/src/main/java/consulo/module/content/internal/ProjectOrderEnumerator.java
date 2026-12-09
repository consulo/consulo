/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.module.content.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.module.content.layer.ModuleRootModel;
import consulo.module.content.layer.orderEntry.OrderEntry;
import consulo.project.Project;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * @author nik
 */
public class ProjectOrderEnumerator extends OrderEnumeratorBase {
    private final Project myProject;

    public ProjectOrderEnumerator(Project project, OrderRootsCache rootsCache) {
        super(null, project, rootsCache);
        myProject = project;
    }

    @Override
    @RequiredReadAction
    public void processRootModules(Predicate<Module> processor) {
        Module[] modules = myModulesProvider != null
            ? myModulesProvider.getModules()
            : ModuleManager.getInstance(myProject).getSortedModules();
        for (Module each : modules) {
            processor.test(each);
        }
    }

    @Override
    @RequiredReadAction
    public void forEach(Predicate<OrderEntry> processor) {
        myRecursively = false;
        myWithoutDepModules = true;
        Set<Module> processed = new HashSet<>();
        processRootModules(module -> {
            processEntries(getRootModel(module), processor, processed, true);
            return true;
        });
    }

    @Override
    public boolean isRootModuleModel(ModuleRootModel rootModel) {
        return true;
    }
}
