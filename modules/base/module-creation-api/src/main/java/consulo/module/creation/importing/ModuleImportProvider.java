/*
 * Copyright 2013-2017 consulo.io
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
package consulo.module.creation.importing;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.component.extension.ExtensionPointName;
import consulo.component.extension.TypeExtension;
import consulo.module.creation.ui.UnifiedProjectOrModuleNameStep;
import consulo.localize.LocalizeValue;
import consulo.module.ModifiableModuleModel;
import consulo.module.Module;
import consulo.project.Project;
import consulo.ui.ex.wizard.WizardStep;
import consulo.ui.image.Image;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * @author VISTALL
 * @since 2017-01-30
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface ModuleImportProvider<C extends ModuleImportContext> extends TypeExtension {
    @SuppressWarnings("unchecked")
    
    default C createContext(@Nullable Project project) {
        return (C)new ModuleImportContext(project);
    }

    /**
     * A context for importing the given file, filled the way the import starts out before anyone changes it: the
     * path and the name are those of the directory to be imported.
     */
    default C createContext(@Nullable Project project, Path targetFile) {
        C context = createContext(project);

        String pathToImport = getPathToBeImported(targetFile);
        // the target may be a file of a remote platform - the context resolves its paths there
        context.setFileSystem(targetFile.getFileSystem());
        context.setPath(pathToImport);
        Path fileName = targetFile.getFileSystem().getPath(pathToImport).getFileName();
        context.setName(fileName == null ? pathToImport : fileName.toString());
        context.setFileToImport(targetFile.toString());
        return context;
    }

    /**
     * Initialize context without wizard, so we can import in headless env, or without showing explicit import dialog
     */
    default void initializeSilently(C context) {
    }

    /**
     * If return false - this provider will be available from 'Import Module' action from project structure
     */
    default boolean isOnlyForNewImport() {
        return true;
    }

    @Override
    default LocalizeValue getDisplayName() {
        return getName();
    }

    abstract LocalizeValue getName();

    abstract Image getIcon();

    boolean canImport(Path fileOrDirectory);

    Coroutine<Object, Object> process(
        C context,
        Project project,
        ModifiableModuleModel model,
        Consumer<Module> newModuleConsumer
    );

    default String getPathToBeImported(Path file) {
        return getDefaultPath(file);
    }

    static String getDefaultPath(Path fileOrDir) {
        return Files.isDirectory(fileOrDir) ? fileOrDir.toString() : fileOrDir.getParent().toString();
    }

    default void buildSteps(Consumer<WizardStep<C>> consumer, C context) {
        consumer.accept(new UnifiedProjectOrModuleNameStep<>(context));
    }
}
