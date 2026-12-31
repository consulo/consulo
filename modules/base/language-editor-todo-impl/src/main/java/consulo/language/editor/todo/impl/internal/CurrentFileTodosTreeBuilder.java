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

package consulo.language.editor.todo.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * @author Vladimir Kondratyev
 */
public class CurrentFileTodosTreeBuilder extends TodoTreeBuilder {
    public CurrentFileTodosTreeBuilder(Project project) {
        super(project);
    }

    @Override
    protected TodoTreeStructure createTreeStructure() {
        return new CurrentFileTodosTreeStructure(myProject);
    }

    @RequiredReadAction
    @Override
    protected void collectFiles(Consumer<? super VirtualFile> collector) {
        CurrentFileTodosTreeStructure treeStructure = (CurrentFileTodosTreeStructure) getTodoTreeStructure();
        VirtualFile file = treeStructure.getFile();
        PsiFile psiFile = file == null || !file.isValid() ? null : PsiManager.getInstance(myProject).findFile(file);
        if (psiFile != null && treeStructure.accept(psiFile)) {
            collector.accept(file);
        }
    }

    /**
     * @see CurrentFileTodosTreeStructure#setFile
     */
    public void setFile(@Nullable VirtualFile file) {
        ((CurrentFileTodosTreeStructure) getTodoTreeStructure()).setFile(file);
        rebuildCache();
    }
}
