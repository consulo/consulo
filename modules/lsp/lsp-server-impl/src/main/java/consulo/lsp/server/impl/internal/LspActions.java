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
package consulo.lsp.server.impl.internal;

import consulo.project.Project;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * Runs a handler body in the coroutine context of its project. A handler is called on a transport thread, which
 * holds no lock and is not the UI thread.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public final class LspActions {
    private static final Object NO_INPUT = new Object();

    public static <T extends @Nullable Object> CompletableFuture<T> run(Project project, Coroutine<Object, T> coroutine) {
        CoroutineScope scope = CoroutineScope.of(project.coroutineContext());
        return coroutine.runAsync(scope, NO_INPUT).toFuture();
    }

    private LspActions() {
    }
}
