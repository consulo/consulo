// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.externalSystem.impl.internal.autolink;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.component.extension.ExtensionPoint;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.disposer.util.DisposableList;
import consulo.externalSystem.autoimport.ExternalSystemProjectId;
import consulo.externalSystem.autolink.ExternalSystemProjectLinkListener;
import consulo.externalSystem.autolink.ExternalSystemUnlinkedProjectAware;
import consulo.externalSystem.autolink.ExternalSystemUnlinkedProjectSettings;
import consulo.externalSystem.impl.internal.autoimport.changes.vfs.VirtualFileChangesListener;
import consulo.externalSystem.model.ExternalSystemDataKeys;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.module.content.ModuleRootManager;
import consulo.module.extension.ModuleExtension;
import consulo.project.Project;
import consulo.project.internal.ProjectConfigurationTracker;
import consulo.project.startup.BackgroundStartupActivity;
import consulo.ui.UIAccess;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.event.VFileContentChangeEvent;
import consulo.virtualFileSystem.event.VFileEvent;
import jakarta.annotation.Nonnull;
import jakarta.inject.Inject;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Finds the builds of the project nothing has linked yet: a project opened with no model gets its single build linked
 * at once; every other build found - also one created later - is offered with a notification.
 */
@ExtensionImpl
public class UnlinkedProjectStartupActivity implements BackgroundStartupActivity {
    private static final Logger LOG = Logger.getInstance("#consulo.externalSystem.autolink");

    private final Application myApplication;

    @Inject
    public UnlinkedProjectStartupActivity(Application application) {
        myApplication = application;
    }

    @Override
    public void runActivity(@Nonnull Project project, @Nonnull UIAccess uiAccess) {
        loadProjectIfSingleUnlinkedProjectFound(project);
        ProjectRoots projectRoots = installProjectRootsScanner(project);
        installUnlinkedProjectScanner(project, projectRoots);
    }

    private ExtensionPoint<ExternalSystemUnlinkedProjectAware> extensions() {
        return myApplication.getExtensionPoint(ExternalSystemUnlinkedProjectAware.class);
    }

    private static boolean isEnabledAutoLink(Project project) {
        return ExternalSystemUnlinkedProjectSettings.getInstance(project).isEnabledAutoLink();
    }

    /**
     * A project an import has just been created with - it links its build itself.
     */
    private static boolean isNewExternalProject(Project project) {
        return Boolean.TRUE.equals(project.getUserData(ExternalSystemDataKeys.NEWLY_IMPORTED_PROJECT));
    }

    /**
     * No modules, or modules nothing has set up - only the folders of a project opened as a plain directory, such as
     * the module a server opening a folder makes for it.
     */
    private static boolean isOpenedWithEmptyModel(Project project) {
        for (Module module : ModuleManager.getInstance(project).getModules()) {
            for (ModuleExtension extension : ModuleRootManager.getInstance(module).getExtensions()) {
                if (extension.isEnabled()) {
                    return false;
                }
            }
        }
        return true;
    }

    private void loadProjectIfSingleUnlinkedProjectFound(Project project) {
        String externalProjectPath = project.getBasePath();
        if (externalProjectPath == null) {
            return;
        }
        boolean isNewExternalProject = isNewExternalProject(project);
        boolean isEnabledAutoLink = isEnabledAutoLink(project);
        boolean isOpenedWithEmptyModel = isOpenedWithEmptyModel(project);
        boolean isExpectedAutoLink = isEnabledAutoLink && isOpenedWithEmptyModel;

        List<ExternalSystemUnlinkedProjectAware> linkedProjects = new ArrayList<>();
        List<ExternalSystemUnlinkedProjectAware> unlinkedProjects = new ArrayList<>();
        extensions().forEachExtensionSafe(extension -> {
            if (extension.isLinkedProject(project, externalProjectPath)) {
                linkedProjects.add(extension);
            }
            else if (hasBuildFiles(extension, project, externalProjectPath)) {
                unlinkedProjects.add(extension);
            }
        });

        if (!isNewExternalProject && isExpectedAutoLink && unlinkedProjects.size() == 1 && linkedProjects.isEmpty()) {
            ExternalSystemUnlinkedProjectAware extension = unlinkedProjects.get(0);
            linkAndLoad(project, externalProjectPath, extension);
            LOG.debug(createProjectId(extension, externalProjectPath) + ": project is auto-linked");
            return;
        }

        if (LOG.isDebugEnabled()) {
            LOG.debug("Project '" + project.getName() + "' wasn't auto-linked:"
                + "\n  linkedProjects=" + linkedProjects
                + "\n  unlinkedProjects=" + unlinkedProjects
                + "\n  isNewExternalProject=" + isNewExternalProject
                + "\n  isExpectedAutoLink=" + isExpectedAutoLink
                + "\n    isEnabledAutoLink=" + isEnabledAutoLink
                + "\n    isOpenedWithEmptyModel=" + isOpenedWithEmptyModel);
        }
    }

