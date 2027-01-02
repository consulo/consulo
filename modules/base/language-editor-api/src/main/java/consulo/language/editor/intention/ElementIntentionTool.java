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
package consulo.language.editor.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

/**
 * An intention which offers one fix for the leaf at the caret, in the files which can be changed.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public abstract class ElementIntentionTool extends SingleFixIntentionTool {
    @Override
    @RequiredReadAction
    protected final @Nullable LocalizeValue getFixName(IntentionContext context) {
        PsiElement element = IntentionContext.canModify(context.file()) ? context.findLeaf() : null;
        return element == null ? null : getFixName(context, element);
    }

    @Override
    @RequiredReadAction
    protected final void applyFix(IntentionContext context) {
        PsiElement element = context.findLeaf();
        if (element != null) {
            applyFix(context, element);
        }
    }

    /**
     * @return the name of the fix for the leaf, null if there is nothing to offer
     */
    @RequiredReadAction
    protected abstract @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element);

    protected abstract void applyFix(IntentionContext context, PsiElement element);
}
