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
package consulo.headless.ui.impl;

import consulo.application.Application;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.logging.Logger;
import consulo.ui.clipboard.Clipboard;
import consulo.ui.impl.BaseUIAccess;
import consulo.ui.impl.SingleUIAccessScheduler;
import consulo.ui.impl.clipboard.MemoryClipboard;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * A UI thread with no screen behind it: one daemon thread that runs everything given to it in order.
 *
 * @author VISTALL
 */
public class HeadlessUIAccessBase extends BaseUIAccess {
    private static final Logger LOG = Logger.getInstance(HeadlessUIAccessBase.class);

    private volatile @Nullable Thread myThread;

    private final ExecutorService myExecutor;

    public HeadlessUIAccessBase(String threadName) {
        myExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, threadName);
            thread.setDaemon(true);
            myThread = thread;
            return thread;
        });
    }

    public boolean isUIThread() {
        return Thread.currentThread() == myThread;
    }

    @Override
    public boolean isValid() {
        return true;
    }

    @Override
    public <T> CompletableFuture<T> giveAsync(Supplier<T> supplier) {
        CompletableFuture<T> result = new CompletableFuture<>();
        myExecutor.execute(() -> {
            try {
                result.complete(supplier.get());
            }
            catch (Throwable e) {
                result.completeExceptionally(e);
            }
        });
        return result;
    }

    @Override
    public void give(Runnable runnable) {
        myExecutor.execute(() -> {
            try {
                runnable.run();
            }
            catch (Throwable t) {
                LOG.warn("Headless UI task failed", t);
            }
        });
    }

    @Override
    protected Clipboard createClipboard() {
        return new MemoryClipboard();
    }

    @Override
    protected SingleUIAccessScheduler createScheduler() {
        ApplicationConcurrency concurrency = Application.get().getInstance(ApplicationConcurrency.class);
        return new SingleUIAccessScheduler(this, concurrency.getScheduledExecutorService());
    }
}