    private ProjectRoots installProjectRootsScanner(Project project) {
        ProjectRoots projectRoots = new ProjectRoots();
        String rootProjectPath = project.getBasePath();
        if (rootProjectPath != null && !hasLinkedProject(project, rootProjectPath)) {
            projectRoots.addProjectRoot(rootProjectPath);
        }
        extensions().forEachExtensionSafe(extension -> {
            Disposable extensionDisposable = createExtensionDisposable(project);
            extension.subscribe(project, new ExternalSystemProjectLinkListener() {
                @Override
                public void onProjectLinked(String externalProjectPath) {
                    projectRoots.removeProjectRoot(externalProjectPath);
                }
            }, extensionDisposable);
        });
        return projectRoots;
    }

    private void installUnlinkedProjectScanner(Project project, ProjectRoots projectRoots) {
        extensions().forEachExtensionSafe(extension -> {
            Disposable extensionDisposable = createExtensionDisposable(project);
            // Register the remove listener before the first update. A project root can be linked during this update.
            projectRoots.whenProjectRootRemoved(extensionDisposable, projectRoot -> expireNotification(project, projectRoot, extension));
            whenProjectRootsChanged(projectRoots, extensionDisposable, changedRoots -> {
                for (String projectRoot : changedRoots) {
                    updateNotification(project, projectRoots, projectRoot, extension);
                }
            });
            projectRoots.withProjectRoot(extensionDisposable, projectRoot -> updateNotification(project, projectRoots, projectRoot, extension));
        });
    }

    private static Disposable createExtensionDisposable(Project project) {
        Disposable disposable = Disposable.newDisposable("UnlinkedProjectStartupActivity");
        Disposer.register(project, disposable);
        return disposable;
    }

    private boolean hasLinkedProject(Project project, String projectRoot) {
        boolean[] linked = new boolean[1];
        extensions().forEachExtensionSafe(extension -> {
            if (!linked[0] && extension.isLinkedProject(project, projectRoot)) {
                linked[0] = true;
            }
        });
        return linked[0];
    }

    private static void updateNotification(
        Project project,
        ProjectRoots projectRoots,
        String projectRoot,
        ExternalSystemUnlinkedProjectAware extension
    ) {
        if (extension.isLinkedProject(project, projectRoot)) {
            expireNotification(project, projectRoot, extension);
        }
        else if (hasBuildFiles(extension, project, projectRoot)) {
            notifyNotification(project, projectRoot, extension);
        }
        else {
            expireNotification(project, projectRoot, extension);
        }
        // The project root can be linked and removed after the isLinkedProject check.
        // The remove listener cannot expire a notification that is not shown yet.
        if (!projectRoots.contains(projectRoot)) {
            expireNotification(project, projectRoot, extension);
        }
    }

    private static void notifyNotification(Project project, String externalProjectPath, ExternalSystemUnlinkedProjectAware extension) {
        UnlinkedProjectNotificationAware.getInstance(project).notificationNotify(
            createProjectId(extension, externalProjectPath),
            () -> CompletableFuture.runAsync(() -> linkAndLoad(project, externalProjectPath, extension))
        );
    }

    /**
     * Links the build and saves what it imported - the project may have no one to save it, such as one of a server.
     */
    private static void linkAndLoad(Project project, String externalProjectPath, ExternalSystemUnlinkedProjectAware extension) {
        CompletableFuture<?> loading = extension.linkAndLoadProjectAsync(project, externalProjectPath);
        project.getInstance(ProjectConfigurationTracker.class).track(loading);
        loading.thenCompose(result -> project.getApplication().saveAllWithProgress(project.getUIAccess()))
            .whenComplete((result, error) -> {
                if (error != null) {
                    LOG.warn(createProjectId(extension, externalProjectPath) + ": the project was not linked", error);
                }
            });
    }

