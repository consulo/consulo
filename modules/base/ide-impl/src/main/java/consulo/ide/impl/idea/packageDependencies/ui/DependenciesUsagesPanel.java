/*
 * Copyright 2000-2016 JetBrains s.r.o.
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

package consulo.ide.impl.idea.packageDependencies.ui;

import consulo.ide.impl.idea.packageDependencies.DependenciesBuilder;
import consulo.ide.impl.idea.packageDependencies.FindDependencyUtil;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;

import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

public class DependenciesUsagesPanel extends UsagesPanel {
    private final List<DependenciesBuilder> myBuilders;

    @RequiredUIAccess
    public DependenciesUsagesPanel(Project project, List<DependenciesBuilder> builders) {
        super(project);
        myBuilders = builders;
        setToInitialPosition();
    }

    @Override
    public String getInitialPositionText() {
        return myBuilders.get(0).getInitialUsagesPosition();
    }

    @Override
    public String getCodeUsagesString() {
        return myBuilders.get(0).getRootNodeNameInUsageView();
    }

    /**
     * @param searchIn  the files selected at the left, asked in background
     * @param searchFor the files selected at the right, asked in background
     */
    @RequiredUIAccess
    public void findUsages(Supplier<Set<PsiFile>> searchIn, Supplier<Set<PsiFile>> searchFor) {
        List<DependenciesBuilder> builders = List.copyOf(myBuilders);
        searchUsages(() -> {
            Set<PsiFile> in = searchIn.get();
            Set<PsiFile> forFiles = searchFor.get();
            return builders.get(0).isBackward()
                ? new FoundUsages(PsiUtilCore.toPsiElementArray(in), FindDependencyUtil.findBackwardDependencies(builders, forFiles, in))
                : new FoundUsages(PsiUtilCore.toPsiElementArray(forFiles), FindDependencyUtil.findDependencies(builders, in, forFiles));
        });
    }
}
