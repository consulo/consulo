// Copyright 2000-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.rawHighlight;

import consulo.annotation.access.RequiredReadAction;
import consulo.document.util.TextRange;
import consulo.language.editor.HighlightErrorFilter;
import consulo.language.editor.intention.ErrorQuickFixProvider;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.editor.rawHighlight.HighlightInfoHolder;
import consulo.language.editor.rawHighlight.HighlightInfoType;
import consulo.language.editor.rawHighlight.HighlightVisitor;
import consulo.language.file.FileViewProvider;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiErrorElement;
import consulo.language.psi.PsiFile;
import consulo.language.util.LanguageUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.lang.StringUtil;

import java.util.List;

public final class DefaultHighlightVisitor implements HighlightVisitor {
    private final Project myProject;
    private HighlightInfoHolder myHolder;

    public DefaultHighlightVisitor(Project project) {
        myProject = project;
    }

    @Override
    @RequiredReadAction
    public boolean analyze(PsiFile file, boolean updateWholeFile, HighlightInfoHolder holder, Runnable action) {
        myHolder = holder;

        try {
            action.run();
        }
        finally {
            myHolder = null;
        }
        return true;
    }

    @Override
    @RequiredReadAction
    public void visit(PsiElement element) {
        if (element instanceof PsiErrorElement e
            && HighlightErrorFilter.EP_NAME.findFirstSafe(myProject, filter -> !filter.shouldHighlightErrorElement(e)) == null) {
            myHolder.add(createErrorElementInfo(e));
        }
    }

    @RequiredReadAction
    private static HighlightInfo createErrorElementInfo(PsiErrorElement element) {
        HighlightInfo.Builder builder = createInfoWithoutFixes(element);
        element.getProject().getExtensionPoint(ErrorQuickFixProvider.class)
            .forEach(it -> it.registerErrorQuickFix(element, builder));

        return builder.createUnconditionally();
    }

    
    @RequiredReadAction
    private static HighlightInfo.Builder createInfoWithoutFixes(PsiErrorElement element) {
        TextRange range = element.getTextRange();
        LocalizeValue errorDescription = element.getErrorDescriptionValue();
        if (!range.isEmpty()) {
            return HighlightInfoImpl.newHighlightInfo(HighlightInfoType.ERROR).range(range).descriptionAndTooltip(errorDescription);
        }
        int offset = range.getStartOffset();
        PsiFile containingFile = element.getContainingFile();
        int fileLength = containingFile.getTextLength();
        FileViewProvider viewProvider = containingFile.getViewProvider();
        PsiElement elementAtOffset = viewProvider.findElementAt(offset, LanguageUtil.getRootLanguage(element));
        String text = elementAtOffset == null ? null : elementAtOffset.getText();
        if (offset < fileLength && text != null && !StringUtil.startsWithChar(text, '\n') && !StringUtil.startsWithChar(text, '\r')) {
            HighlightInfoImpl.Builder builder = HighlightInfoImpl.newHighlightInfo(HighlightInfoType.ERROR).range(offset, offset + 1);
            builder.descriptionAndTooltip(errorDescription);
            return builder;
        }
        int start;
        int end;
        if (offset > 0) {
            start = offset/* - 1*/;
            end = offset;
        }
        else {
            start = offset;
            end = offset < fileLength ? offset + 1 : offset;
        }
        HighlightInfoImpl.Builder builder = HighlightInfoImpl.newHighlightInfo(HighlightInfoType.ERROR).range(element, start, end);
        builder.descriptionAndTooltip(errorDescription);
        builder.endOfLine();
        return builder;
    }
}
