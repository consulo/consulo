/*
 * Copyright 2000-2017 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 */
package consulo.language.editor.scope.dialog;

import consulo.language.editor.scope.AnalysisScope;
import org.jspecify.annotations.Nullable;

public interface ModelScopeItem {
  /**
   * @return {@code null} if this option has no scope now, the default one is taken then
   */
  @Nullable AnalysisScope getScope();
}
