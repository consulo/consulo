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
package consulo.ide.impl.idea.openapi.roots.ui.configuration;

import consulo.application.Application;
import consulo.application.progress.ProgressBuilderFactory;
import consulo.application.WriteAction;
import consulo.compiler.CompilerConfiguration;
import consulo.compiler.artifact.Artifact;
import consulo.compiler.util.ModuleCompilerUtil;
import consulo.component.util.graph.GraphGenerator;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.fileChooser.FileChooser;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.ide.impl.idea.openapi.roots.ui.configuration.actions.ModuleDeleteProvider;
import consulo.module.creation.impl.internal.NewProjectDialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.module.creation.impl.internal.NewProjectWizardData;
import consulo.module.creation.impl.internal.importing.ModuleImportProcessor;
import consulo.module.creation.NewOrImportModuleUtil;
import consulo.module.creation.importing.ModuleImportContext;
import consulo.module.creation.importing.ModuleImportProvider;
import consulo.ide.setting.ShowSettingsUtil;
import consulo.ide.setting.module.LibrariesConfigurator;
import consulo.ide.setting.module.ModulesConfigurator;
import consulo.language.content.LanguageContentFolderScopes;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.ModifiableModuleModel;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.module.ModulesAlphaComparator;
import consulo.module.content.ModifiableModelCommitter;
import consulo.module.content.layer.ContentEntry;
import consulo.module.content.layer.ModifiableRootModel;
import consulo.module.content.layer.ModuleRootModel;
import consulo.project.Project;
import consulo.project.localize.ProjectLocalize;
import consulo.ui.MessageBoxes;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.AsyncPromise;
import consulo.util.concurrent.Promise;
import consulo.util.concurrent.Promises;
import consulo.util.lang.Comparing;
import consulo.util.lang.Pair;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * @author Eugene Zhuravlev
 * @since 2003-12-15
 */
public class ModulesConfiguratorImpl implements ModulesConfigurator, ModuleEditor.ChangeListener, Disposable {
    private static final Logger LOG = Logger.getInstance(ModulesConfiguratorImpl.class);

    private final Project myProject;
    private final List<ModuleEditor> myModuleEditors = new ArrayList<>();
    private final Comparator<ModuleEditor> myModuleEditorComparator =
        (editor1, editor2) -> ModulesAlphaComparator.INSTANCE.compare(editor1.getModule(), editor2.getModule());
    private boolean myModified = false;
    private ModifiableModuleModel myModuleModel;
    private boolean myModuleModelCommitted = false;

    private final List<ModuleEditor.ChangeListener> myAllModulesChangeListeners = new ArrayList<>();

    private final Supplier<LibrariesConfigurator> myLibrariesConfiguratorSupplier;

    private String myCompilerOutputUrl;

    public ModulesConfiguratorImpl(Project project, Supplier<LibrariesConfigurator> librariesConfiguratorSupplier) {
        myProject = project;
        myLibrariesConfiguratorSupplier = librariesConfiguratorSupplier;
    }

    @Override
    @RequiredUIAccess
    public void dispose() {
        for (ModuleEditor moduleEditor : myModuleEditors) {
            Disposer.dispose(moduleEditor);
        }
        myModuleEditors.clear();

        WriteAction.run(() -> {
            if (myModuleModel != null) {
                myModuleModel.dispose();
            }
        });
    }

    @Override
    
    public Module[] getModules() {
        return myModuleModel.getModules();
    }

    @Override
    public @Nullable Module getModule(String name) {
        Module moduleByName = myModuleModel.findModuleByName(name);
        if (moduleByName != null) {
            return moduleByName;
        }
        return myModuleModel.getModuleToBeRenamed(name); //if module was renamed
    }

    public @Nullable ModuleEditor getModuleEditor(Module module) {
        for (ModuleEditor moduleEditor : myModuleEditors) {
            if (module.equals(moduleEditor.getModule())) {
                return moduleEditor;
            }
        }
        return null;
    }

    @Override
    public ModuleRootModel getRootModel(Module module) {
        return getOrCreateModuleEditor(module).getRootModel();
    }

    public ModuleEditor getOrCreateModuleEditor(Module module) {
        LOG.assertTrue(getModule(module.getName()) != null, "Module has been deleted");
        ModuleEditor editor = getModuleEditor(module);
        if (editor == null) {
            editor = doCreateModuleEditor(module);
        }
        return editor;
    }

