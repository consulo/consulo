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
package consulo.navigation.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.component.ComponentManager;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * The progress of a navigation, or of opening a file. Nearly always that is done at once, so nothing is shown at first;
 * only when the work is still running after a moment - it waits for a write action to end - a progress appears. The
 * progress only waits for the work: it ends with it, and cancelling it cancels the work.
 *
 * @author VISTALL
 * @since 2026-12-14
 */
@ServiceAPI(ComponentScope.APPLICATION)
public interface NavigationProgressService {
    /**
     * @param component the component the user acted on, when known: the progress belongs to it
     * @param work      what is waited for
     * @param cancel    called when the progress is cancelled while the work is still running
     */
    void showIfSlow(
        @Nullable ComponentManager project,
        @Nullable Component component,
        UIAccess uiAccess,
        LocalizeValue title,
        CompletableFuture<?> work,
        Runnable cancel
    );
}
