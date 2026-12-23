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
package consulo.language.editor.refactoring.impl.internal.action;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ActionImpl;
import consulo.codeEditor.Editor;
import consulo.dataContext.DataContext;
import consulo.language.Language;
import consulo.language.editor.refactoring.action.BaseRefactoringAction;
import consulo.language.editor.refactoring.action.RefactoringActionHandler;
import consulo.language.editor.refactoring.introduceParameterObject.IntroduceParameterObjectDelegate;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.platform.base.localize.ActionLocalize;
import org.jspecify.annotations.Nullable;

@ActionImpl(id = "IntroduceParameterObject")
public final class IntroduceParameterObjectAction extends BaseRefactoringAction {
    public IntroduceParameterObjectAction() {
        super(ActionLocalize.actionIntroduceparameterobjectText(), ActionLocalize.actionIntroduceparameterobjectDescription());
        setInjectedContext(true);
    }

    @Override
    protected boolean isAvailableInEditorOnly() {
        return false;
    }

    @Override
    protected boolean isEnabledOnElements(PsiElement[] elements) {
        if (elements.length == 1) {
            IntroduceParameterObjectDelegate<?, ?, ?> delegate = IntroduceParameterObjectDelegate.findDelegate(elements[0]);
            return delegate != null && delegate.isEnabledOn(elements[0]);
        }
        return false;
    }

    @Override
    @RequiredReadAction
    protected @Nullable RefactoringActionHandler getHandler(DataContext context) {
        Editor editor = context.getData(Editor.KEY);
        PsiFile file = context.getData(PsiFile.KEY);
        if (editor == null || file == null) {
            return null;
        }
        PsiElement element = getElementAtCaret(editor, file);
        if (element == null) {
            return null;
        }
        IntroduceParameterObjectDelegate<?, ?, ?> delegate = IntroduceParameterObjectDelegate.findDelegate(element);
        return delegate != null ? delegate.getHandler(element) : null;
    }

    @Override
    protected boolean isAvailableForLanguage(Language language) {
        return IntroduceParameterObjectDelegate.forLanguage(language) != null;
    }
}
