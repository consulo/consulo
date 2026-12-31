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
package consulo.application.util;

import consulo.application.Application;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.component.ProcessCanceledException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Collects the items which are queued during the delay, and handles them together in a background thread, one batch after
 * another.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
public final class DebouncedUpdates<T> {
    private static final Logger LOG = Logger.getInstance(DebouncedUpdates.class);

    private final String myName;
    private final int myDelay;
    private final boolean myRestartTimerOnAdd;
    private final Consumer<Set<T>> myHandler;

    private final Object myLock = new Object();
    private Set<T> myItems = new LinkedHashSet<>();
    private @Nullable ScheduledFuture<?> myTimer;
    private boolean myRunning;
    private boolean myDisposed;

    /**
     * @param delay             in milliseconds
     * @param restartTimerOnAdd whether every new item starts the delay again
     */
    public DebouncedUpdates(Disposable parent, String name, int delay, boolean restartTimerOnAdd, Consumer<Set<T>> handler) {
        myName = name;
        myDelay = delay;
        myRestartTimerOnAdd = restartTimerOnAdd;
        myHandler = handler;
        Disposer.register(parent, this::dispose);
    }

    public void queue(T item) {
        synchronized (myLock) {
            if (myDisposed) {
                return;
            }
            myItems.add(item);
            if (myRestartTimerOnAdd && myTimer != null) {
                myTimer.cancel(false);
                myTimer = null;
            }
            schedule();
        }
    }

    public boolean isAllExecuted() {
        synchronized (myLock) {
            return myItems.isEmpty() && !myRunning;
        }
    }

    private void schedule() {
        if (myTimer == null && !myRunning) {
            myTimer = Application.get().getInstance(ApplicationConcurrency.class)
                .getScheduledExecutorService()
                .schedule(this::run, myDelay, TimeUnit.MILLISECONDS);
        }
    }

    private void run() {
        Set<T> items;
        synchronized (myLock) {
            myTimer = null;
            if (myDisposed || myRunning) {
                return;
            }
            items = myItems;
            myItems = new LinkedHashSet<>();
            myRunning = true;
        }
        try {
            myHandler.accept(items);
        }
        catch (ProcessCanceledException | CancellationException ignored) {
        }
        catch (Throwable e) {
            LOG.error("Cannot handle " + myName, e);
        }
        finally {
            synchronized (myLock) {
                myRunning = false;
                if (!myDisposed && !myItems.isEmpty()) {
                    schedule();
                }
            }
        }
    }

    private void dispose() {
        synchronized (myLock) {
            myDisposed = true;
            myItems.clear();
            if (myTimer != null) {
                myTimer.cancel(false);
                myTimer = null;
            }
        }
    }
}
