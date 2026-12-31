// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.ui.internal.scope;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.dialog.ModelScopeItem;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

public final class OtherScopeItem implements ModelScopeItem {
  private final AnalysisScope myScope;
  private final LocalizeValue myShortenName;

  @RequiredReadAction
  public static @Nullable OtherScopeItem tryCreate(AnalysisScope scope) {
    if (scope.getScopeType() != AnalysisScope.PROJECT
      && scope.getScopeType() != AnalysisScope.MODULE
      && scope.getScopeType() != AnalysisScope.UNCOMMITTED_FILES
      && scope.getScopeType() != AnalysisScope.CUSTOM) {
      return new OtherScopeItem(scope);
    }
    return null;
  }

  @RequiredReadAction
  public OtherScopeItem(AnalysisScope scope) {
    myScope = scope;
    myShortenName = LocalizeValue.of(scope.getShortenName());
  }

  public LocalizeValue getShortenName() {
    return myShortenName;
  }

  @Override
  public AnalysisScope getScope() {
    return myScope;
  }
}