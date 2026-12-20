/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.versionControlSystem.root;

import consulo.application.Application;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ui.notification.NotificationService;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.ProjectLevelVcsManager;
import consulo.versionControlSystem.VcsDirectoryMapping;
import consulo.versionControlSystem.VcsNotifier;
import consulo.versionControlSystem.internal.VcsMappingResolver;
import consulo.versionControlSystem.internal.VcsRootErrorsFinder;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

public abstract class VcsIntegrationEnabler<VcsT extends AbstractVcs> {
    protected final Project myProject;
    protected final VcsT myVcs;

    protected VcsIntegrationEnabler(VcsT vcs) {
        myProject = vcs.getProject();
        myVcs = vcs;
    }

    public void enable(Collection<VcsRoot> vcsRoots) {
        Collection<VcsRoot> vcsFilterRoots = ContainerUtil.filter(vcsRoots, root -> {
            AbstractVcs vcs = root.getVcs();
            return vcs != null && vcs.getName().equals(myVcs.getName());
        });
        Collection<VirtualFile> roots = VcsRootErrorsFinder.vcsRootsToVirtualFiles(vcsFilterRoots);
        VirtualFile projectDir = myProject.getBaseDir();
        assert projectDir != null : "Base dir is unexpectedly null for project: " + myProject;

        if (vcsFilterRoots.isEmpty()) {
            boolean succeeded = initOrNotifyError(projectDir);
            if (succeeded) {
                addVcsRoots(Collections.singleton(projectDir));
            }
        }
        else {
            assert !roots.isEmpty();
            if (roots.size() > 1 || isProjectBelowVcs(roots)) {
                notifyAddedRoots(roots);
            }
            addVcsRoots(roots);
        }
    }

    private boolean isProjectBelowVcs(Collection<VirtualFile> vcsRoots) {
        //check if there are vcs roots strictly above the project dir
        VirtualFile baseDir = myProject.getBaseDir();
        for (VirtualFile root : vcsRoots) {
            if (VirtualFileUtil.isAncestor(root, baseDir, true)) {
                return true;
            }
        }
        return false;
    }

    public static String joinRootsPaths(Collection<VirtualFile> roots) {
        return StringUtil.join(roots, VirtualFile::getPresentableUrl, ", ");
    }

    protected abstract boolean initOrNotifyError(VirtualFile projectDir);

    protected void notifyAddedRoots(Collection<VirtualFile> roots) {
        NotificationService.getInstance()
            .newSuccess(VcsNotifier.NOTIFICATION_GROUP_ID)
            .content(LocalizeValue.localizeTODO(String.format(
                "Added %s %s: %s",
                myVcs.getName(),
                StringUtil.pluralize("root", roots.size()),
                joinRootsPaths(roots)
            )))
            .notify(myProject);
    }

    private void addVcsRoots(Collection<VirtualFile> roots) {
        ProjectLevelVcsManager vcsManager = ProjectLevelVcsManager.getInstance(myProject);
        List<VirtualFile> currentVcsRoots = Arrays.asList(vcsManager.getRootsUnderVcs(myVcs));

        List<VcsDirectoryMapping> mappings = new ArrayList<>(vcsManager.getDirectoryMappings(myVcs));

        for (VirtualFile root : roots) {
            if (!currentVcsRoots.contains(root)) {
                mappings.add(new VcsDirectoryMapping(VcsMappingResolver.toMappingPath(root), myVcs.getName()));
            }
        }
        vcsManager.setDirectoryMappings(mappings);
    }

    @SuppressWarnings("RequiredXAction")
    protected static void refreshVcsDir(VirtualFile projectDir, String vcsDirName) {
        Application application = Application.get();
        Runnable refresh = () -> application.runWriteAction(
            () -> projectDir.getFileSystem().refreshAndFindFileByPath(projectDir.getPath() + "/" + vcsDirName)
        );
        if (application.isDispatchThread()) {
            refresh.run();
        }
        else {
            application.invokeAndWait(refresh);
        }
    }
}
