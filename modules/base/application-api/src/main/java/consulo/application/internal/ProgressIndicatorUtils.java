// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.application.internal;

import consulo.application.Application;
import consulo.application.NonBlockingReadAction;
import consulo.application.event.ApplicationListener;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressIndicatorProvider;
import consulo.application.progress.ProgressManager;
import consulo.application.util.Semaphore;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.application.util.concurrent.PooledThreadExecutor;
import consulo.component.ProcessCanceledException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import consulo.util.collection.Lists;
import consulo.util.lang.ExceptionUtil;
import consulo.util.lang.function.ThrowingSupplier;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Lock;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Most methods in this class are used to equip long background processes which take read actions with a special listener
 * that fires when a write action is about to begin, and cancels corresponding progress indicators to avoid blocking the UI.
 * These processes should be ready to get {@link ProcessCanceledException} at any moment.
 * Processes may want to react on cancellation event by restarting the activity, see
 * {@link ReadTask#onCanceled(ProgressIndicator)} for that.
 *
 * @author gregsh
 */
public class ProgressIndicatorUtils {
    private static final Logger LOG = Logger.getInstance(ProgressIndicatorUtils.class);

    public static ProgressIndicator forceWriteActionPriority(ProgressIndicator progress, Disposable parentDisposable) {
        Application.get().addApplicationListener(
            new ApplicationListener() {
                @Override
                public void beforeWriteActionStart(Object action) {
                    if (progress.isRunning()) {
                        progress.cancel();
                    }
                }
            },
            parentDisposable
        );
        return progress;
    }

    public static void scheduleWithWriteActionPriority(ReadTask task) {
        scheduleWithWriteActionPriority(new ProgressIndicatorBase(false, false), task);
    }

    public static CompletableFuture<?> scheduleWithWriteActionPriority(ProgressIndicator progressIndicator, ReadTask readTask) {
        return scheduleWithWriteActionPriority(progressIndicator, PooledThreadExecutor.getInstance(), readTask);
    }

    /**
     * Same as {@link #runInReadActionWithWriteActionPriority(Runnable)}, optionally allowing to pass a {@link ProgressIndicator}
     * instance, which can be used to cancel action externally.
     */
    public static boolean runInReadActionWithWriteActionPriority(Runnable action, @Nullable ProgressIndicator progressIndicator) {
        SimpleReference<Boolean> result = new SimpleReference<>(Boolean.FALSE);
        runWithWriteActionPriority(
            () -> result.set(Application.get().tryRunReadAction(action)),
            progressIndicator == null ? new ProgressIndicatorBase(false, false) : progressIndicator
        );
        return result.get() == Boolean.TRUE;
    }

    /**
     * This method attempts to run provided action synchronously in a read action, so that, if possible, it wouldn't impact any pending,
     * executing or future write actions (for this to work effectively the action should invoke {@link ProgressManager#checkCanceled()} or
     * {@link ProgressIndicator#checkCanceled()} often enough).
     * It returns {@code true} if action was executed successfully. It returns {@code false} if the action was not
     * executed successfully, i.e. if:
     * <ul>
     * <li>write action was in progress when the method was called</li>
     * <li>write action was pending when the method was called</li>
     * <li>action started to execute, but was aborted using {@link ProcessCanceledException} when some other thread initiated
     * write action</li>
     * </ul>
     * If caller needs to retry the invocation of this method in a loop, it should consider pausing between attempts, to avoid potential
     * 100% CPU usage. There is also alternative that implements the re-trying logic {@link NonBlockingReadAction}
     */
    public static boolean runInReadActionWithWriteActionPriority(Runnable action) {
        return runInReadActionWithWriteActionPriority(action, null);
    }

    /**
     * Repeatedly tries to run given task in read action without blocking write actions (for this to work effectively the action should invoke
     * {@link ProgressManager#checkCanceled()} or {@link ProgressIndicator#checkCanceled()} often enough).
     *
     * @param action              task to run
     * @param timeout             timeout in milliseconds
     * @param pauseBetweenRetries pause between retries in milliseconds
     * @param progressIndicator   optional progress indicator, which can be used to cancel the action externally
     * @return {@code true} if the action succeeded to run without interruptions, {@code false} otherwise
     */
    public static boolean runInReadActionWithWriteActionPriorityWithRetries(
        Runnable action,
        long timeout,
        long pauseBetweenRetries,
        @Nullable ProgressIndicator progressIndicator
    ) {
        boolean result;
        long deadline = System.currentTimeMillis() + timeout;
        while (!(result = runInReadActionWithWriteActionPriority(
            action,
            progressIndicator == null ? null : new SensitiveProgressWrapper(progressIndicator)
        )) && (progressIndicator == null || !progressIndicator.isCanceled())
            && System.currentTimeMillis() < deadline) {
            try {
                TimeUnit.MILLISECONDS.sleep(pauseBetweenRetries);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return result;
    }

    /**
     * Same as {@link #runInReadActionWithWriteActionPriorityWithRetries(Runnable, long, long, ProgressIndicator)} using current thread's
     * progress indicator ({@link ProgressManager#getProgressIndicator()}).
     */
    public static boolean runInReadActionWithWriteActionPriorityWithRetries(Runnable action, long timeout, long pauseBetweenRetries) {
        return runInReadActionWithWriteActionPriorityWithRetries(
            action,
            timeout,
            pauseBetweenRetries,
            ProgressIndicatorProvider.getGlobalProgressIndicator()
        );
    }

    public static boolean runWithWriteActionPriority(Runnable action, ProgressIndicator progressIndicator) {
        ApplicationEx application = (ApplicationEx) Application.get();
        if (application.isDispatchThread()) {
            throw new IllegalStateException("Must not call from EDT");
        }
        Runnable cancellation = indicatorCancellation(progressIndicator);
        if (isWriting(application)) {
            cancellation.run();
            return false;
        }
        return ProgressManager.getInstance().runProcess(
            () -> {
                try {
                    // add listener inside runProcess to avoid cancelling indicator before even starting the progress
                    return runActionAndCancelBeforeWrite(application, cancellation, action);
                }
                catch (ProcessCanceledException ignore) {
                    return false;
                }
            },
            progressIndicator
        );
    }

    private static final List<Runnable> ourWACancellations = Lists.newLockFreeCopyOnWriteList();

    static {
        Application app = Application.get();
        app.addApplicationListener(new ApplicationListener() {
            @Override
            public void beforeWriteActionStart(Object action) {
                cancelActionsToBeCancelledBeforeWrite();
            }
        }, app);
    }

    public static void cancelActionsToBeCancelledBeforeWrite() {
        for (Runnable cancellation : ourWACancellations) {
            cancellation.run();
        }
    }

    public static boolean runActionAndCancelBeforeWrite(ApplicationEx application, Runnable cancellation, Runnable action) {
        if (isWriting(application)) {
            cancellation.run();
            return false;
        }

        ourWACancellations.add(cancellation);
        try {
            if (isWriting(application)) {
                // the listener might not be notified if write action was requested concurrently with listener addition
                cancellation.run();
                return false;
            }
            else {
                action.run();
                return true;
            }
        }
        finally {
            ourWACancellations.remove(cancellation);
        }
    }

    private static Runnable indicatorCancellation(ProgressIndicator progressIndicator) {
        return () -> {
            if (!progressIndicator.isCanceled()) {
                progressIndicator.cancel();
            }
        };
    }

    private static boolean isWriting(ApplicationEx application) {
        return application.isWriteActionPending() || application.isWriteActionInProgress();
    }

    public static CompletableFuture<?> scheduleWithWriteActionPriority(
        final ProgressIndicator progressIndicator,
        Executor executor,
        final ReadTask readTask
    ) {
        CompletableFuture<?> future = new CompletableFuture<>();
        Application application = Application.get();
        ((ApplicationEx) application).runWhenWriteActionIsCompleted(
            () -> {
                if (application.isDisposed() || progressIndicator.isCanceled() || future.isCancelled()) {
                    future.complete(null);
                    return;
                }
                Disposable listenerDisposable = Disposable.newDisposable();
                ApplicationListener listener = new ApplicationListener() {
                    @Override
                    public void beforeWriteActionStart(Object action) {
                        if (!progressIndicator.isCanceled()) {
                            progressIndicator.cancel();
                            readTask.onCanceled(progressIndicator);
                        }
                    }
                };
                application.addApplicationListener(listener, listenerDisposable);
                future.whenComplete((BiConsumer<Object, Throwable>) (o, throwable) -> Disposer.dispose(listenerDisposable));
                try {
                    executor.execute(new Runnable() {
                        @Override
                        public void run() {
                            final ReadTask.Continuation continuation;
                            try {
                                continuation = runUnderProgress(progressIndicator, readTask);
                            }
                            catch (Throwable e) {
                                future.completeExceptionally(e);
                                throw e;
                            }
                            if (continuation == null) {
                                future.complete(null);
                            }
                            else if (!future.isCancelled()) {
                                application.invokeLater(
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            if (future.isCancelled()) {
                                                return;
                                            }

                                            // remove listener early to prevent firing it during continuation execution
                                            Disposer.dispose(listenerDisposable);
                                            try {
                                                if (!progressIndicator.isCanceled()) {
                                                    continuation.getAction().run();
                                                }
                                            }
                                            finally {
                                                future.complete(null);
                                            }
                                        }

                                        @Override
                                        public String toString() {
                                            return "continuation of " + readTask;
                                        }
                                    },
                                    continuation.getModalityState()
                                );
                            }
                        }

                        @Override
                        public String toString() {
                            return readTask.toString();
                        }
                    });
                }
                catch (Throwable e) {
                    future.completeExceptionally(e);
                    throw e;
                }
            }
        );
        return future;
    }

    private static ReadTask.@Nullable Continuation runUnderProgress(ProgressIndicator progressIndicator, ReadTask task) {
        return ProgressManager.getInstance().runProcess(
            () -> {
                try {
                    return task.runBackgroundProcess(progressIndicator);
                }
                catch (ProcessCanceledException ignore) {
                    return null;
                }
            },
            progressIndicator
        );
    }

    /**
     * Waits until no write action is pending or running, so that a read action started next is not cancelled by it right away.
     * Returns at once when there is no write action. The write lock signals the end of the wait (see
     * {@link ApplicationEx#runWhenWriteActionIsCompleted(Runnable)}), the UI thread queue is not involved.
     * Shouldn't be called from under read action.
     */
    public static void yieldToPendingWriteActions() {
        yieldToPendingWriteActions(ProgressIndicatorProvider.getGlobalProgressIndicator());
    }

    /**
     * Same as {@link #yieldToPendingWriteActions()}, the wait is cancelled with the given indicator.
     */
    public static void yieldToPendingWriteActions(@Nullable ProgressIndicator indicator) {
        Application application = Application.get();
        if (application.isReadAccessAllowed()) {
            throw new IllegalStateException("Mustn't be called from within read action");
        }
        if (application.isDispatchThread()) {
            throw new IllegalStateException("Mustn't be called from EDT");
        }
        if (!(application instanceof ApplicationEx applicationEx) || !isWriting(applicationEx)) {
            return;
        }
        Semaphore semaphore = new Semaphore(1);
        applicationEx.runWhenWriteActionIsCompleted(semaphore::up);
        awaitWithCheckCanceled(semaphore, indicator);
    }

    /**
     * Run the given computation with its execution time restricted to the given amount of time in milliseconds.<p></p>
     * <p>
     * Internally, it creates a new {@link ProgressIndicator}, runs the computation with that indicator and cancels it after the the timeout.
     * The computation should call {@link ProgressManager#checkCanceled()} frequently enough, so that after the timeout has been exceeded
     * it can stop the execution by throwing {@link ProcessCanceledException}, which will be caught by this {@code withTimeout}.<p></p>
     * <p>
     * If a {@link ProcessCanceledException} happens due to any other reason (e.g. a thread's progress indicator got canceled),
     * it'll be thrown out of this method.
     *
     * @return the computation result or {@code null} if timeout has been exceeded.
     */
    public static @Nullable <T> T withTimeout(long timeoutMs, Supplier<T> computation) {
        ProgressManager.checkCanceled();
        ProgressIndicator outer = ProgressIndicatorProvider.getGlobalProgressIndicator();
        ProgressIndicator inner = outer != null ? new SensitiveProgressWrapper(outer) : new ProgressIndicatorBase(false, false);
        AtomicBoolean canceledByTimeout = new AtomicBoolean();
        ScheduledFuture<?> cancelProgress = AppExecutorUtil.getAppScheduledExecutorService().schedule(
            () -> {
                canceledByTimeout.set(true);
                inner.cancel();
            },
            timeoutMs,
            TimeUnit.MILLISECONDS
        );
        try {
            return ProgressManager.getInstance().runProcess(computation, inner);
        }
        catch (ProcessCanceledException e) {
            if (canceledByTimeout.get()) {
                return null;
            }
            throw e; // canceled not by timeout
        }
        finally {
            cancelProgress.cancel(false);
        }
    }

    public static <T, E extends Throwable> T computeWithLockAndCheckingCanceled(
        Lock lock,
        int timeout,
        TimeUnit timeUnit,
        ThrowingSupplier<T, E> computable
    ) throws E, ProcessCanceledException {
        awaitWithCheckCanceled(lock, timeout, timeUnit);

        try {
            return computable.getWithException();
        }
        finally {
            lock.unlock();
        }
    }

    public static void awaitWithCheckCanceled(CountDownLatch waiter) {
        awaitWithCheckCanceled(() -> waiter.await(10, TimeUnit.MILLISECONDS));
    }

    public static <T> T awaitWithCheckCanceled(Future<T> future) {
        ProgressIndicator indicator = ProgressManager.getInstance().getProgressIndicator();
        return awaitWithCheckCanceled(future, indicator);
    }

    public static <T> T awaitWithCheckCanceled(Future<T> future, @Nullable ProgressIndicator indicator) {
        while (true) {
            checkCancelledEvenWithPCEDisabled(indicator);
            try {
                return future.get(10, TimeUnit.MILLISECONDS);
            }
            catch (TimeoutException | RejectedExecutionException ignore) {
            }
            catch (InterruptedException e) {
                throw new ProcessCanceledException(e);
            }
            catch (Throwable e) {
                Throwable cause = e.getCause();
                if (cause instanceof ProcessCanceledException pce) {
                    throw pce;
                }
                if (cause instanceof CancellationException) {
                    throw new ProcessCanceledException(cause);
                }
                ExceptionUtil.rethrow(e);
            }
        }
    }

    public static void awaitWithCheckCanceled(Lock lock, int timeout, TimeUnit timeUnit) {
        awaitWithCheckCanceled(() -> lock.tryLock(timeout, timeUnit));
    }

    public static void awaitWithCheckCanceled(ThrowingSupplier<Boolean, ? extends Exception> waiter) {
        ProgressIndicator indicator = ProgressManager.getInstance().getProgressIndicator();
        boolean success = false;
        while (!success) {
            checkCancelledEvenWithPCEDisabled(indicator);
            try {
                success = waiter.getWithException();
            }
            catch (Exception e) {
                //noinspection InstanceofCatchParameter
                if (!(e instanceof InterruptedException)) {
                    LOG.warn(e);
                }
                throw new ProcessCanceledException(e);
            }
        }
    }

    /**
     * Use when otherwise a deadlock is possible.
     */
    public static void checkCancelledEvenWithPCEDisabled(@Nullable ProgressIndicator indicator) {
        if (indicator != null && indicator.isCanceled()) {
            indicator.checkCanceled(); // maybe it'll throw with some useful additional information
            throw new ProcessCanceledException();
        }
    }

    public static void awaitWithCheckCanceled(Semaphore semaphore, @Nullable ProgressIndicator indicator) {
        while (!semaphore.waitFor(10)) {
            checkCancelledEvenWithPCEDisabled(indicator);
        }
    }
}
