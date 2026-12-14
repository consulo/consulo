// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.highlight;

import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.psi.PsiElement;

import java.util.List;

interface ResultSink {
    void accept(Object toolId, PsiElement element, List<? extends HighlightInfo> info);
}
