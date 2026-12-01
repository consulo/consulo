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
package consulo.externalSystem.importing;

import consulo.application.Application;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.progress.Task;
import consulo.component.persist.PersistentStateComponent;
import consulo.content.library.Library;
import consulo.content.library.LibraryTable;
import consulo.externalSystem.internal.ExternalSystemInternalHelper;
import consulo.externalSystem.service.ExternalSystemResolveProjectTask;
import consulo.externalSystem.localize.ExternalSystemLocalize;
import consulo.externalSystem.model.DataNode;
import consulo.externalSystem.model.ExternalSystemDataKeys;
import consulo.externalSystem.model.ProjectSystemId;
import consulo.externalSystem.model.task.ExternalSystemTaskNotificationListener;
import consulo.externalSystem.model.task.ProgressExecutionMode;
import consulo.externalSystem.service.ExternalSystemResolveProjectTaskFactory;
import consulo.externalSystem.service.project.ExternalProjectRefreshCallback;
import consulo.externalSystem.service.project.ExternalSystemProjectRefresher;
import consulo.externalSystem.service.project.ProjectData;
import consulo.externalSystem.service.project.manage.ProjectDataManager;
import consulo.externalSystem.setting.AbstractExternalSystemSettings;
import consulo.externalSystem.setting.ExternalProjectSettings;
import consulo.externalSystem.util.DisposeAwareProjectChange;
import consulo.externalSystem.util.ExternalSystemApiUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.ModifiableModuleModel;
import consulo.module.Module;
import consulo.module.content.internal.ProjectRootManagerEx;
import consulo.module.creation.importing.ModuleImportProvider;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.project.content.library.ProjectLibraryTable;
import consulo.project.startup.StartupManager;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.wizard.WizardStep;
import consulo.ui.ex.wizard.WizardStepValidationException;
import consulo.util.io.FileUtil;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ref.SimpleReference;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * @author VISTALL
 * @since 2017-01-30
 */
public abstract class AbstractExternalModuleImportProvider implements ModuleImportProvider<ExternalModuleImportContext> {
    private static final Logger LOG = Logger.getInstance(AbstractExternalModuleImportProvider.class);

    private final ProjectDataManager myProjectDataManager;
    
    private final ProjectSystemId myExternalSystemId;

    public AbstractExternalModuleImportProvider(ProjectDataManager projectDataManager, ProjectSystemId externalSystemId) {
        myProjectDataManager = projectDataManager;
        myExternalSystemId = externalSystemId;
    }

    public ProjectSystemId getExternalSystemId() {
        return myExternalSystemId;
    }

    protected abstract void doPrepare(ExternalModuleImportContext context);

    protected abstract void beforeCommit(DataNode<ProjectData> dataNode, Project project);

    /**
     * Allows to adjust external project config file to use on the basis of the given value.
     * <p>
     * Example: a user might choose a directory which contains target config file and particular implementation expands
     * that to a particular file under the directory.
     *
     * @param file base external project config file
     * @return external project config file to use
     */
    protected abstract File getExternalProjectConfigToUse(File file);

    protected abstract void applyExtraSettings(ExternalModuleImportContext context);

    @Override
    public String getId() {
        return myExternalSystemId.getId();
    }

    @Override
    public LocalizeValue getName() {
        return myExternalSystemId.getDisplayName();
    }

