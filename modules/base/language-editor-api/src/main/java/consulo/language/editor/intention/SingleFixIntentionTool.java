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
import consulo.codeEditor.Editor;
import consulo.component.util.Iconable;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.PriorityAction;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

/**
 * An intention which offers one fix for the place at the caret. {@link PriorityAction} and {@link Iconable} of the intention are the ones of
 * its fix.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public abstract class SingleFixIntentionTool extends IntentionTool {
    private final class SingleFix implements LocalQuickFix, PriorityAction, Iconable {
        private final LocalizeValue myName;

        private SingleFix(LocalizeValue name) {
            myName = name;
        }

        @Override
        public LocalizeValue getName() {
            return myName;
        }

        @Override
        public Priority getPriority() {
            return SingleFixIntentionTool.this instanceof PriorityAction priorityAction ? priorityAction.getPriority() : Priority.NORMAL;
        }

        @Override
        public @Nullable Image getIcon(@IconFlags int flags) {
            return SingleFixIntentionTool.this instanceof Iconable iconable ? iconable.getIcon(flags) : null;
        }

        @Override
        public boolean startInWriteAction() {
            return SingleFixIntentionTool.this.startInWriteAction();
        }

        @Override
        public @Nullable PsiElement getElementToMakeWritable(PsiFile currentFile) {
            return SingleFixIntentionTool.this.getElementToMakeWritable(currentFile);
        }

        @Override
        @RequiredReadAction
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            SingleFixIntentionTool.this.applyFix(createContext(project, descriptor));
        }

        @Override
        @RequiredReadAction
        public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
            return IntentionPreviewUtils.isPreviewElement(previewDescriptor.getFile())
                ? SingleFixIntentionTool.this.generatePreview(createContext(project, previewDescriptor))
                : IntentionPreviewInfo.EMPTY;
        }

        @RequiredReadAction
        private static IntentionContext createContext(Project project, ProblemDescriptor descriptor) {
            return new IntentionContext(project, descriptor.getEditor(), descriptor.getFile(), descriptor.getOffset());
        }
    }

    @Override
    @RequiredReadAction
    public final void buildFixes(IntentionContext context, IntentionHolder holder) {
        // the caret is needed by all of them
        if (context.editor() == null) {
            return;
        }
        LocalizeValue name = getFixName(context);
        if (name != null) {
            holder.registerFix(context.file(), new SingleFix(name));
        }
    }

    /**
     * @return the name of the fix for the place, null if there is nothing to offer
     */
    @RequiredReadAction
    protected abstract @Nullable LocalizeValue getFixName(IntentionContext context);

    /**
     * Called inside a command, and inside a write action if {@link #startInWriteAction()}. {@link #getFixName(IntentionContext)} has just
     * answered for the same context.
     */
    protected abstract void applyFix(IntentionContext context);

    public boolean startInWriteAction() {
        return true;
    }

    /**
     * @return what is made writable before the fix is applied, null if the fix asks itself
     * @see consulo.language.editor.inspection.FileModifier#getElementToMakeWritable(PsiFile)
     */
    public @Nullable PsiElement getElementToMakeWritable(PsiFile currentFile) {
        return startInWriteAction() ? currentFile : null;
    }

    /**
     * @param previewContext the place in the non-physical copy of the file
     * @return by default the changes of {@link #applyFix(IntentionContext)} in the copy, {@link IntentionPreviewInfo#EMPTY} to show the
     * description of the intention
     */
    @RequiredReadAction
    protected IntentionPreviewInfo generatePreview(IntentionContext previewContext) {
        if (!startInWriteAction() || getElementToMakeWritable(previewContext.file()) != previewContext.file()) {
            return IntentionPreviewInfo.EMPTY;
        }
        applyFix(previewContext);
        return IntentionPreviewInfo.DIFF;
    }
}
