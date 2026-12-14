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
package consulo.ide.impl.idea.ide.favoritesTreeView;

import consulo.navigation.NavigateOptions;
import consulo.navigation.Navigatable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.ui.view.ProjectViewNodeWithChildrenList;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.tree.PresentationData;
import consulo.project.ui.view.tree.ViewSettings;
import consulo.fileEditor.impl.internal.OpenFileDescriptorImpl;
import consulo.project.Project;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;

import java.io.File;

/**
 * @author Irina.Chernushina
 * @since 2012-06-08
 */
public class FileGroupingProjectNode extends ProjectViewNodeWithChildrenList<File> {
    private VirtualFile myVirtualFile;

    public FileGroupingProjectNode(Project project, File file, ViewSettings viewSettings) {
        super(project, file, viewSettings);
        LocalFileSystem lfs = LocalFileSystem.getInstance();
        myVirtualFile = lfs.findFileByIoFile(file);
        if (myVirtualFile == null) {
            myVirtualFile = lfs.refreshAndFindFileByIoFile(file);
        }
    }

    @Override
    public boolean contains(VirtualFile file) {
        return file.equals(myVirtualFile);
    }

    @Override
    protected void update(PresentationData presentation) {
        if (myVirtualFile != null && myVirtualFile.isDirectory()) {
            presentation.setIcon(PlatformIconGroup.nodesTreeclosed());
        }
        else if (myVirtualFile != null) {
            presentation.setIcon(myVirtualFile.getFileType().getIcon());
        }
        else {
            presentation.setIcon(PlatformIconGroup.filetypesUnknown());
        }
        presentation.setPresentableText(getValue().getName());
    }

    @Override
    public VirtualFile getVirtualFile() {
        return myVirtualFile;
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.navigationTo(request -> {
            if (myVirtualFile != null) {
                return new OpenFileDescriptorImpl(myProject, myVirtualFile);
            }
            return null;
        });
    }

    // todo possibly we need file
    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        return NavigateOptions.of(myVirtualFile != null && myVirtualFile.isValid(), myVirtualFile != null && myVirtualFile.isValid());
    }

}
