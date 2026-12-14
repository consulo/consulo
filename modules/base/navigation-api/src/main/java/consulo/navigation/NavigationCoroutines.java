/*
 * Copyright 2013-2026 consulo.io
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

import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CallSubroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import java.util.function.Function;

/**
 * @author VISTALL
 * @since 2026-12-14
 */
final class NavigationCoroutines {
    // a nested navigation puts its own target, or removes the one of the outer navigation
    private static final Key<Navigatable> TARGET = Key.create("navigation.target");

    private static final Coroutine<NavigationRequest, NavigationResult> DONE =
        Coroutine.first(CodeExecution.apply(request -> NavigationResult.done()));

    private NavigationCoroutines() {
    }

    static Coroutine<NavigationRequest, NavigationResult> navigationTo(Function<NavigationRequest, @Nullable Navigatable> target) {
        return Coroutine.first(UIAction.<NavigationRequest, NavigationRequest>apply((request, continuation) -> {
                continuation.putUserData(TARGET, target.apply(request));
                return request;
            }))
            .then(CallSubroutine.call(continuation -> {
                Navigatable found = continuation.getUserData(TARGET);
                return found == null ? DONE : found.navigateAsync();
            }));
    }
}
