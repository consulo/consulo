/*
 * Copyright 2000-2013 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.ui.ex;

import org.jspecify.annotations.Nullable;
import consulo.component.ComponentManager;
import consulo.navigation.NavigationRunner;
import consulo.dataContext.DataContext;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRequest;

public class OpenSourceUtil {
  private OpenSourceUtil() {
  }

  public static void openSourcesFrom(@Nullable ComponentManager project, DataContext context, boolean requestFocus) {
    navigate(project, requestFocus, context.getData(Navigatable.KEY_OF_ARRAY));
  }

  /**
   * Equivalent to navigate(project, true, navigables)
   *
   * @param navigatables elements navigate to
   */
  public static void navigate(@Nullable ComponentManager project, Navigatable... navigatables) {
    navigate(project, true, navigatables);
  }

  public static void navigate(@Nullable ComponentManager project, boolean requestFocus, Navigatable... navigatables) {
    navigate(project, requestFocus, false, navigatables);
  }

  /**
   * Starts the navigation to each of the navigatables, and returns at once.
   *
   * @param tryNotToScroll keep the place in an editor which is already open
   */
  public static void navigate(@Nullable ComponentManager project, boolean requestFocus, boolean tryNotToScroll, Navigatable @Nullable ... navigatables) {
    if (navigatables == null) return;
    for (Navigatable navigatable : navigatables) {
      if (navigatable.calcNavigateOptions().canNavigate()) {
        NavigationRunner.navigate(navigatable, NavigationRequest.of(project, requestFocus).withPreserveState(tryNotToScroll));
      }
    }
  }
}
