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
import consulo.language.editor.refactoring.changeSignature.CallerChooserBase;
import consulo.language.editor.refactoring.changeSignature.MethodNodeBase;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.psi.SandClass;
import org.jspecify.annotations.Nullable;

import java.util.Set;
import java.util.function.Consumer;

/**
 * @author VISTALL
 * @since 2026-12-22
 */
public class SandCallerChooser extends CallerChooserBase<SandClass> {
    public SandCallerChooser(
        SandClass method,
        Project project,
        LocalizeValue title,
        @Nullable MethodNodeBase<SandClass> previousRoot,
        Consumer<Set<SandClass>> callback
    ) {
        super(method, project, title, previousRoot, "dummy.sand", callback);
    }

    @Override
    protected MethodNodeBase<SandClass> createTreeNode(@Nullable SandClass method, Set<SandClass> called) {
        return new SandMethodNode(method, called, myProject);
    }

    @Override
    @RequiredReadAction
    protected SandClass[] findDeepestSuperMethods(SandClass method) {
        return new SandClass[0];
    }
}
