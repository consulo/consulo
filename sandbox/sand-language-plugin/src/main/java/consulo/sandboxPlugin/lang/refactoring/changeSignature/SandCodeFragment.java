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
package consulo.sandboxPlugin.lang.refactoring.changeSignature;

import consulo.language.file.FileViewProvider;
import consulo.language.file.light.LightVirtualFile;
import consulo.language.impl.file.SingleRootFileViewProvider;
import consulo.language.psi.PsiCodeFragment;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.SandFileType;
import consulo.sandboxPlugin.lang.psi.SandFile;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2026-12-22
 */
public class SandCodeFragment extends SandFile implements PsiCodeFragment {
    private @Nullable GlobalSearchScope myResolveScope;

    public SandCodeFragment(FileViewProvider viewProvider) {
        super(viewProvider);
    }

    public static SandCodeFragment create(Project project, String text) {
        LightVirtualFile file = new LightVirtualFile("fragment.sand", SandFileType.INSTANCE, text);
        SingleRootFileViewProvider viewProvider = new SingleRootFileViewProvider(PsiManager.getInstance(project), file, true) {
            @Override
            protected @Nullable PsiFile createFile(Project project, VirtualFile file, FileType fileType) {
                return new SandCodeFragment(this);
            }
        };
        return (SandCodeFragment) viewProvider.getPsi(viewProvider.getBaseLanguage());
    }

    @Override
    public boolean isPhysical() {
        return true;
    }

    @Override
    public void forceResolveScope(GlobalSearchScope scope) {
        myResolveScope = scope;
    }

    @Override
    public @Nullable GlobalSearchScope getForcedResolveScope() {
        return myResolveScope;
    }
}
