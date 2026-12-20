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
package consulo.sandboxPlugin.ide;

import consulo.annotation.component.ExtensionImpl;
import consulo.language.editor.QualifiedNameProvider;
import consulo.language.psi.PsiElement;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.psi.SandClass;
import consulo.sandboxPlugin.lang.psi.stub.SandClassSearch;
import org.jspecify.annotations.Nullable;

import java.util.Collection;

/**
 * Sand has no packages - the qualified name of a class is its name.
 *
 * @author VISTALL
 * @since 2026-12-21
 */
@ExtensionImpl
public class SandQualifiedNameProvider implements QualifiedNameProvider {
    @Override
    public @Nullable PsiElement adjustElementToCopy(PsiElement element) {
        return element instanceof SandClass ? element : null;
    }

    @Override
    public @Nullable String getQualifiedName(PsiElement element) {
        return element instanceof SandClass sandClass ? sandClass.getName() : null;
    }

    @Override
    public @Nullable PsiElement qualifiedNameToElement(String fqn, Project project) {
        Collection<SandClass> classes = SandClassSearch.allVariants(project, fqn);
        return classes.isEmpty() ? null : classes.iterator().next();
    }
}
