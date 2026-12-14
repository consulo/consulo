// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.highlight;

import consulo.annotation.access.RequiredReadAction;
import consulo.document.util.ProperTextRange;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.editor.rawHighlight.HighlightInfoHolder;
import consulo.language.editor.rawHighlight.HighlightVisitor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;

import java.util.ArrayList;
import java.util.List;

final class TodoHighlightVisitor implements HighlightVisitor {
    @Override
    @RequiredReadAction
    public boolean analyze(PsiFile psiFile, boolean updateWholeFile, HighlightInfoHolder holder, Runnable action) {
        action.run();
        // run unconditionally, because the todo API sucks and is file-level only
        highlightTodos(psiFile, holder);
        return true;
    }

    @Override
    public void visit(PsiElement element) {
    }

    @RequiredReadAction
    private static void highlightTodos(PsiFile file, HighlightInfoHolder holder) {
        CharSequence text = file.getViewProvider().getContents();
        List<HighlightInfoImpl> infos = new ArrayList<>();
        GeneralHighlightingPass.highlightTodos(file, text, 0, text.length(), new ProperTextRange(0, text.length()), infos, infos);
        holder.addAll(infos);
    }
}
