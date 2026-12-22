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

import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.refactoring.changeSignature.MethodNodeBase;
import consulo.language.psi.PsiReference;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.psi.SandClass;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The callers of a sand class are the classes extending it.
 *
 * @author VISTALL
 * @since 2026-12-22
 */
public class SandMethodNode extends MethodNodeBase<SandClass> {
    public SandMethodNode(@Nullable SandClass method, Set<SandClass> called, Project project) {
        super(method, called, project);
    }

    @Override
    protected MethodNodeBase<SandClass> createNode(SandClass caller, HashSet<SandClass> called) {
        return new SandMethodNode(caller, called, myProject);
    }

    @Override
    @RequiredReadAction
    protected List<SandClass> computeCallers() {
        SandClass method = myMethod;
        if (method == null) {
            return List.of();
        }

        List<SandClass> callers = new ArrayList<>();
        for (PsiReference reference : ReferencesSearch.search(method).findAll()) {
            SandClass caller = PsiTreeUtil.getParentOfType(reference.getElement(), SandClass.class);
            if (caller != null && !myCalled.contains(caller) && !callers.contains(caller)) {
                callers.add(caller);
            }
        }
        return callers;
    }

    @Override
    @RequiredReadAction
    protected void customizeRendererText(TextItemPresentation presentation) {
        SandClass method = myMethod;
        if (method == null) {
            return;
        }
        String name = method.getName();
        presentation.append(name == null ? "<anonymous>" : name);
        presentation.append(" (" + method.getContainingFile().getName() + ")", TextAttribute.GRAYED);
    }
}