    @Override
    public Coroutine<Object, Object> process(
        ExternalModuleImportContext context,
        Project project,
        ModifiableModuleModel model,
        Consumer<Module> newModuleConsumer
    ) {
        return Coroutine.<Object, Object>first(ReadLock.apply(input -> {
        project.putUserData(ExternalSystemDataKeys.NEWLY_IMPORTED_PROJECT, Boolean.TRUE);
        project.putUserData(ExternalSystemDataKeys.NEWLY_IMPORTED_SYSTEM_ID, myExternalSystemId);
        DataNode<ProjectData> externalProjectNode = context.getExternalProjectNode();
        if (externalProjectNode != null) {
            beforeCommit(externalProjectNode, project);
        }

        StartupManager.getInstance(project).runWhenProjectIsInitialized(() -> {
            AbstractExternalSystemSettings systemSettings = ExternalSystemApiUtil.getSettings(project, myExternalSystemId);
            // a storable service, which must not be created inside the write action that imports the data below
            ExternalSystemApiUtil.getLocalSettings(project, myExternalSystemId);
            ExternalProjectSettings projectSettings = getCurrentExternalProjectSettings(context);
            Set<ExternalProjectSettings> projects = new HashSet<>(systemSettings.getLinkedProjectsSettings());
            // add current importing project settings to linked projects settings or replace if similar already exist
            projects.remove(projectSettings);
            projects.add(projectSettings);

            systemSettings.copyFrom(context.getSystemSettings());
            systemSettings.setLinkedProjectsSettings(projects);

            Application application = Application.get();
            ExternalSystemInternalHelper internalHelper = application.getInstance(ExternalSystemInternalHelper.class);
            ExternalSystemResolveProjectTaskFactory taskFactory = application.getInstance(ExternalSystemResolveProjectTaskFactory.class);

            if (externalProjectNode != null) {
                internalHelper.ensureToolWindowInitialized(project, myExternalSystemId);
                ExternalSystemApiUtil.executeProjectChangeAction(new DisposeAwareProjectChange(project) {
                    @Override
                    @RequiredUIAccess
                    public void execute() {
                        ProjectRootManagerEx.getInstanceEx(project).mergeRootsChangesDuring(() -> {
                            myProjectDataManager.importData(
                                externalProjectNode.getKey(),
                                Collections.singleton(externalProjectNode),
                                project,
                                true
                            );
                            context.setExternalProjectNode(null);
                        });
                    }
                });

                Runnable resolveDependenciesTask = () -> {
                    LocalizeValue progressText = ExternalSystemLocalize.progressResolveLibraries(myExternalSystemId.getDisplayName());
                    ProgressManager.getInstance().run(new Task.Backgroundable(project, progressText, false) {
                        @Override
                        public void run(ProgressIndicator indicator) {
                            if (project.isDisposed()) {
                                return;
                            }
                            try {
                                ExternalSystemResolveProjectTask task = taskFactory.createResolveProjectTask(
                                    myExternalSystemId,
                                    project,
                                    projectSettings.getExternalProjectPath(),
                                    false
                                );
                                task.execute(indicator, ExternalSystemTaskNotificationListener.EP_NAME.getExtensions());
                                DataNode<ProjectData> projectWithResolvedLibraries = task.getExternalProject();
                                if (projectWithResolvedLibraries != null) {
                                    setupLibraries(projectWithResolvedLibraries, project);
                                }
                            }
                            finally {
                                saveImportedProject(project);
                            }
                        }
                    });
                };
                project.getUIAccess().execute(resolveDependenciesTask);
            }
        });
            return input;
        }));
    }

