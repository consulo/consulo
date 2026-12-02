package consulo.externalSystem.impl.internal.service.project.manage;

import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.WriteAction;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.compiler.ModuleCompilerPathsManager;
import consulo.content.ContentFolderTypeProvider;
import consulo.externalSystem.impl.internal.service.project.ProjectStructureHelper;
import consulo.externalSystem.model.DataNode;
import consulo.externalSystem.model.Key;
import consulo.externalSystem.model.ProjectKeys;
import consulo.externalSystem.model.project.ModuleData;
import consulo.externalSystem.rt.model.ExternalSystemSourceType;
import consulo.externalSystem.service.module.extension.ExternalSystemMutableModuleExtension;
import consulo.externalSystem.service.project.ProjectData;
import consulo.externalSystem.service.project.manage.ProjectDataService;
import consulo.externalSystem.util.DisposeAwareProjectChange;
import consulo.externalSystem.util.ExternalSystemApiUtil;
import consulo.externalSystem.util.ExternalSystemConstants;
import consulo.externalSystem.util.Order;
import consulo.language.content.ProductionContentFolderTypeProvider;
import consulo.language.content.ProductionResourceContentFolderTypeProvider;
import consulo.language.content.TestContentFolderTypeProvider;
import consulo.language.content.TestResourceContentFolderTypeProvider;
import consulo.logging.Logger;
import consulo.module.ModifiableModuleModel;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.module.ModuleWithNameAlreadyExistsException;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.layer.ModifiableRootModel;
import consulo.module.content.layer.orderEntry.LibraryOrderEntry;
import consulo.module.content.layer.orderEntry.ModuleOrderEntry;
import consulo.module.content.layer.orderEntry.OrderEntry;
import consulo.module.content.layer.orderEntry.RootPolicy;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Encapsulates functionality of importing gradle module to the intellij project.
 *
 * @author Denis Zhdanov
 * @since 2012-02-07
 */
@Order(ExternalSystemConstants.BUILTIN_SERVICE_ORDER)
@ExtensionImpl
public class ModuleDataService implements ProjectDataService<ModuleData, Module> {
    public static ModuleDataService getInstance() {
        return EP_NAME.findExtension(ModuleDataService.class);
    }

    public static final consulo.util.dataholder.Key<ModuleData> MODULE_DATA_KEY = consulo.util.dataholder.Key.create("MODULE_DATA_KEY");

    private static final Logger LOG = Logger.getInstance(ModuleDataService.class);

    /**
     * We can't modify project modules (add/remove) until it's initialised, so, we delay that activity. Current constant
     * holds number of milliseconds to wait between 'after project initialisation' processing attempts.
     */
    private static final int PROJECT_INITIALISATION_DELAY_MS = (int)TimeUnit.SECONDS.toMillis(1);

    private Future<?> myFuture = CompletableFuture.completedFuture(null);

    
    @Override
    public Key<ModuleData> getTargetDataKey() {
        return ProjectKeys.MODULE;
    }

    @Override
    @RequiredUIAccess
    public void importData(
        Collection<DataNode<ModuleData>> toImport,
        Project project,
        boolean synchronous
    ) {
        if (toImport.isEmpty()) {
            return;
        }
        if (!project.isInitialized()) {
            myFuture = AppExecutorUtil.getAppScheduledExecutorService()
                .schedule(new ImportModulesTask(project, toImport, synchronous), PROJECT_INITIALISATION_DELAY_MS, TimeUnit.MILLISECONDS);
            return;
        }
        ExternalSystemApiUtil.executeProjectChangeAction(synchronous, new DisposeAwareProjectChange(project) {
            @RequiredUIAccess
            @Override
            public void execute() {
                Collection<DataNode<ModuleData>> toCreate = filterExistingModules(toImport, project);
                if (!toCreate.isEmpty()) {
                    createModules(toCreate, project);
                }
                for (DataNode<ModuleData> node : toImport) {
                    Module module = ProjectStructureHelper.findIdeModule(node.getData(), project);
                    if (module != null) {
                        syncPaths(module, node.getData());
                    }
                }
            }
        });
    }

