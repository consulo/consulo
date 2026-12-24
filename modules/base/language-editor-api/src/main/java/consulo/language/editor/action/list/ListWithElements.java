// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.action.list;

import consulo.language.psi.PsiElement;

import java.util.Collections;
import java.util.List;

public final class ListWithElements {
    private final PsiElement myList;
    private final List<PsiElement> myElements;

    public ListWithElements(PsiElement list, List<? extends PsiElement> elements) {
        myList = list;
        myElements = Collections.unmodifiableList(elements);
    }

    public PsiElement getList() {
        return myList;
    }

    public List<PsiElement> getElements() {
        return myElements;
    }
}
