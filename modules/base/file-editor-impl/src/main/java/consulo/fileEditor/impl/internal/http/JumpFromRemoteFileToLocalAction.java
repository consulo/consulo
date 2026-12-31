/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package consulo.fileEditor.impl.internal.http;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ReadAction;
import consulo.fileEditor.impl.internal.OpenFileDescriptorImpl;
import consulo.fileEditor.localize.FileEditorLocalize;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.search.FilenameIndex;
import consulo.localize.LocalizeValue;
import consulo.navigation.NavigationRunner;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.MessageBoxes;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFilePresentation;
import consulo.virtualFileSystem.http.HttpVirtualFile;
import consulo.virtualFileSystem.http.RemoteFileState;

import java.util.Collection;
import java.util.List;

/**
 * @author nik
 */
class JumpFromRemoteFileToLocalAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    private final HttpVirtualFile myFile;
    private final Project myProject;

    JumpFromRemoteFileToLocalAction(HttpVirtualFile file, Project project) {
        super(FileEditorLocalize.remoteFileFindLocalActionText(), LocalizeValue.empty(), PlatformIconGroup.generalAutoscrolltosource());
        myFile = file;
        myProject = project;
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabled(myFile.getFileInfo().getState() == RemoteFileState.DOWNLOADED);
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        ReadAction.nonBlocking(() -> findLocalFiles(myProject, myFile.getUrl(), myFile.getName()))
            .expireWith(myProject)
            .submitDefault()
            .onSuccess(files -> myProject.getUIAccess().give(() -> navigate(files, e)));
    }

    @RequiredUIAccess
    private void navigate(Collection<VirtualFile> files, AnActionEvent e) {
        if (files.isEmpty()) {
            MessageBoxes.okError(FileEditorLocalize.remoteFileCannotFindLocalMessage(myFile.getUrl())).showAsync(myProject);
            return;
        }

        if (files.size() == 1) {
            navigateToFile(myProject, files.iterator().next());
            return;
        }

        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        for (VirtualFile file : files) {
            group.add(new NavigateAction(myProject, file));
        }
        JBPopupFactory.getInstance().createActionGroupPopup(
            FileEditorLocalize.remoteFileSelectTargetPopupTitle().get(),
            group.build(),
            e.getDataContext(),
            JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
            true
        ).showUnderneathOf(e);
    }

    @RequiredReadAction
    private static Collection<VirtualFile> findLocalFiles(Project project, String url, String fileName) {
        VirtualFile file = project.getApplication().getExtensionPoint(LocalFileFinder.class)
            .computeSafeIfAny(finder -> finder.findLocalFile(url, project));
        if (file != null) {
            return List.of(file);
        }
        return FilenameIndex.getVirtualFilesByName(project, fileName, GlobalSearchScope.allScope(project));
    }

    @RequiredUIAccess
    private static void navigateToFile(Project project, VirtualFile file) {
        NavigationRunner.navigate(project, new OpenFileDescriptorImpl(project, file), true);
    }

    private static class NavigateAction extends DumbAwareAction {
        private final Project myProject;
        private final VirtualFile myFile;

        private NavigateAction(Project project, VirtualFile file) {
            super(LocalizeValue.of(file.getPresentableUrl()), LocalizeValue.empty(), VirtualFilePresentation.getIcon(file));
            myProject = project;
            myFile = file;
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            navigateToFile(myProject, myFile);
        }
    }
}