    private static void expireNotification(Project project, String externalProjectPath, ExternalSystemUnlinkedProjectAware extension) {
        UnlinkedProjectNotificationAware.getInstance(project).notificationExpire(createProjectId(extension, externalProjectPath));
    }

    private static void whenProjectRootsChanged(ProjectRoots projectRoots, Disposable parentDisposable, Consumer<Set<String>> action) {
        UnlinkedProjectWatcher listener = new UnlinkedProjectWatcher(projectRoots, changedRoots ->
            // off the thread of the file system changes: what the extensions read may take a while
            CompletableFuture.runAsync(() -> action.accept(changedRoots))
        );
        VirtualFileChangesListener.installAsyncVirtualFileListener(listener, parentDisposable);
    }

    private static final class UnlinkedProjectWatcher implements VirtualFileChangesListener {
        private final ProjectRoots myProjectRoots;
        private final Consumer<Set<String>> myAction;

        private volatile Set<String> myChangedRoots = new HashSet<>();

        private UnlinkedProjectWatcher(ProjectRoots projectRoots, Consumer<Set<String>> action) {
            myProjectRoots = projectRoots;
            myAction = action;
        }

        @Override
        public void init() {
            myChangedRoots = new HashSet<>();
        }

        @Override
        public boolean isRelevant(VirtualFile file, VFileEvent event) {
            return !(event instanceof VFileContentChangeEvent);
        }

        @Override
        public void updateFile(VirtualFile file, VFileEvent event) {
            Path path;
            try {
                path = file.toNioPath();
            }
            catch (UnsupportedOperationException e) {
                return;
            }
            for (String projectRoot : myProjectRoots) {
                Path projectPath = Path.of(projectRoot);
                if (projectPath.startsWith(path)) {
                    myChangedRoots.add(projectRoot);
                }
                else if (!file.isDirectory() && projectPath.equals(path.getParent())) {
                    myChangedRoots.add(projectRoot);
                }
            }
        }

        @Override
        public void apply() {
            Set<String> changedRoots = Set.copyOf(myChangedRoots);
            if (!changedRoots.isEmpty()) {
                myAction.accept(changedRoots);
            }
        }
    }

    private static ExternalSystemProjectId createProjectId(ExternalSystemUnlinkedProjectAware extension, String externalProjectPath) {
        return new ExternalSystemProjectId(extension.getSystemId(), externalProjectPath);
    }

    private static boolean hasBuildFiles(ExternalSystemUnlinkedProjectAware extension, Project project, String externalProjectPath) {
        return ReadAction.compute(() -> {
            VirtualFile projectRoot = LocalFileSystem.getInstance().findFileByPath(externalProjectPath);
            if (projectRoot == null) {
                return false;
            }
            for (VirtualFile child : projectRoot.getChildren()) {
                if (extension.isBuildFile(project, child)) {
                    return true;
                }
            }
            return false;
        });
    }

    private static final class ProjectRoots implements Iterable<String> {
        private final List<String> myProjectRoots = new CopyOnWriteArrayList<>();
        private final DisposableList<Consumer<String>> myAddListeners = DisposableList.create();
        private final DisposableList<Consumer<String>> myRemoveListeners = DisposableList.create();

        @Override
        public Iterator<String> iterator() {
            return myProjectRoots.iterator();
        }

        boolean contains(String projectRoot) {
            return myProjectRoots.contains(projectRoot);
        }

        void addProjectRoot(String projectRoot) {
            myProjectRoots.add(projectRoot);
            myAddListeners.forEach(listener -> listener.accept(projectRoot));
        }

        void removeProjectRoot(String projectRoot) {
            myProjectRoots.remove(projectRoot);
            myRemoveListeners.forEach(listener -> listener.accept(projectRoot));
        }

        void whenProjectRootAdded(Disposable parentDisposable, Consumer<String> action) {
            myAddListeners.add(action, parentDisposable);
        }

        void whenProjectRootRemoved(Disposable parentDisposable, Consumer<String> action) {
            myRemoveListeners.add(action, parentDisposable);
        }

        void withProjectRoot(Disposable parentDisposable, Consumer<String> action) {
            for (String projectRoot : myProjectRoots) {
                action.accept(projectRoot);
            }
            whenProjectRootAdded(parentDisposable, action);
        }
    }
}
