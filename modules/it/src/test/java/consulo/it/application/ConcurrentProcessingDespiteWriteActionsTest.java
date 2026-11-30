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
package consulo.it.application;

import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.application.internal.ApplicationEx;
import consulo.application.internal.ConcurrentProcessingDespiteWriteActions;
import consulo.application.internal.ProgressIndicatorBase;
import consulo.application.internal.ProgressWrapper;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.it.HeadlessApplicationExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A search over many files runs its processor concurrently and starts over for the files a write action interrupted. The
 * processor of Find in Path gives each occurrence to a consumer which answers "stop" once the search is cancelled - and a write
 * action about to start cancels the attempt the same way. Taken for a real "stop", that ended the whole search with a part of
 * the results and no error.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class ConcurrentProcessingDespiteWriteActionsTest {
    private static final int THINGS = 2000;
    private static final int USAGES_PER_THING = 5;

    @Test
    public void everythingIsProcessedWhileWriteActionsKeepStarting(Application application) throws Exception {
        ApplicationEx applicationEx = (ApplicationEx) application;
        List<Integer> things = IntStream.range(0, THINGS).boxed().toList();
        Set<Integer> processed = ConcurrentHashMap.newKeySet();

        AtomicBoolean searching = new AtomicBoolean(true);
        AtomicInteger writes = new AtomicInteger();
        Thread writer = new Thread(() -> {
            while (searching.get()) {
                WriteAction.run(writes::incrementAndGet);
                LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
            }
        }, "Test Background Writer");

        AtomicBoolean stopped = new AtomicBoolean();
        ProgressIndicator progress = new ProgressIndicatorBase();
        boolean result;
        writer.start();
        try {
            result = ProgressManager.getInstance().runProcess(
                () -> ConcurrentProcessingDespiteWriteActions.process(
                    applicationEx,
                    things,
                    progress,
                    stopped,
                    usagesProcessor(processed),
                    () -> application.runReadAction(() -> {
                    })
                ),
                progress
            );
        }
        finally {
            searching.set(false);
            writer.join(TimeUnit.SECONDS.toMillis(20));
        }

        assertThat(processed).as("processed with " + writes.get() + " write actions started meanwhile").hasSize(THINGS);
        assertThat(result).isTrue();
        assertThat(stopped).isFalse();
        assertThat(writes.get()).as("write actions started during the search").isPositive();
    }

    @Test
    public void processorWhichHasWhatItLookedForStopsTheRest(Application application) {
        ApplicationEx applicationEx = (ApplicationEx) application;
        List<Integer> things = IntStream.range(0, THINGS).boxed().toList();

        AtomicBoolean stopped = new AtomicBoolean();
        ProgressIndicator progress = new ProgressIndicatorBase();
        boolean result = ProgressManager.getInstance().runProcess(
            () -> ConcurrentProcessingDespiteWriteActions.process(
                applicationEx,
                things,
                progress,
                stopped,
                thing -> thing != 42,
                () -> application.runReadAction(() -> {
                })
            ),
            progress
        );

        assertThat(result).isFalse();
        assertThat(stopped).isTrue();
    }

    @Test
    public void callerWithoutProgressRunsUnderTheGivenOne(Application application) {
        ApplicationEx applicationEx = (ApplicationEx) application;
        List<Integer> things = IntStream.range(0, THINGS).boxed().toList();
        Set<Integer> processed = ConcurrentHashMap.newKeySet();

        assertThat(ProgressManager.getInstance().getProgressIndicator()).isNull();
        // a logged error fails the test
        boolean result = ConcurrentProcessingDespiteWriteActions.process(
            applicationEx,
            things,
            new ProgressIndicatorBase(),
            new AtomicBoolean(),
            processed::add,
            () -> application.runReadAction(() -> {
            })
        );

        assertThat(result).isTrue();
        assertThat(processed).hasSize(THINGS);
    }

    /**
     * Like the occurrences of a file: each is given to a consumer inside its own read action, and the consumer answers false
     * when the indicator it runs under is cancelled - as the consumer of the usage view does.
     */
    private static Predicate<Integer> usagesProcessor(Set<Integer> processed) {
        return thing -> {
            for (int usage = 0; usage < USAGES_PER_THING; usage++) {
                boolean goOn = ReadAction.compute(() -> {
                    ProgressIndicator indicator =
                        Objects.requireNonNull(ProgressWrapper.unwrap(ProgressManager.getInstance().getProgressIndicator()));
                    if (indicator.isCanceled()) {
                        return false;
                    }
                    LockSupport.parkNanos(TimeUnit.MICROSECONDS.toNanos(100));
                    return !indicator.isCanceled();
                });
                if (!goOn) {
                    return false;
                }
            }
            processed.add(thing);
            return true;
        };
    }
}
