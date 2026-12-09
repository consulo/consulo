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
package consulo.lsp.server.impl.internal;

import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.application.concurrent.coroutine.WriteLock;
import consulo.logging.Logger;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspProjectListener;
import consulo.lsp.server.impl.internal.document.LspFileWatcher;
import consulo.module.ModifiableModuleModel;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.layer.ModifiableRootModel;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.project.ProjectOpenContext;
import consulo.ui.UIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Opens a project for every folder of the workspace of the client. A folder that has no module yet gets one whose
 * content root is the folder, so its files belong to the project.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspWorkspaceManager {
    private static final Logger LOG = Logger.getInstance(LspWorkspaceManager.class);

    private final Application myApplication;
    private final UIAccess myUIAccess;
    private final LspFileWatcher myFileWatcher;

    public LspWorkspaceManager(Application application, UIAccess uiAccess, LspFileWatcher fileWatcher) {
        myApplication = application;
        myUIAccess = uiAccess;
        myFileWatcher = fileWatcher;
    }

    public CompletableFuture<?> open(Collection<String> folderUris) {
        List<CompletableFuture<?>> futures = new ArrayList<>(folderUris.size());
        for (String folderUri : folderUris) {
            futures.add(open(folderUri));
        }
        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));
    }

    private CompletableFuture<?> open(String folderUri) {
        Path path;
        try {
            path = Path.of(URI.create(folderUri));
        }
        catch (RuntimeException e) {
            LOG.warn("Not a local folder: " + folderUri);
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }

        // the client watches the folders of its workspace
        myFileWatcher.addWorkspaceFolder(path);

        for (Project project : myApplication.getInstance(ProjectManager.class).getOpenProjects()) {
            String basePath = project.getBasePath();
            // a folder inside of an open project is a part of it: a client may tell the directory it happens to be in
            if (basePath != null && path.startsWith(Path.of(basePath))) {
                return CompletableFuture.completedFuture(Boolean.TRUE);
            }
        }

        return myApplication.getInstance(ProjectManager.class)
            .openProjectAsync(path, myUIAccess, openContext())
            .thenCompose(project -> ensureModule(project, path).thenApply(created -> {
                myApplication.getExtensionPoint(LspProjectListener.class).forEachExtensionSafe(listener -> listener.projectOpened(project));
                return created;
            }))
            .exceptionally(error -> {
                LOG.error("Failed to open " + folderUri, error);
                return Boolean.FALSE;
            });
    }

    /**
     * The client cannot answer what an opening asks, and every folder of its workspace is a project of its own, kept
     * open beside the others. A folder of a build system is imported the way the import starts out.
     */
    private static ProjectOpenContext openContext() {
        ProjectOpenContext context = new ProjectOpenContext();
        context.putUserData(ProjectOpenContext.NON_INTERACTIVE, Boolean.TRUE);
        context.putUserData(ProjectOpenContext.FORCE_OPEN_IN_NEW_FRAME, Boolean.TRUE);
        return context;
    }

    private static CompletableFuture<Boolean> ensureModule(Project project, Path path) {
        return LspActions.run(project, Coroutine.first(WriteLock.<Object, Boolean>apply(ignored -> createModuleIfNone(project, path))));
    }

    @RequiredWriteAction
    private static Boolean createModuleIfNone(Project project, Path path) {
        ModuleManager moduleManager = ModuleManager.getInstance(project);
        if (moduleManager.getModules().length > 0) {
            return Boolean.TRUE;
        }

        VirtualFile root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path);
        if (root == null) {
            return Boolean.FALSE;
        }

        ModifiableModuleModel moduleModel = moduleManager.getModifiableModel();
        Module module = moduleModel.newModule(root.getName(), path.toString());
        moduleModel.commit();

        ModifiableRootModel rootModel = ModuleRootManager.getInstance(module).getModifiableModel();
        rootModel.addContentEntry(root);
        rootModel.commit();
        return Boolean.TRUE;
    }
}