    @RequiredUIAccess
    private void createModules(Collection<DataNode<ModuleData>> toCreate, Project project) {
        Map<DataNode<ModuleData>, Module> moduleMappings = new HashMap<>();
        project.getApplication().runWriteAction(new Runnable() {
            @Override
            public void run() {
                ModuleManager moduleManager = ModuleManager.getInstance(project);
                for (DataNode<ModuleData> module : toCreate) {
                    importModule(moduleManager, module);
                }
            }

            @RequiredWriteAction
            private void importModule(ModuleManager moduleManager, DataNode<ModuleData> module) {
                ModuleData moduleData = module.getData();
                Module created = moduleManager.newModule(moduleData.getExternalName(), moduleData.getModuleDirPath());
                // a module of the directory is there already - one of a project opened as a plain directory: it becomes
                // the module of the build, under the name the build gives it, which is what the rest of the import finds it by
                if (!created.getName().equals(moduleData.getExternalName())) {
                    ModifiableModuleModel modifiableModel = moduleManager.getModifiableModel();
                    try {
                        modifiableModel.renameModule(created, moduleData.getExternalName());
                        modifiableModel.commit();
                    }
                    catch (ModuleWithNameAlreadyExistsException e) {
                        modifiableModel.dispose();
                        LOG.warn("The module " + created.getName() + " is not renamed to " + moduleData.getExternalName(), e);
                    }
                }

                // Ensure that the dependencies are clear (used to be not clear when manually removing the module and importing it via gradle)
                ModuleRootManager moduleRootManager = ModuleRootManager.getInstance(created);
                ModifiableRootModel moduleRootModel = moduleRootManager.getModifiableModel();

                setModuleOptions(created, moduleRootModel, module);

                RootPolicy<Object> visitor = new RootPolicy<>() {
                    @Override
                    public Object visitLibraryOrderEntry(LibraryOrderEntry libraryOrderEntry, Object value) {
                        moduleRootModel.removeOrderEntry(libraryOrderEntry);
                        return value;
                    }

                    @Override
                    public Object visitModuleOrderEntry(ModuleOrderEntry moduleOrderEntry, Object value) {
                        moduleRootModel.removeOrderEntry(moduleOrderEntry);
                        return value;
                    }
                };
                try {
                    for (OrderEntry orderEntry : moduleRootModel.getOrderEntries()) {
                        orderEntry.accept(visitor, null);
                    }
                }
                finally {
                    moduleRootModel.commit();
                }
                moduleMappings.put(module, created);
            }
        });
    }

    
    @RequiredUIAccess
    private Collection<DataNode<ModuleData>> filterExistingModules(
        Collection<DataNode<ModuleData>> modules,
        Project project
    ) {
        Collection<DataNode<ModuleData>> result = new ArrayList<>();
        for (DataNode<ModuleData> node : modules) {
            ModuleData moduleData = node.getData();
            Module module = ProjectStructureHelper.findIdeModule(moduleData, project);
            if (module == null) {
                result.add(node);
            }
            else {
                setModuleOptions(module, null, node);
            }
        }
        return result;
    }

    private static void syncPaths(Module module, ModuleData data) {
        ModuleCompilerPathsManager compilerPathsManager = ModuleCompilerPathsManager.getInstance(module);
        compilerPathsManager.setInheritedCompilerOutput(data.isInheritProjectCompileOutputPath());
        if (!data.isInheritProjectCompileOutputPath()) {
            Map<ExternalSystemSourceType, ContentFolderTypeProvider> setPaths = new LinkedHashMap<>();
            setPaths.put(ExternalSystemSourceType.SOURCE, ProductionContentFolderTypeProvider.getInstance());
            setPaths.put(ExternalSystemSourceType.TEST, TestContentFolderTypeProvider.getInstance());
            setPaths.put(ExternalSystemSourceType.RESOURCE, ProductionResourceContentFolderTypeProvider.getInstance());
            setPaths.put(ExternalSystemSourceType.TEST_RESOURCE, TestResourceContentFolderTypeProvider.getInstance());

            for (Map.Entry<ExternalSystemSourceType, ContentFolderTypeProvider> entry : setPaths.entrySet()) {
                ExternalSystemSourceType sourceType = entry.getKey();
                ContentFolderTypeProvider provider = entry.getValue();

                String outputPath = data.getCompileOutputPath(sourceType);
                if (outputPath != null) {
                    compilerPathsManager.setCompilerOutputUrl(provider, VirtualFileUtil.pathToUrl(outputPath));
                }
            }
        }
    }

