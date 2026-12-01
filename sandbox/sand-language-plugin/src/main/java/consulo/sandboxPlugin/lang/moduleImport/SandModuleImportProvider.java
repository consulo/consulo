/*
 * Copyright 2013-2019 consulo.io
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
package consulo.sandboxPlugin.lang.moduleImport;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.AllIcons;
import consulo.application.WriteAction;
import consulo.localize.LocalizeValue;
import consulo.module.ModifiableModuleModel;
import consulo.module.Module;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.layer.ModifiableRootModel;
import consulo.module.creation.importing.ModuleImportContext;
import consulo.module.creation.importing.ModuleImportProvider;
import consulo.project.Project;
import consulo.ui.image.Image;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.virtualFileSystem.util.VirtualFileUtil;

import java.io.File;
import java.lang.classfile.instruction.DiscontinuedInstruction;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * @author VISTALL
 * @since 2019-08-26
 */
@ExtensionImpl
public class SandModuleImportProvider implements ModuleImportProvider<ModuleImportContext> {

    @Override
    public LocalizeValue getName() {
        return LocalizeValue.localizeTODO("sand");
    }

    @Override
    public String getId() {
        return "sand";
    }

    @Override
    public Image getIcon() {
        return AllIcons.Nodes.Static;
    }

    @Override
    public boolean canImport(Path fileOrDirectory) {
        return Files.exists(fileOrDirectory.resolve("sand.txt"));
    }

    @Override
    public boolean isOnlyForNewImport() {
        return false;
    }

    @Override
    public Coroutine<Object, Object> process(ModuleImportContext context, Project project, ModifiableModuleModel model, Consumer<Module> newModuleConsumer) {
        String path = context.getPath();

        return Coroutine.<Object, Object>first(CodeExecution.<Object, Object>apply(input -> {
            Module module = model.newModule(context.getName(), path);

            ModifiableRootModel modifiableModel = ModuleRootManager.getInstance(module).getModifiableModel();
            modifiableModel.addContentEntry(VirtualFileUtil.pathToUrl(path));
            WriteAction.runAndWait(modifiableModel::commit);

            newModuleConsumer.accept(module);
            return input;
        }));
    }
}
