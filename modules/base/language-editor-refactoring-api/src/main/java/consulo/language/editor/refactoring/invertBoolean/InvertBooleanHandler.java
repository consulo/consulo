/*
 * Copyright 2000-2026 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.invertBoolean;

import consulo.codeEditor.Editor;
import consulo.codeEditor.ScrollType;
import consulo.dataContext.DataContext;
import consulo.language.editor.refactoring.action.RefactoringActionHandler;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.PsiElementRenameHandler;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

public final class InvertBooleanHandler implements RefactoringActionHandler {
    public static final String INVERT_BOOLEAN_HELP_ID = "refactoring.invertBoolean";

    private static final Logger LOG = Logger.getInstance(InvertBooleanHandler.class);

    @Override
    @RequiredUIAccess
    public void invoke(Project project, Editor editor, PsiFile file, DataContext dataContext) {
        editor.getScrollingModel().scrollToCaret(ScrollType.MAKE_VISIBLE);
        PsiElement element = dataContext.getData(PsiElement.KEY);
        if (element == null) {
            element = file.findElementAt(editor.getCaretModel().getOffset());
        }
        invoke(project, editor, element);
    }

    @Override
    @RequiredUIAccess
    public void invoke(Project project, PsiElement[] elements, DataContext dataContext) {
        LOG.assertTrue(elements.length == 1);
        invoke(project, null, elements[0]);
    }

    @RequiredUIAccess
    private static void invoke(Project project, @Nullable Editor editor, @Nullable PsiElement element) {
        InvertBooleanDelegate delegate = element == null ? null : InvertBooleanDelegate.findInvertBooleanDelegate(element);
        if (delegate == null) {
            CommonRefactoringUtil.showErrorHint(
                project,
                editor,
                RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.errorWrongCaretPositionMethodOrVariableName()),
                getRefactoringName(),
                INVERT_BOOLEAN_HELP_ID
            );
            return;
        }

        delegate.adjustElementAsync(element, project, editor).whenComplete((namedElement, error) -> {
            if (error != null) {
                LOG.error(error);
                return;
            }
            if (namedElement != null && PsiElementRenameHandler.canRename(project, editor, namedElement)) {
                new InvertBooleanDialog(namedElement).showAsync();
            }
        });
    }

    public static LocalizeValue getRefactoringName() {
        return RefactoringLocalize.invertBooleanTitle();
    }
}