    private ModuleEditor doCreateModuleEditor(Module module) {
        ModuleEditor moduleEditor = new TabbedModuleEditor(myProject, this, myLibrariesConfiguratorSupplier.get(), module);

        myModuleEditors.add(moduleEditor);

        moduleEditor.addChangeListener(this);
        Disposer.register(moduleEditor, () -> moduleEditor.removeChangeListener(ModulesConfiguratorImpl.this));
        return moduleEditor;
    }

    @RequiredUIAccess
    public void reset() {
        myCompilerOutputUrl = CompilerConfiguration.getInstance(myProject).getCompilerOutputUrl();

        myModuleModel = ModuleManager.getInstance(myProject).getModifiableModel();

        if (!myModuleEditors.isEmpty()) {
            LOG.error("module editors was not disposed");
            myModuleEditors.clear();
        }
        Module[] modules = myModuleModel.getModules();
        if (modules.length > 0) {
            for (Module module : modules) {
                getOrCreateModuleEditor(module);
            }
            Collections.sort(myModuleEditors, myModuleEditorComparator);
        }
        myModified = false;
    }

    @Override
    public void moduleStateChanged(ModifiableRootModel moduleRootModel) {
        for (ModuleEditor.ChangeListener listener : myAllModulesChangeListeners) {
            listener.moduleStateChanged(moduleRootModel);
        }

        // todo context.getDaemonAnalyzer().queueUpdate(new ModuleProjectStructureElement(context, moduleRootModel.getModule()));
    }

    public void addAllModuleChangeListener(ModuleEditor.ChangeListener listener) {
        myAllModulesChangeListeners.add(listener);
    }

    public GraphGenerator<ModuleRootModel> createGraphGenerator() {
        Map<Module, ModuleRootModel> models = new HashMap<>();
        for (ModuleEditor moduleEditor : myModuleEditors) {
            models.put(moduleEditor.getModule(), moduleEditor.getRootModel());
        }
        return ModuleCompilerUtil.createGraphGenerator(models);
    }

    @RequiredUIAccess
    public void apply() throws ConfigurationException {
        CompilerConfiguration.getInstance(myProject).setCompilerOutputUrl(myCompilerOutputUrl);

        // validate content and source roots
        Map<VirtualFile, String> contentRootToModuleNameMap = new HashMap<>();
        Map<VirtualFile, VirtualFile> srcRootsToContentRootMap = new HashMap<>();
        for (ModuleEditor moduleEditor : myModuleEditors) {
            ModifiableRootModel rootModel = moduleEditor.getModifiableRootModel();
            ContentEntry[] contents = rootModel.getContentEntries();
            for (ContentEntry contentEntry : contents) {
                VirtualFile contentRoot = contentEntry.getFile();
                if (contentRoot == null) {
                    continue;
                }
                String moduleName = moduleEditor.getName();
                String previousName = contentRootToModuleNameMap.put(contentRoot, moduleName);
                if (previousName != null && !previousName.equals(moduleName)) {
                    throw new ConfigurationException(ProjectLocalize.modulePathsValidationDuplicateContentError(
                        contentRoot.getPresentableUrl(),
                        previousName,
                        moduleName
                    ));
                }

                VirtualFile[] sourceAndTestFiles = contentEntry.getFolderFiles(LanguageContentFolderScopes.all(false));
                for (VirtualFile srcRoot : sourceAndTestFiles) {
                    VirtualFile anotherContentRoot = srcRootsToContentRootMap.put(srcRoot, contentRoot);
                    if (anotherContentRoot != null) {
                        String problematicModule;
                        String correctModule;
                        if (VirtualFileUtil.isAncestor(anotherContentRoot, contentRoot, true)) {
                            problematicModule = contentRootToModuleNameMap.get(anotherContentRoot);
                            correctModule = contentRootToModuleNameMap.get(contentRoot);
                        }
                        else {
                            problematicModule = contentRootToModuleNameMap.get(contentRoot);
                            correctModule = contentRootToModuleNameMap.get(anotherContentRoot);
                        }
                        throw new ConfigurationException(ProjectLocalize.modulePathsValidationDuplicateSourceRootError(
                            problematicModule,
                            srcRoot.getPresentableUrl(),
                            correctModule
                        ));
                    }
                }
            }
        }
        // additional validation: directories marked as src roots must belong to the same module as their corresponding content root
        for (Map.Entry<VirtualFile, VirtualFile> entry : srcRootsToContentRootMap.entrySet()) {
            VirtualFile srcRoot = entry.getKey();
            VirtualFile correspondingContent = entry.getValue();
            String expectedModuleName = contentRootToModuleNameMap.get(correspondingContent);

            for (VirtualFile candidateContent = srcRoot; candidateContent != null && !candidateContent.equals(correspondingContent);
                 candidateContent = candidateContent.getParent()) {
                String moduleName = contentRootToModuleNameMap.get(candidateContent);
                if (moduleName != null && !moduleName.equals(expectedModuleName)) {
                    throw new ConfigurationException(ProjectLocalize.modulePathsValidationSourceRootBelongsToAnotherModuleError(
                        srcRoot.getPresentableUrl(),
                        expectedModuleName,
                        moduleName
                    ));
                }
            }
        }

        List<ModifiableRootModel> models = new ArrayList<>(myModuleEditors.size());
        for (ModuleEditor moduleEditor : myModuleEditors) {
            moduleEditor.canApply();
        }

        for (ModuleEditor moduleEditor : myModuleEditors) {
            ModifiableRootModel model = moduleEditor.apply();
            if (model != null) {
                models.add(model);
            }
        }

        Application.get().runWriteAction(() -> {
            try {
                ModifiableRootModel[] rootModels = models.toArray(new ModifiableRootModel[models.size()]);
                ModifiableModelCommitter.getInstance(myProject).multiCommit(rootModels, myModuleModel);
                myModuleModelCommitted = true;
            }
            finally {

                myModuleModel = ModuleManager.getInstance(myProject).getModifiableModel();
                myModuleModelCommitted = false;
            }
        });

        myModified = false;
    }

