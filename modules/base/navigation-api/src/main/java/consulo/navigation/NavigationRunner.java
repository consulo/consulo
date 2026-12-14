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

import consulo.application.Application;
import consulo.component.ComponentManager;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * A short way to {@link NavigationService} for code which has nowhere to get it injected: static utilities, PSI and tree
 * node classes. Everything else asks for the service.
 *
 * @author VISTALL
 * @since 2026-12-14
 */
public final class NavigationRunner {
    private NavigationRunner() {
    }

    /**
     * @param project the project the navigation is asked in, {@code null} only when the caller cannot know it
     * @see NavigationService#navigate(Navigatable, NavigationRequest)
     */
    public static CompletableFuture<NavigationResult> navigate(@Nullable ComponentManager project, Navigatable target, boolean requestFocus) {
        return navigate(target, NavigationRequest.of(project, requestFocus));
    }

    public static CompletableFuture<NavigationResult> navigate(Navigatable target, NavigationRequest request) {
        return service().navigate(target, request);
    }

    /**
     * @see NavigationService#run(Coroutine, NavigationRequest)
     */
    public static CompletableFuture<NavigationResult> run(
        @Nullable ComponentManager project,
        Coroutine<NavigationRequest, NavigationResult> navigation,
        boolean requestFocus
    ) {
        return service().run(navigation, NavigationRequest.of(project, requestFocus));
    }

    private static NavigationService service() {
        return Application.get().getInstance(NavigationService.class);
    }
}
