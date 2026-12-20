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

import consulo.application.constraint.BaseConstrainedExecution;
import consulo.application.constraint.ConstrainedExecution;
import consulo.it.HeadlessApplicationExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A constraint whose context is lost again by the time its scheduled callback runs - as smart mode is when scanning
 * starts while the smart mode queue is being run - is waited for once more, without an error.
 *
 * @author VISTALL
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class ConstrainedExecutionRescheduleTest {
    private static class FlickeringConstraint implements ConstrainedExecution.ContextConstraint {
        private final Deque<Runnable> myQueue = new ArrayDeque<>();
        private boolean myCorrect;

        @Override
        public boolean isCorrectContext() {
            return myCorrect;
        }

        @Override
        public void schedule(Runnable runnable) {
            myQueue.add(runnable);
        }

        /**
         * Runs what is waiting now; what gets scheduled meanwhile waits for the next round.
         */
        void runQueue(boolean correct) {
            myCorrect = correct;
            List<Runnable> waiting = new ArrayList<>(myQueue);
            myQueue.clear();
            waiting.forEach(Runnable::run);
        }

        @Override
        public String toString() {
            return "flickering";
        }
    }

    @Test
    public void callbackOutsideTheContextWaitsAgain() {
        FlickeringConstraint constraint = new FlickeringConstraint();
        AtomicInteger runs = new AtomicInteger();

        BaseConstrainedExecution.scheduleWithinConstraints(runs::incrementAndGet, null, new ConstrainedExecution.ContextConstraint[]{constraint});
        assertThat(runs.get()).isZero();

        // the queue is run, but the context is gone again before the callback gets its turn
        constraint.runQueue(false);
        assertThat(runs.get()).isZero();

        constraint.runQueue(true);
        assertThat(runs.get()).isEqualTo(1);
    }
}
