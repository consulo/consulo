// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.psi;

import java.util.List;

/**
 * A {@link PsiElementVisitor} that tells which PSI element classes it visits, so the inspection run can skip the rest.
 */
public interface HintedPsiElementVisitor {
    /**
     * @return PSI element classes to visit
     */
    List<Class<?>> getHintPsiElements();
}
