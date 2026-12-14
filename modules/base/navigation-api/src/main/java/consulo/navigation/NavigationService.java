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

import java.util.concurrent.CompletableFuture;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.localize.LocalizeValue;

/**
 * @author VISTALL
 * @since 2026-08-27
 */
@ServiceAPI(ComponentScope.APPLICATION)
public interface NavigationService {
    TargetPresentationBuilder presentationBuilder(LocalizeValue presentableText);

    /**
     * Starts the navigation to the target and returns at once. Its UI steps run in the UI of the project of the request;
     * a navigation asked without a project has to be started on the UI thread, and runs in that UI.
     * <p>
     * A navigation which is still running after a moment - one which waits for a write action to end - is shown as a
     * progress, and may be cancelled there.
     */
    default CompletableFuture<NavigationResult> navigate(Navigatable target, NavigationRequest request) {
        return run(target.navigateAsync(), request);
    }

    /**
     * Starts a navigation coroutine, as {@link #navigate(Navigatable, NavigationRequest)} does for a navigatable.
     */
    CompletableFuture<NavigationResult> run(Coroutine<NavigationRequest, NavigationResult> navigation, NavigationRequest request);

    /**
     * Runs the navigation and waits for it. Not for the UI thread: its UI steps are waited for.
     */
    NavigationResult navigateBlocking(Navigatable target, NavigationRequest request);
}
