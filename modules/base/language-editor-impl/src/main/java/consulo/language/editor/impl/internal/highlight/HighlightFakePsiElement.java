// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.highlight;

import consulo.document.util.TextRange;
import consulo.language.impl.psi.FakePsiElement;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiInvalidElementAccessException;
import consulo.language.psi.PsiManager;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

final class HighlightFakePsiElement extends FakePsiElement {
    private final String myDebugString;

    private HighlightFakePsiElement(String debugString) {
        myDebugString = debugString;
    }

    @Override
    public Project getProject() {
        throw createException();
    }

    @Override
    public PsiManager getManager() {
        throw createException();
    }

    @Override
    public @Nullable PsiElement getParent() {
        return null;
    }

    @Override
    public @Nullable PsiFile getContainingFile() {
        return null;
    }

    @Override
    public TextRange getTextRange() {
        return TextRange.EMPTY_RANGE;
    }

    @Override
    public int getStartOffsetInParent() {
        return -1;
    }

    @Override
    public String getText() {
        return "";
    }

    @Override
    public boolean isValid() {
        return true;
    }

    @Override
    public boolean isWritable() {
        return false;
    }

    @Override
    public boolean isPhysical() {
        return true;
    }

    private PsiInvalidElementAccessException createException() {
        return new PsiInvalidElementAccessException(this, toString(), null);
    }

    @Override
    public String toString() {
        return "FAKE_PSI_ELEMENT: " + myDebugString;
    }

    static PsiElement create(String debugString) {
        return new HighlightFakePsiElement(debugString);
    }
}