    /**
     * Asks current builder to ensure that target external project is defined.
     *
     * @param context current wizard context
     * @throws WizardStepValidationException if gradle project is not defined and can't be constructed
     */
    @SuppressWarnings("unchecked")
    /**
     * Resolves the external project so the wizard has something to import. The resolve runs in the background - the caller is
     * answered with a future, and a project which cannot be resolved fails it with the reason to show.
     */
    public CompletableFuture<?> ensureProjectIsDefined(ExternalModuleImportContext context) {
        LocalizeValue externalSystemName = myExternalSystemId.getReadableName();

        File projectFile = getProjectFile(context);
        if (projectFile == null) {
            return CompletableFuture.failedFuture(
                new WizardStepValidationException(ExternalSystemLocalize.errorProjectUndefined())
            );
        }
        projectFile = getExternalProjectConfigToUse(projectFile);

        CompletableFuture<Object> result = new CompletableFuture<>();

        ExternalProjectRefreshCallback callback = new ExternalProjectRefreshCallback() {
            @Override
            public void onSuccess(@Nullable DataNode<ProjectData> externalProject) {
                context.setExternalProjectNode(externalProject);

                if (externalProject == null) {
                    result.completeExceptionally(
                        new WizardStepValidationException(ExternalSystemLocalize.errorCannotParseProject(externalSystemName))
                    );
                    return;
                }

                applyProjectSettings(context);
                result.complete(externalProject);
            }

            @Override
            public void onFailure(String errorMessage, @Nullable String errorDetails) {
                if (!StringUtil.isEmpty(errorDetails)) {
                    LOG.warn(errorDetails);
                }
                result.completeExceptionally(
                    new WizardStepValidationException(ExternalSystemLocalize.errorResolveWithReason(errorMessage))
                );
            }
        };

        Project project = getContextOrDefaultProject(context);
        String externalProjectPath = FileUtil.toCanonicalPath(projectFile.getAbsolutePath());

        executeAndRestoreDefaultProjectSettings(context, project, result, () -> {
            try {
                ExternalSystemProjectRefresher.getInstance().refreshProject(
                    project,
                    myExternalSystemId,
                    externalProjectPath,
                    callback,
                    true,
                    ProgressExecutionMode.IN_BACKGROUND_ASYNC
                );
            }
            catch (IllegalArgumentException e) {
                result.completeExceptionally(
                    new WizardStepValidationException(ExternalSystemLocalize.errorCannotParseProject(externalSystemName))
                );
            }
        });

        return result;
    }

    /**
     * Applies external system-specific settings like project files location etc to the given context.
     *
     * @param context storage for the project/module settings.
     */
    public void applyProjectSettings(ExternalModuleImportContext context) {
        if (context.getExternalProjectNode() == null) {
            assert false;
            return;
        }
        context.setName(context.getExternalProjectNode().getData().getInternalName());
        context.setPath(context.getExternalProjectNode().getData().getIdeProjectFileDirectoryPath());
        applyExtraSettings(context);
    }

    private @Nullable File getProjectFile(ExternalModuleImportContext context) {
        String path = context.getProjectSettings().getExternalProjectPath();
        return path == null ? null : new File(path);
    }

    @SuppressWarnings("unchecked")
    private void executeAndRestoreDefaultProjectSettings(
        ExternalModuleImportContext context,
        Project project,
        CompletableFuture<?> done,
        Runnable task
    ) {
        if (!project.isDefault()) {
            task.run();
            return;
        }

        AbstractExternalSystemSettings systemSettings = ExternalSystemApiUtil.getSettings(project, myExternalSystemId);
        Object systemStateToRestore = null;
        if (systemSettings instanceof PersistentStateComponent persistentStateComponent) {
            systemStateToRestore = persistentStateComponent.getState();
        }
        systemSettings.copyFrom(context.getSystemSettings());
        Collection projectSettingsToRestore = systemSettings.getLinkedProjectsSettings();
        systemSettings.setLinkedProjectsSettings(Collections.singleton(getCurrentExternalProjectSettings(context)));

        Object stateToRestore = systemStateToRestore;
        done.whenComplete((r, t) -> {
            if (stateToRestore != null) {
                ((PersistentStateComponent)systemSettings).loadState(stateToRestore);
            }
            else {
                systemSettings.setLinkedProjectsSettings(projectSettingsToRestore);
            }
        });

        task.run();
    }

    
    private ExternalProjectSettings getCurrentExternalProjectSettings(ExternalModuleImportContext context) {
        ExternalProjectSettings result = context.getProjectSettings().clone();
        File externalProjectConfigFile = getExternalProjectConfigToUse(new File(result.getExternalProjectPath()));
        String linkedProjectPath = FileUtil.toCanonicalPath(externalProjectConfigFile.getPath());
        assert linkedProjectPath != null;
        result.setExternalProjectPath(linkedProjectPath);
        return result;
    }

