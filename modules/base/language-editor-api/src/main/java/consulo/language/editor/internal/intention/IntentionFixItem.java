/*
 * Copyright 2013-2027 consulo.io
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
package consulo.language.editor.internal.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * A fix which is registered for no element: an option of another fix, or a fix of a highlighting without an element. Its place is the caret.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public record IntentionFixItem(QuickFix<? super ProblemDescriptor> fix) implements IntentionItem {
    @Override
    public QuickFix<? super ProblemDescriptor> getFix() {
        return fix;
    }

    @Override
    @RequiredReadAction
    public boolean isAvailable(Project project, @Nullable Editor editor, PsiFile file) {
        return QuickFixCalls.isAvailable(fix, new IntentionProblemDescriptor(fix, file, editor));
    }

    @Override
    public void invoke(Project project, @Nullable Editor editor, PsiFile file) {
        fix.applyFix(project, new IntentionProblemDescriptor(fix, file, editor));
    }

    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile file) {
        IntentionPreviewInfo info = QuickFixCalls.generatePreview(fix, project, new IntentionProblemDescriptor(fix, file, editor));
        return info == IntentionPreviewInfo.FALLBACK_DIFF ? IntentionPreviewInfo.EMPTY : info;
    }

    @Override
    public String toString() {
        return fix.getClass().getName() + ": " + getText();
    }
}
