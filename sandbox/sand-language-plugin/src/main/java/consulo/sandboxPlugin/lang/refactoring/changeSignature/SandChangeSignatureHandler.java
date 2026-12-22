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
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.codeEditor.Editor;
import consulo.dataContext.DataContext;
import consulo.language.editor.refactoring.changeSignature.ChangeSignatureHandler;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.psi.SandClass;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * @author VISTALL
 * @since 2026-12-22
 */
public class SandChangeSignatureHandler implements ChangeSignatureHandler {
    @Override
    @RequiredReadAction
    public @Nullable PsiElement findTargetMember(PsiFile file, Editor editor) {
        PsiElement element = file.findElementAt(editor.getCaretModel().getOffset());
        return element == null ? null : findTargetMember(element);
    }

    @Override
    @RequiredReadAction
    public @Nullable PsiElement findTargetMember(PsiElement element) {
        return element instanceof SandClass ? element : PsiTreeUtil.getParentOfType(element, SandClass.class);
    }

    @Override
    @RequiredUIAccess
    public void invoke(Project project, Editor editor, PsiFile file, DataContext dataContext) {
        int offset = editor.getCaretModel().getOffset();
        show(project, () -> {
            PsiElement element = file.findElementAt(offset);
            return element == null ? null : findTargetMember(element);
        });
    }

    @Override
    @RequiredUIAccess
    public void invoke(Project project, PsiElement[] elements, @Nullable DataContext dataContext) {
        if (elements.length == 1) {
            show(project, () -> findTargetMember(elements[0]));
        }
    }

    @RequiredUIAccess
    private void show(Project project, Supplier<@Nullable PsiElement> target) {
        CoroutineScope.launchAsync(
            project.coroutineContext(),
            () -> Coroutine
                .first(ReadLock.<Object, @Nullable SandMethodDescriptor>apply(ignored ->
                    target.get() instanceof SandClass sandClass ? new SandMethodDescriptor(sandClass) : null))
                .then(UIAction.<@Nullable SandMethodDescriptor, Object>apply(descriptor -> {
                    if (descriptor != null) {
                        new SandChangeSignatureDialog(project, descriptor).showAsync();
                    }
                    return descriptor;
                }))
        );
    }

    @Override
    public @Nullable String getTargetNotFoundMessage() {
        return "Caret should be positioned at the name of the class to be refactored";
    }
}
