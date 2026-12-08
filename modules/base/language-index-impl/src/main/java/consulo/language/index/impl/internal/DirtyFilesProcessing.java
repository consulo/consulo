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
package consulo.language.index.impl.internal;

import consulo.application.util.concurrent.AppExecutorUtil;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;

/**
 * Goes over the files which changed while no project with them was open. A project opened for the first time has to go over all
 * of them before it is scanned, so it is done by several threads.
 *
 * @author VISTALL
 * @since 2026-12-08
 */
final class DirtyFilesProcessing {
    private static final int MIN_FILES_PER_THREAD = 500;
    private static final int MAX_THREADS = 16;

    /**
     * Calls the consumer once for each different file, from several threads when there are many, and waits for all of them.
     */
    static void forEach(Collection<Integer> fileIds, IntConsumer consumer) {
        List<Integer> ids = new ArrayList<>(new LinkedHashSet<>(fileIds));
        int threads = Math.min(
            Math.min(MAX_THREADS, Math.max(1, Runtime.getRuntime().availableProcessors() / 2)),
            ids.size() / MIN_FILES_PER_THREAD
        );
        if (threads <= 1) {
            ids.forEach(consumer::accept);
            return;
        }

        List<CompletableFuture<?>> parts = new ArrayList<>(threads);
        for (int i = 0; i < threads; i++) {
            List<Integer> part = ids.subList((int) ((long) i * ids.size() / threads), (int) ((i + 1L) * ids.size() / threads));
            parts.add(CompletableFuture.runAsync(() -> part.forEach(consumer::accept), AppExecutorUtil.getAppExecutorService()));
        }
        CompletableFuture.allOf(parts.toArray(CompletableFuture[]::new)).join();
    }

    private DirtyFilesProcessing() {
    }
}
