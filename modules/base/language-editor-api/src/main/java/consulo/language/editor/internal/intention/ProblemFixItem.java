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
import consulo.component.ProcessCanceledException;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.ProblemDescriptorBase;
import consulo.language.editor.inspection.ProblemHighlightType;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.editor.util.LanguageUndoUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A fix with the problem it was registered for: by an inspection, or for the element of a highlighting.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public record ProblemFixItem(QuickFix<? super ProblemDescriptor> fix, ProblemDescriptor descriptor) implements IntentionItem {
    /**
     * @return the problem for a fix of a highlighting, null if the element can not have one
     */
    @RequiredReadAction
    public static @Nullable ProblemDescriptor createDescriptor(
        QuickFix<? super ProblemDescriptor> fix,
        @Nullable PsiElement element,
        LocalizeValue message
    ) {
        // an error element is empty often
        if (element == null || !element.isValid() || !element.isPhysical() || element.getTextLength() == 0 && !(element instanceof PsiFile)) {
            return null;
        }
        return new ProblemDescriptorBase(
            element,
            element,
            message,
            new QuickFix[]{fix},
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING,
            false,
            null,
            true,
            true
        );
    }

    @SuppressWarnings("unchecked")
    public static List<ProblemFixItem> collect(ProblemDescriptor descriptor) {
        QuickFix[] fixes = descriptor.getFixes();
        if (fixes == null) {
            return List.of();
        }
        List<ProblemFixItem> result = new ArrayList<>(fixes.length);
        for (QuickFix<? super ProblemDescriptor> fix : (QuickFix<? super ProblemDescriptor>[]) fixes) {
            // prevent null fixes from var args
            if (fix != null) {
                result.add(new ProblemFixItem(fix, descriptor));
            }
        }
        return result;
    }

    @Override
    public QuickFix<? super ProblemDescriptor> getFix() {
        return fix;
    }

    @Override
    @RequiredReadAction
    public boolean isAvailable(Project project, @Nullable Editor editor, PsiFile file) {
        PsiElement element = descriptor.getPsiElement();
        if (element == null || !element.isValid()) {
            return false;
        }
        PsiFile containingFile = element.getContainingFile();
        boolean sameFile = containingFile == file
            || containingFile == null
            || containingFile.getViewProvider().getVirtualFile().equals(file.getViewProvider().getVirtualFile());
        return sameFile && QuickFixCalls.isAvailable(fix, new EditorProblemDescriptor(descriptor, project, file, editor));
    }

    @Override
    @RequiredReadAction
    public void invoke(Project project, @Nullable Editor editor, PsiFile file) {
        // consider all local quick fixes do it themselves
        PsiElement element = descriptor.getPsiElement();
        PsiFile fileForUndo = element == null ? null : element.getContainingFile();
        fix.applyFix(project, new EditorProblemDescriptor(descriptor, project, file, editor));
        DaemonCodeAnalyzer.getInstance(project).restart();
        if (fileForUndo != null && !fileForUndo.equals(file)) {
            LanguageUndoUtil.markPsiFileForUndo(fileForUndo);
        }
    }

    @RequiredReadAction
    public @Nullable PsiFile getFile() {
        PsiElement element = descriptor.getPsiElement();
        return element == null ? null : element.getContainingFile();
    }

    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile file) {
        PsiFile psiFile = getFile();
        PsiFile originalFile = IntentionPreviewUtils.getOriginalFile(file);
        PsiFile target = file;
        if (originalFile != psiFile) {
            target = findPreviewRoot(file, originalFile, psiFile);
            if (target == null) {
                // the descriptor belongs to a file which has no copy: such a descriptor is good only for a fix which describes its change
                // without applying it, the default implementation answers with no preview
                return withoutFallback(QuickFixCalls.generatePreview(
                    fix,
                    project,
                    new EditorProblemDescriptor(descriptor, project, psiFile == null ? file : psiFile, null)
                ));
            }
        }
        ProblemDescriptor descriptorForPreview;
        try {
            descriptorForPreview = new EditorProblemDescriptor(descriptor.getDescriptorForPreview(target), project, target, editor);
        }
        catch (ProcessCanceledException e) {
            throw e;
        }
        catch (Exception e) {
            throw new RuntimeException(
                "Cannot create preview descriptor for quickfix " + fix.getName().get() + " (" + fix.getClass() + ")",
                e
            );
        }
        return withoutFallback(QuickFixCalls.generatePreview(fix, project, descriptorForPreview));
    }

    /**
     * The fix was not made for the copy, so there is nothing to apply to it.
     */
    private static IntentionPreviewInfo withoutFallback(IntentionPreviewInfo info) {
        return info == IntentionPreviewInfo.FALLBACK_DIFF ? IntentionPreviewInfo.EMPTY : info;
    }

    @RequiredReadAction
    private static @Nullable PsiFile findPreviewRoot(
        PsiFile previewFile,
        @Nullable PsiFile originalFile,
        @Nullable PsiFile descriptorFile
    ) {
        if (originalFile == null || descriptorFile == null || originalFile.getViewProvider() != descriptorFile.getViewProvider()) {
            return null;
        }
        PsiFile root = previewFile.getViewProvider().getPsi(descriptorFile.getLanguage());
        if (root != null) {
            IntentionPreviewUtils.markAsPreviewCopy(root, descriptorFile);
        }
        return root;
    }

    @Override
    public String toString() {
        return fix.getClass().getName() + ": " + getText();
    }
}
