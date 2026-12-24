/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.language.editor.intention;

import consulo.codeEditor.Editor;
import consulo.component.util.Iconable;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

/**
 * @author anna
 * @since 2005-05-11
 */
public final class EmptyIntentionAction extends AbstractEmptyIntentionAction implements SyntheticIntentionAction, LowPriorityAction, Iconable {
    private final LocalizeValue myName;

    public EmptyIntentionAction(LocalizeValue name) {
        myName = name;
    }

    @Override
    public LocalizeValue getText() {
        return InspectionLocalize.inspectionOptionsActionText(myName);
    }

    @Override
    public boolean isAvailable(Project project, Editor editor, PsiFile file) {
        return true; //edit inspection settings is always enabled
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        EmptyIntentionAction that = (EmptyIntentionAction) o;

        return myName.equals(that.myName);
    }

    @Override
    public int hashCode() {
        return myName.hashCode();
    }

    @Override
    public Image getIcon(@IconFlags int flags) {
        return Image.empty(Image.DEFAULT_ICON_SIZE);
    }

    @Override
    public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile psiFile) {
        return new IntentionPreviewInfo.Html(InspectionLocalize.emptyInspectionActionDescription(myName).get());
    }
}
