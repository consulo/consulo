/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

package consulo.ide.impl.idea.codeInsight.daemon.impl;

import consulo.annotation.component.ExtensionImpl;
import consulo.language.editor.HectorComponentPanel;
import consulo.language.editor.HectorComponentPanelsProvider;
import consulo.language.psi.PsiFile;
import consulo.language.psi.include.FileIncludeManager;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import org.jspecify.annotations.Nullable;

/**
 * @author mike
 */
@ExtensionImpl
public class FileIncludeContextHectorProvider implements HectorComponentPanelsProvider {
    private final Project myProject;
    private final Provider<FileIncludeManager> myIncludeManager;
    private final Provider<ProjectRootManager> myProjectRootManager;

    @Inject
    public FileIncludeContextHectorProvider(
        Project project,
        Provider<FileIncludeManager> includeManager,
        Provider<ProjectRootManager> projectRootManager
    ) {
        myProject = project;
        myIncludeManager = includeManager;
        myProjectRootManager = projectRootManager;
    }

    @Override
    public @Nullable HectorComponentPanel createConfigurable(PsiFile file) {
        VirtualFile virtualFile = file.getVirtualFile();
        if (virtualFile == null) {
            return null;
        }
        // the indexes are not read here, this is the UI thread: the panel hides itself when the file is not included anywhere
        return new FileIncludeContextHectorPanel(
            myProject,
            virtualFile,
            myIncludeManager.get(),
            myProjectRootManager.get().getFileIndex()
        );
    }
}
