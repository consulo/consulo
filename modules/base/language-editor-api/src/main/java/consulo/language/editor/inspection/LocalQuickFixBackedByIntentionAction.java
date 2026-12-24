// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.language.editor.inspection;

import consulo.annotation.access.RequiredReadAction;
import consulo.component.util.Iconable;
import consulo.language.editor.intention.IntentionAction;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * A simple adapter of {@link IntentionAction} to {@link LocalQuickFix}.
 */
public class LocalQuickFixBackedByIntentionAction implements LocalQuickFix, Iconable {
    private final IntentionAction myAction;

    public LocalQuickFixBackedByIntentionAction(IntentionAction action) {
        myAction = action;
    }

    @Override
    public LocalizeValue getName() {
        return myAction.getText();
    }

    @Override
    @RequiredReadAction
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        myAction.invoke(project, null, getPsiFile(descriptor));
    }

    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
        PsiFile psiFile = getPsiFile(previewDescriptor);
        if (psiFile == null || !IntentionPreviewUtils.isPreviewElement(psiFile)) {
            // the action must never be applied to the original file
            return IntentionPreviewInfo.EMPTY;
        }
        return myAction.generatePreview(project, Objects.requireNonNull(IntentionPreviewUtils.getPreviewEditor()), psiFile);
    }

    @Override
    public @Nullable PsiElement getElementToMakeWritable(PsiFile file) {
        return myAction.getElementToMakeWritable(file);
    }

    @Override
    public boolean startInWriteAction() {
        return myAction.startInWriteAction();
    }

    @RequiredReadAction
    private static @Nullable PsiFile getPsiFile(ProblemDescriptor descriptor) {
        PsiElement startElement = descriptor.getStartElement();
        if (startElement != null) {
            return startElement.getContainingFile();
        }
        PsiElement endElement = descriptor.getEndElement();
        if (endElement != null) {
            return endElement.getContainingFile();
        }
        return null;
    }

    @Override
    public @Nullable Image getIcon(@IconFlags int flags) {
        if (myAction instanceof Iconable iconable) {
            return iconable.getIcon(flags);
        }
        return null;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        LocalQuickFixBackedByIntentionAction action = (LocalQuickFixBackedByIntentionAction) o;

        return myAction.equals(action.myAction);
    }

    @Override
    public int hashCode() {
        return myAction.hashCode();
    }
}
