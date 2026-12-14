/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.navigation;

import java.util.function.Function;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import consulo.annotation.access.RequiredReadAction;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.dataholder.Key;

public interface Navigatable {
  Navigatable[] EMPTY_ARRAY = new Navigatable[0];

  static Key<Navigatable> KEY = Key.create(Navigatable.class);

  static Key<Navigatable[]> KEY_OF_ARRAY = Key.create(Navigatable[].class);

  /**
   * A coroutine which opens an editor and selects/navigates to the object there, if possible; it is not started by this
   * call. It is run by {@link NavigationRunner}, or as a step of another coroutine.
   *
   * @return a coroutine which gives whether the navigation was done, and what it has to show for it
   */
  Coroutine<NavigationRequest, NavigationResult> navigateAsync();

  /**
   * A navigation of an object which has no place to show: it does nothing, on no particular thread, and gives
   * {@link NavigationResult#notDone()}.
   */
  static Coroutine<NavigationRequest, NavigationResult> noNavigation() {
    return NonNavigatable.INSTANCE.navigateAsync();
  }

  /**
   * A navigation which is one piece of work on the UI thread.
   */
  static Coroutine<NavigationRequest, NavigationResult> uiNavigation(@RequiredUIAccess Consumer<NavigationRequest> navigation) {
    return Coroutine.first(UIAction.apply(request -> {
      navigation.accept(request);
      return NavigationResult.done();
    }));
  }

  /**
   * A navigation which goes to another navigatable: which one is decided on the UI thread, then its own navigation runs
   * as a part of this one - so this one is done, and cancelled, together with it.
   *
   * @param target gives what to navigate to, {@code null} when there is nothing more to do
   */
  static Coroutine<NavigationRequest, NavigationResult> navigationTo(@RequiredUIAccess Function<NavigationRequest, @Nullable Navigatable> target) {
    return NavigationCoroutines.navigationTo(target);
  }

  /**
   * Whether the navigation is possible, and whether it ends in an editor: one stable answer for both, see
   * {@link NavigateOptions}. It is asked before a navigation is offered to the user - to enable an action, to decide
   * what a double click does - so it has to be cheap.
   */
  @RequiredReadAction
  default NavigateOptions calcNavigateOptions() {
    return NavigateOptions.SOURCE;
  }
}
