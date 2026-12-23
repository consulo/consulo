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

import consulo.annotation.component.ActionImpl;
import consulo.codeEditor.Editor;
import consulo.dataContext.DataContext;
import consulo.language.Language;
import consulo.language.editor.refactoring.action.BaseRefactoringAction;
import consulo.language.editor.refactoring.action.RefactoringActionHandler;
import consulo.language.editor.refactoring.invertBoolean.InvertBooleanDelegate;
import consulo.language.editor.refactoring.invertBoolean.InvertBooleanHandler;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.platform.base.localize.ActionLocalize;

@ActionImpl(id = "InvertBoolean")
public final class InvertBooleanAction extends BaseRefactoringAction {
    public InvertBooleanAction() {
        super(ActionLocalize.actionInvertbooleanText(), ActionLocalize.actionInvertbooleanDescription());
    }

    @Override
    protected boolean isAvailableInEditorOnly() {
        return false;
    }

    @Override
    protected boolean isEnabledOnElements(PsiElement[] elements) {
        if (elements.length == 1 && elements[0] != null) {
            InvertBooleanDelegate delegate = InvertBooleanDelegate.forLanguage(elements[0].getLanguage());
            return delegate != null && delegate.isVisibleOnElement(elements[0]);
        }
        return false;
    }

    @Override
    protected boolean isAvailableOnElementInEditorAndFile(PsiElement element, Editor editor, PsiFile file, DataContext context) {
        InvertBooleanDelegate delegate = InvertBooleanDelegate.forLanguage(element.getLanguage());
        return delegate != null && delegate.isAvailableOnElement(element);
    }

    @Override
    protected boolean isAvailableForLanguage(Language language) {
        return InvertBooleanDelegate.forLanguage(language) != null;
    }

    @Override
    protected RefactoringActionHandler getHandler(DataContext dataContext) {
        return new InvertBooleanHandler();
    }
}
