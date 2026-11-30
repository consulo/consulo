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
package consulo.application.internal;

import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.util.concurrent.JobLauncher;
import consulo.component.ProcessCanceledException;
import consulo.logging.Logger;
import consulo.util.collection.ContainerUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/**
 * Runs a processor for each of the given things concurrently, in read actions the processor takes itself. When a write action
 * is requested all the threads stop, the write action runs, and the things which were not processed to the end are processed
 * again - so the processor must be as idempotent as possible.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public final class ConcurrentProcessingDespiteWriteActions {
    private static final Logger LOG = Logger.getInstance(ConcurrentProcessingDespiteWriteActions.class);

    private ConcurrentProcessingDespiteWriteActions() {
    }

    /**
     * @param stopped              set when the processor returned false for one of the things
     * @param waitForWriteAction   called when some things were not processed because of a write action: returns when it is
     *                             finished
     * @return false when the processor returned false for one of the things, and the rest of them were not processed
     */
    public static <T> boolean process(
        ApplicationEx app,
        List<? extends T> things,
        ProgressIndicator progress,
        AtomicBoolean stopped,
        Predicate<? super T> localProcessor,
        Runnable waitForWriteAction
    ) {
        if (!app.isDispatchThread()) {
            ProgressIndicator current = ProgressManager.getInstance().getProgressIndicator();
            if (current == null) {
                // the caller runs under no progress, and the given one was made for this search alone
                return ProgressManager.getInstance()
                    .runProcess(() -> process(app, things, progress, stopped, localProcessor, waitForWriteAction), progress);
            }
            if (ProgressWrapper.unwrapAll(current) != ProgressWrapper.unwrapAll(progress)) {
                LOG.error("Must be executed under progress indicator: " + progress + ". Please see e.g. ProgressManager.runProcess()");
            }
        }
        List<? extends T> remaining = things;
        List<T> processedThings = Collections.synchronizedList(new ArrayList<>(things.size()));
        while (true) {
            ProgressManager.checkCanceled();
            ProgressIndicator wrapper = new SensitiveProgressWrapper(progress);
            processedThings.clear();
            AtomicBoolean processorCanceled = new AtomicBoolean();
            List<? extends T> current = remaining;
            if (app.isWriteAccessAllowed() || app.isReadAccessAllowed() && app.isWriteActionPending()) {
                // no point in processing in separate threads - they are doomed to fail to obtain read action anyway
                // do not wrap in impatient reader because every read action inside would trigger AU.CRRAE
                processorCanceled.set(!ContainerUtil.process(current, localProcessor));
                if (processorCanceled.get()) {
                    stopped.set(true);
                }
                processedThings.addAll(current);
            }
            else {
                // nothing runs while a write action is pending - there is no read action to get; a write action which starts
                // later cancels the wrapper, and with it every thread
                ProgressIndicatorUtils.runActionAndCancelBeforeWrite(
                    app,
                    wrapper::cancel,
                    () -> processConcurrently(app, current, progress, wrapper, stopped, localProcessor, processedThings, processorCanceled)
                );
            }
            if (processorCanceled.get()) {
                return false;
            }

            if (processedThings.size() == current.size()) {
                break;
            }
            // we failed to run read action in job launcher thread
            // run read action in our thread instead to wait for a write action to complete and resume parallel processing
            waitForWriteAction.run();
            Set<T> notProcessed = new HashSet<>(current);
            synchronized (processedThings) {
                processedThings.forEach(notProcessed::remove);
            }
            remaining = new ArrayList<>(notProcessed);
        }
        return true;
    }

    /**
     * The threads of an attempt run under wrappers of its indicator: the one of the attempt is cancelled by a write action, the
     * ones over it by the job launcher when one of the threads fails.
     */
    private static boolean isAttemptCanceled(ProgressIndicator wrapper) {
        if (wrapper.isCanceled()) {
            return true;
        }
        ProgressIndicator current = ProgressManager.getInstance().getProgressIndicator();
        return current != null && current.isCanceled();
    }

    private static <T> void processConcurrently(
        ApplicationEx app,
        List<? extends T> things,
        ProgressIndicator progress,
        ProgressIndicator wrapper,
        AtomicBoolean stopped,
        Predicate<? super T> localProcessor,
        List<T> processedThings,
        AtomicBoolean processorCanceled
    ) {
        AtomicBoolean someTaskFailed = new AtomicBoolean();
        Predicate<T> processor = thing -> {
            ProgressManager.checkCanceled();
            // optimisation: avoid unnecessary processing if it's doomed to fail because some other task has failed already,
            // and bail out of fork/join task as soon as possible
            if (someTaskFailed.get()) {
                return false;
            }
            try {
                // wrap in unconditional impatient reader to bail early at write action start,
                // regardless of whether was called from highlighting (already impatient-wrapped) or Find Usages action
                app.executeByImpatientReader(() -> {
                    if (localProcessor.test(thing)) {
                        processedThings.add(thing);
                    }
                    else if (!progress.isCanceled() && isAttemptCanceled(wrapper)) {
                        // a write action is about to start, or another thread has failed to get its read action, and that
                        // is what the processor took for a cancelled search: it gave up in the middle of the thing, not
                        // because it has all it looked for
                        throw new ProcessCanceledException();
                    }
                    else {
                        stopped.set(true);
                    }
                });
            }
            catch (ProcessCanceledException e) {
                someTaskFailed.set(true);
                throw e;
            }
            return !stopped.get();
        };
        // try to run parallel read actions but fail as soon as possible
        try {
            JobLauncher.getInstance().invokeConcurrentlyUnderProgress(things, wrapper, processor);
            processorCanceled.set(stopped.get());
        }
        catch (ProcessCanceledException e) {
            // we can be interrupted by wrapper (means write action is about to start) or by genuine exception in progress
            progress.checkCanceled();
        }
    }
}
