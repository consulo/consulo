// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.externalSystem.autolink;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.externalSystem.model.ProjectSystemId;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Allows showing and hiding notification about unlinked projects with {@link #getSystemId()}.
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface ExternalSystemUnlinkedProjectAware {
    ProjectSystemId getSystemId();

    default String[] buildFileExtensions() {
        return new String[0];
    }

    boolean isBuildFile(Project project, VirtualFile buildFile);

    boolean isLinkedProject(Project project, String externalProjectPath);

    default Set<String> getLinkedProjectsPaths(Project project) {
        throw new UnsupportedOperationException();
    }

    /**
     * @return completes once the project is linked and loaded
     */
    CompletableFuture<?> linkAndLoadProjectAsync(Project project, String externalProjectPath);

    /**
     * @return completes once the project is unlinked
     */
    CompletableFuture<?> unlinkProject(Project project, String externalProjectPath);

    void subscribe(Project project, ExternalSystemProjectLinkListener listener, Disposable parentDisposable);

    static @Nullable ExternalSystemUnlinkedProjectAware getInstance(ProjectSystemId systemId) {
        return Application.get().getExtensionPoint(ExternalSystemUnlinkedProjectAware.class)
            .findFirstSafe(it -> it.getSystemId().equals(systemId));
    }

    /**
     * @return completes once every other system which had the project linked has it unlinked
     */
    static CompletableFuture<?> unlinkOtherLinkedProjects(Project project, String externalProjectPath, ProjectSystemId systemId) {
        List<CompletableFuture<?>> unlinked = new ArrayList<>();
        Application.get().getExtensionPoint(ExternalSystemUnlinkedProjectAware.class).forEachExtensionSafe(extension -> {
            if (!extension.getSystemId().equals(systemId) && extension.isLinkedProject(project, externalProjectPath)) {
                Logger.getInstance(ExternalSystemUnlinkedProjectAware.class).info("Unlinking " + systemId + " project " + externalProjectPath);
                unlinked.add(extension.unlinkProject(project, externalProjectPath));
            }
        });
        return CompletableFuture.allOf(unlinked.toArray(CompletableFuture[]::new));
    }
}