    public void setModified(boolean modified) {
        myModified = modified;
    }

    @Override
    public ModifiableModuleModel getModuleModel() {
        return myModuleModel;
    }

    
    @Override
    public String getRealName(Module module) {
        ModifiableModuleModel moduleModel = getModuleModel();
        String newName = moduleModel.getNewName(module);
        return newName != null ? newName : module.getName();
    }

    @Override
    public boolean isModuleModelCommitted() {
        return myModuleModelCommitted;
    }

    @Override
    public @Nullable ModifiableRootModel getModuleEditorModelProxy(Module module) {
        ModuleEditor moduleEditor = getModuleEditor(module);
        if (moduleEditor != null) {
            return moduleEditor.getModifiableRootModelProxy();
        }
        return null;
    }

    @RequiredUIAccess
    public CompletableFuture<Boolean> deleteModule(Module module, consulo.ui.@Nullable Component parent) {
        ModuleEditor moduleEditor = getModuleEditor(module);
        if (moduleEditor == null) {
            return CompletableFuture.completedFuture(true);
        }

        LocalizeValue question = myModuleEditors.size() == 1
            ? ProjectLocalize.moduleRemoveLastConfirmation()
            : ProjectLocalize.moduleRemoveConfirmation(module.getName());

        UIAccess uiAccess = UIAccess.current();
        return MessageBoxes.yesNo()
            .title(ProjectLocalize.moduleRemoveConfirmationTitle())
            .text(question)
            .showAsync(parent)
            .thenApplyAsync(remove -> {
                if (!Boolean.TRUE.equals(remove)) {
                    return false;
                }

                doRemoveModule(moduleEditor);
                return true;
            }, uiAccess);
    }

    
    @RequiredUIAccess
    @SuppressWarnings("unchecked")
    public Promise<List<Module>> addModule(boolean anImport) {
        if (myProject.isDefault()) {
            return Promises.rejectedPromise();
        }

        if (anImport) {
            UIAccess uiAccess = UIAccess.current();
            AsyncPromise<List<Module>> asyncPromise = new AsyncPromise<>();
            CompletableFuture<Pair<ModuleImportContext, ModuleImportProvider<ModuleImportContext>>> chooser =
                ModuleImportProcessor.showFileChooser(myProject, null);

            chooser.whenComplete((pair, error) -> {
                if (error != null) {
                    asyncPromise.setError("rejected");
                    return;
                }

                ModuleImportProvider<ModuleImportContext> importProvider = pair.getSecond();
                ModuleImportContext importContext = pair.getFirst();
                assert importProvider != null;
                assert importContext != null;

                List<Module> modules = new ArrayList<>();

                // the module model is committed by the configurable, so the import only runs the provider
                Application.get().getInstance(ProgressBuilderFactory.class)
                    .newProgressBuilder(myProject, importProvider.getName())
                    .execute(uiAccess, () -> importProvider.process(importContext, myProject, myModuleModel, modules::add))
                    .whenCompleteAsync((result, importError) -> {
                        if (importError != null) {
                            asyncPromise.setError(importError);
                            return;
                        }

                        for (Module module : modules) {
                            getOrCreateModuleEditor(module);
                        }

                        asyncPromise.setResult(modules);
                    }, uiAccess);
            });

            return asyncPromise;
        }
        else {
            FileChooserDescriptor fileChooserDescriptor = new FileChooserDescriptor(false, true, false, false, false, false) {
                @RequiredUIAccess
                @Override
                public boolean isFileSelectable(VirtualFile file) {
                    if (!super.isFileSelectable(file)) {
                        return false;
                    }
                    for (Module module : myModuleModel.getModules()) {
                        VirtualFile moduleDir = module.getModuleDir();
                        if (moduleDir != null && moduleDir.equals(file)) {
                            return false;
                        }
                    }
                    return true;
                }
            };
            fileChooserDescriptor.withTitle(ProjectLocalize.chooseModuleHome());

            AsyncPromise<List<Module>> promise = new AsyncPromise<>();

            FileChooser.chooseFile(fileChooserDescriptor, myProject, null).whenComplete((moduleDir, chooserError) -> {
                if (chooserError != null) {
                    promise.setError("rejected from chooser");
                    return;
                }

                NewProjectDialogDescriptor descriptor = new NewProjectDialogDescriptor(moduleDir);

                Application.get().getInstance(DialogService.class)
                    .build(myProject, descriptor)
                    .showAsync()
                    .whenComplete((value, dialogError) -> {
                        if (dialogError != null) {
                            promise.setError("dialog canceled");
                            return;
                        }

                        NewProjectWizardData panel = descriptor.getWizardData();

                        Module newModule = NewOrImportModuleUtil.doCreate(
                            panel.getProcessor(),
                            panel.getWizardContext(),
                            myModuleModel,
                            moduleDir,
                            false
                        );

                        getOrCreateModuleEditor(newModule);

                        Collections.sort(myModuleEditors, myModuleEditorComparator);

                        processModuleCountChanged();

                        promise.setResult(Collections.singletonList(newModule));
                    });
            });

            return promise;
        }
    }

