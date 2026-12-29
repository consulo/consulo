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
package consulo.ide.util;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * What a dialog or an action needs from PSI and indexes, read before it is shown or goes on.
 * <p/>
 * It is a future and not a coroutine, because a dialog follows it: a cancelled dialog is no failure of a coroutine.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
public final class BackgroundRead {
    private BackgroundRead() {
    }

    /**
     * @return completed on the UI this is called from, with a {@link CancellationException} when the read has failed: the failure
     * itself is logged already
     */
    @RequiredUIAccess
    public static <T> CompletableFuture<@Nullable T> compute(Project project, @RequiredReadAction Supplier<@Nullable T> reader) {
        return Coroutine
            .first(ReadLock.<Object, @Nullable T>apply(ignored -> reader.get()))
            .runAsync(CoroutineScope.of(project.coroutineContext()), null)
            .toFuture()
            .handleAsync((value, error) -> {
                if (error != null) {
                    // the coroutine has logged it
                    throw new CancellationException();
                }
                return value;
            }, UIAccess.current());
    }
}
