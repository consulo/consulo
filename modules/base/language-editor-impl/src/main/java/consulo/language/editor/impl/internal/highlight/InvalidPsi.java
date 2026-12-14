// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.highlight;

import consulo.application.ReadAction;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.psi.PsiElement;

record InvalidPsi(PsiElement psiElement, HighlightInfoImpl info) {
    @Override
    public String toString() {
        return ReadAction.compute(() -> "InvalidPsi(" + HighlightInfoUpdaterImpl.debugPsiInfo(psiElement()) + "," + info + ")");
    }
}
