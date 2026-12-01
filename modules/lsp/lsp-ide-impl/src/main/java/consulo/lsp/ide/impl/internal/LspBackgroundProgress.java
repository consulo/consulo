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
package consulo.lsp.ide.impl.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.internal.ProgressIndicatorEx;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.TaskInfo;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.logging.Logger;
import consulo.lsp.server.impl.internal.LspProgressListener;
import consulo.lsp.server.impl.internal.LspProgressSource;
import consulo.util.lang.Pair;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The background tasks running right now. A task is looked at a few times a second rather than listened to: what
 * is passed on is the latest text and how far it is, and nothing is lost by skipping the states in between.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@Singleton
@ServiceAPI(ComponentScope.APPLICATION)
@ServiceImpl
public class LspBackgroundProgress implements LspProgressSource {
    private static final Logger LOG = Logger.getInstance(LspBackgroundProgress.class);
    private static final long POLL_MILLIS = 250;

    private final List<LspBackgroundTask> myTasks = new ArrayList<>();
    private final List<LspProgressListener> myListeners = new CopyOnWriteArrayList<>();
    private final AtomicInteger myNextId = new AtomicInteger();

    private @Nullable ScheduledFuture<?> myPolling;

    public void add(ProgressIndicator indicator, TaskInfo info) {
        LspBackgroundTask task = new LspBackgroundTask("consulo-task-" + myNextId.incrementAndGet(), info, indicator);
        synchronized (myTasks) {
            myTasks.add(task);
            if (myPolling == null) {
                myPolling = AppExecutorUtil.getAppScheduledExecutorService()
                    .scheduleWithFixedDelay(this::poll, POLL_MILLIS, POLL_MILLIS, TimeUnit.MILLISECONDS);
            }
        }

        for (LspProgressListener listener : myListeners) {
            listener.started(task.getId(), info.getTitle());
        }
    }

    public List<Pair<TaskInfo, ProgressIndicator>> getTasks() {
        List<Pair<TaskInfo, ProgressIndicator>> result = new ArrayList<>();
        synchronized (myTasks) {
            for (LspBackgroundTask task : myTasks) {
                result.add(Pair.create(task.getInfo(), task.getIndicator()));
            }
        }
        return result;
    }

    @Override
    public Runnable addListener(LspProgressListener listener) {
        List<LspBackgroundTask> running;
        synchronized (myTasks) {
            running = new ArrayList<>(myTasks);
            myListeners.add(listener);
        }

        for (LspBackgroundTask task : running) {
            listener.started(task.getId(), task.getInfo().getTitle());
        }
        return () -> myListeners.remove(listener);
    }

    private void poll() {
        try {
            List<LspBackgroundTask> tasks;
            synchronized (myTasks) {
                tasks = new ArrayList<>(myTasks);
            }

            for (LspBackgroundTask task : tasks) {
                if (isFinished(task)) {
                    synchronized (myTasks) {
                        myTasks.remove(task);
                        ScheduledFuture<?> polling = myPolling;
                        if (myTasks.isEmpty() && polling != null) {
                            polling.cancel(false);
                            myPolling = null;
                        }
                    }

                    for (LspProgressListener listener : myListeners) {
                        listener.finished(task.getId());
                    }
                    continue;
                }

                ProgressIndicator indicator = task.getIndicator();
                String text = join(indicator.getText().get(), indicator.getText2().get());
                int percentage = indicator.isIndeterminate() ? -1 : (int) Math.max(0, Math.min(100, Math.round(indicator.getFraction() * 100)));
                if (task.update(text, percentage)) {
                    for (LspProgressListener listener : myListeners) {
                        listener.changed(task.getId(), text, percentage);
                    }
                }
            }
        }
        catch (RuntimeException e) {
            LOG.error(e);
        }
    }

    private static boolean isFinished(LspBackgroundTask task) {
        ProgressIndicator indicator = task.getIndicator();
        if (indicator instanceof ProgressIndicatorEx indicatorEx) {
            return indicatorEx.isFinished(task.getInfo());
        }

        if (indicator.isRunning()) {
            task.markRunning();
            return false;
        }
        return task.wasRunning();
    }

    private static @Nullable String join(String text, String details) {
        if (text.isBlank()) {
            return details.isBlank() ? null : details;
        }
        return details.isBlank() || Objects.equals(text, details) ? text : text + " " + details;
    }
}