    @Override
    @RequiredUIAccess
    public void removeData(Collection<? extends Module> modules, Project project, boolean synchronous) {
        if (modules.isEmpty()) {
            return;
        }
        ExternalSystemApiUtil.executeProjectChangeAction(synchronous, new DisposeAwareProjectChange(project) {
            @RequiredUIAccess
            @Override
            @RequiredWriteAction
            public void execute() {
                ModuleManager moduleManager = ModuleManager.getInstance(project);

                for (Module module : modules) {
                    if (module.isDisposed()) {
                        continue;
                    }
                    moduleManager.disposeModule(module);
                }
            }
        });
    }

    @RequiredUIAccess
    public static void unlinkModuleFromExternalSystem(Module module) {
        ModifiableRootModel modifiableModel = ModuleRootManager.getInstance(module).getModifiableModel();

        ExternalSystemMutableModuleExtension<?> extension = modifiableModel.getExtension(ExternalSystemMutableModuleExtension.class);
        if (extension != null) {
            extension.setEnabled(false);
            extension.removeAllOptions();
        }

        WriteAction.run(modifiableModel::commit);
    }

    private class ImportModulesTask implements Runnable {

        private final Project myProject;
        private final Collection<DataNode<ModuleData>> myModules;
        private final boolean mySynchronous;

        ImportModulesTask(Project project, Collection<DataNode<ModuleData>> modules, boolean synchronous) {
            myProject = project;
            myModules = modules;
            mySynchronous = synchronous;
        }

        @Override
        @RequiredUIAccess
        public void run() {
            myFuture.cancel(false);
            if (!myProject.isInitialized()) {
                myFuture = AppExecutorUtil.getAppScheduledExecutorService().schedule(
                    new ImportModulesTask(myProject, myModules, mySynchronous),
                    PROJECT_INITIALISATION_DELAY_MS,
                    TimeUnit.MILLISECONDS
                );
                return;
            }

            importData(myModules, myProject, mySynchronous);
        }
    }

    @RequiredUIAccess
    private static void setModuleOptions(
        Module module,
        @Nullable ModifiableRootModel originalModel,
        DataNode<ModuleData> moduleDataNode
    ) {
        ModuleData moduleData = moduleDataNode.getData();
        module.putUserData(MODULE_DATA_KEY, moduleData);

        ProjectData projectData = moduleDataNode.getData(ProjectKeys.PROJECT);
        if (projectData == null) {
            throw new IllegalArgumentException("projectData is null");
        }

        ModifiableRootModel otherModel = originalModel == null ? ModuleRootManager.getInstance(module).getModifiableModel() : originalModel;

        // remove prev. extension
        ExternalSystemMutableModuleExtension<?> oldExtension = otherModel.getExtension(ExternalSystemMutableModuleExtension.class);
        if (oldExtension != null) {
            oldExtension.setEnabled(false);
            oldExtension.removeAllOptions();
        }

        ExternalSystemMutableModuleExtension<?> newExtension = otherModel.getExtensionWithoutCheck(projectData.getOwner().getId());
        if (newExtension == null) {
            LOG.error("ModuleExtension is not registered for externalSystem: " + projectData.getOwner().getId());
            return;
        }

        newExtension.setEnabled(true);
        newExtension.setOption(ExternalSystemConstants.EXTERNAL_SYSTEM_ID_KEY, moduleData.getOwner().toString());
        newExtension.setOption(ExternalSystemConstants.LINKED_PROJECT_PATH_KEY, moduleData.getLinkedExternalProjectPath());
        newExtension.setOption(ExternalSystemConstants.LINKED_PROJECT_ID_KEY, moduleData.getId());
        if (moduleData.getGroup() != null) {
            newExtension.setOption(ExternalSystemConstants.EXTERNAL_SYSTEM_MODULE_GROUP_KEY, moduleData.getGroup());
        }
        if (moduleData.getVersion() != null) {
            newExtension.setOption(ExternalSystemConstants.EXTERNAL_SYSTEM_MODULE_VERSION_KEY, moduleData.getVersion());
        }

        newExtension.setOption(ExternalSystemConstants.ROOT_PROJECT_PATH_KEY, projectData.getLinkedExternalProjectPath());

        if (originalModel == null) {
            WriteAction.run(otherModel::commit);
        }
    }
}
