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
package consulo.language.editor.impl.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.MessageBoxes;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;

import java.io.IOException;

/**
 * @author ven
 */
public class RenameFileFix implements LocalQuickFix {
    private static final Logger LOG = Logger.getInstance(RenameFileFix.class);

    private final String myNewFileName;

    /**
     * @param newFileName with extension
     */
    public RenameFileFix(String newFileName) {
        myNewFileName = newFileName;
    }

    @Override
    public LocalizeValue getName() {
        return CodeInsightLocalize.renameFileFix();
    }

    @Override
    @RequiredUIAccess
    @RequiredWriteAction
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        PsiFile file = descriptor.getPsiElement().getContainingFile();
        if (isAvailable(file)) {
            rename(project, file);
        }
    }

    @RequiredReadAction
    private boolean isAvailable(PsiFile file) {
        if (!file.isValid()) {
            return false;
        }
        VirtualFile vFile = file.getVirtualFile();
        if (vFile == null) {
            return false;
        }
        VirtualFile parent = vFile.getParent();
        if (parent == null) {
            return false;
        }
        VirtualFile newVFile = parent.findChild(myNewFileName);
        return newVFile == null || newVFile.equals(vFile);
    }

    @RequiredWriteAction
    private void rename(Project project, PsiFile file) {
        VirtualFile vFile = file.getVirtualFile();
        Document document = PsiDocumentManager.getInstance(project).getDocument(file);
        FileDocumentManager.getInstance().saveDocument(document);
        try {
            vFile.rename(file.getManager(), myNewFileName);
        }
        catch (IOException e) {
            LOG.warn(e);
            project.getUIAccess().giveIfNeed(() -> MessageBoxes.okError(e).showAsync());
        }
    }

    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
        return IntentionPreviewInfo.rename(previewDescriptor.getPsiElement().getContainingFile(), myNewFileName);
    }

    @Override
    public boolean startInWriteAction() {
        return true;
    }
}