    @RequiredUIAccess
    private void doRemoveModule(ModuleEditor selectedEditor) {
        // do remove
        myModuleEditors.remove(selectedEditor);

        // destroyProcess removed module
        Module moduleToRemove = selectedEditor.getModule();
        // remove all dependencies on the module that is about to be removed
        List<ModifiableRootModel> modifiableRootModels = new ArrayList<>();
        for (ModuleEditor moduleEditor : myModuleEditors) {
            ModifiableRootModel modifiableRootModel = moduleEditor.getModifiableRootModelProxy();
            modifiableRootModels.add(modifiableRootModel);
        }

        // destroyProcess editor
        ModuleDeleteProvider.removeModule(moduleToRemove, null, modifiableRootModels, myModuleModel);
        processModuleCountChanged();
        Disposer.dispose(selectedEditor);
    }

    private void processModuleCountChanged() {
        for (ModuleEditor moduleEditor : myModuleEditors) {
            moduleEditor.fireModuleStateChanged();
        }
    }

    
    @Override
    public String getCompilerOutputUrl() {
        return myCompilerOutputUrl;
    }

    @Override
    public void setCompilerOutputUrl(String compilerOutputUrl) {
        myCompilerOutputUrl = compilerOutputUrl;
    }

    @Override
    public void processModuleCompilerOutputChanged(String baseUrl) {
        setCompilerOutputUrl(baseUrl);

        for (ModuleEditor moduleEditor : myModuleEditors) {
            moduleEditor.updateCompilerOutputPathChanged(baseUrl, moduleEditor.getName());
        }
    }

    public boolean isModified() {
        String compilerOutputUrl = CompilerConfiguration.getInstance(myProject).getCompilerOutputUrl();
        if (!Objects.equals(myCompilerOutputUrl, compilerOutputUrl)) {
            return true;
        }

        if (myModuleModel.isChanged()) {
            return true;
        }
        for (ModuleEditor moduleEditor : myModuleEditors) {
            if (moduleEditor.isModified()) {
                return true;
            }
        }
        return myModified;
    }

    @RequiredUIAccess
    public static void showArtifactSettings(Project project, @Nullable Artifact artifact) {
        ShowSettingsUtil.getInstance().showProjectStructureDialog(project, config -> config.select(artifact, true));
    }

    public void moduleRenamed(Module module, String oldName, String name) {

        for (ModuleEditor moduleEditor : myModuleEditors) {
            if (module == moduleEditor.getModule() && Comparing.strEqual(moduleEditor.getName(), oldName)) {
                moduleEditor.setModuleName(name);
                moduleEditor.updateCompilerOutputPathChanged(getCompilerOutputUrl(), name);
                // todo context.getDaemonAnalyzer().queueUpdate(new ModuleProjectStructureElement(this, module));
                return;
            }
        }
    }
}
