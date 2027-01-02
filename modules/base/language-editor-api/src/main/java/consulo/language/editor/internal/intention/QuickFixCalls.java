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
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.project.Project;

/**
 * What {@link QuickFix} itself does not know, a fix answers it if it is {@link LocalQuickFix}.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
final class QuickFixCalls {
    private QuickFixCalls() {
    }

    @RequiredReadAction
    static boolean isAvailable(QuickFix<? super ProblemDescriptor> fix, ProblemDescriptor descriptor) {
        return !(fix instanceof LocalQuickFix localFix) || localFix.isAvailable(descriptor);
    }

    /**
     * @return {@link IntentionPreviewInfo#FALLBACK_DIFF} if the fix has something from the file, so it can not be applied to the copy
     */
    @RequiredReadAction
    static IntentionPreviewInfo generatePreview(QuickFix<? super ProblemDescriptor> fix, Project project, ProblemDescriptor descriptor) {
        return fix instanceof LocalQuickFix localFix ? localFix.generatePreview(project, descriptor) : IntentionPreviewInfo.EMPTY;
    }
}
