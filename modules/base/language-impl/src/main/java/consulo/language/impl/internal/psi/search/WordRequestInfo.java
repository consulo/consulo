// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.impl.internal.psi.search;

import consulo.content.scope.SearchScope;
import consulo.language.psi.search.SearchSession;
import org.jspecify.annotations.Nullable;

interface WordRequestInfo {

  
  String getWord();

  
  SearchScope getSearchScope();

  @Nullable String getContainerName();

  short getSearchContext();

  boolean isCaseSensitive();

  
  SearchSession getSearchSession();
}