    /**
     * The whole import sequence looks like below:
     * <p>
     * <pre>
     * <ol>
     *   <li>Get project view from the gradle tooling api without resolving dependencies (downloading libraries);</li>
     *   <li>Allow to adjust project settings before importing;</li>
     *   <li>Create IJ project and modules;</li>
     *   <li>Ask gradle tooling api to resolve library dependencies (download the if necessary);</li>
     *   <li>Configure libraries used by the gradle project at intellij;</li>
     *   <li>Configure library dependencies;</li>
     * </ol>
     * </pre>
     * <p>
     *
     * @param projectWithResolvedLibraries gradle project with resolved libraries (libraries have already been downloaded and
     *                                     are available at file system under gradle service directory)
     * @param project                      current intellij project which should be configured by libraries and module library
     *                                     dependencies information available at the given gradle project
     */
    private void setupLibraries(DataNode<ProjectData> projectWithResolvedLibraries, Project project) {
        // synchronous: the import is saved right after, and must be committed by then
        ExternalSystemApiUtil.executeProjectChangeAction(true, new DisposeAwareProjectChange(project) {
            @Override
            @RequiredUIAccess
            public void execute() {
                ProjectRootManagerEx.getInstanceEx(project).mergeRootsChangesDuring(() -> {
                    if (ExternalSystemApiUtil.isNewProjectConstruction()) {
                        // Clean existing libraries (if any).
                        LibraryTable projectLibraryTable = ProjectLibraryTable.getInstance(project);
                        if (projectLibraryTable == null) {
                            LOG.warn(
                                "Can't resolve external dependencies of the target gradle project (" + project + ")." +
                                    " Reason: project library table is undefined"
                            );
                            return;
                        }
                        LibraryTable.ModifiableModel model = projectLibraryTable.getModifiableModel();
                        try {
                            for (Library library : model.getLibraries()) {
                                model.removeLibrary(library);
                            }
                        }
                        finally {
                            model.commit();
                        }
                    }

                    // Register libraries.
                    myProjectDataManager.importData(Collections.<DataNode<?>>singletonList(projectWithResolvedLibraries), project, false);
                });
            }
        });
    }

    /**
     * An import is the whole content of a new project - its modules, its link to the external project, its run
     * configurations - so the import ends with saving it, and waits for the save: a process ending before a later
     * periodic save would leave the project empty and import it again on the next open. Called off the UI thread, from
     * the import's own background task, which therefore finishes only once the project is on disk.
     */
    private static void saveImportedProject(Project project) {
        if (project.isDisposed()) {
            return;
        }
        project.getApplication().saveAllWithProgress(project.getUIAccess()).join();
    }

    /**
     * Allows to get {@link Project} instance to use. Basically, there are two alternatives -
     * {@link ExternalModuleImportContext#getProject() project from the current wizard context} and
     * {@link ProjectManager#getDefaultProject() default project}.
     *
     * @param context current wizard context
     * @return {@link Project} instance to use
     */
    public Project getContextOrDefaultProject(ExternalModuleImportContext context) {
        Project result = context.getProject();
        if (result == null) {
            result = ProjectManager.getInstance().getDefaultProject();
        }
        return result;
    }

    @Override
    public void buildSteps(
        Consumer<WizardStep<ExternalModuleImportContext>> consumer,
        ExternalModuleImportContext context
    ) {
        consumer.accept(new SelectExternalProjectStep());
    }
    
    @Override
    public ExternalModuleImportContext createContext(@Nullable Project project) {
        return new ExternalModuleImportContext(project, this);
    }

    @Override
    public String getPathToBeImported(Path file) {
        return file.toString();
    }
}
