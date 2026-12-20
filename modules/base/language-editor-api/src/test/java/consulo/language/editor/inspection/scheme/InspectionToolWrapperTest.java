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
package consulo.language.editor.inspection.scheme;

import consulo.language.editor.inspection.InspectionToolState;
import consulo.language.editor.inspection.LocalInspectionTool;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author VISTALL
 */
public class InspectionToolWrapperTest {
    private static class State implements InspectionToolState<State> {
        @Override
        public @Nullable State getState() {
            return this;
        }

        @Override
        public void loadState(State state) {
        }
    }

    private static class SlowStateTool extends LocalInspectionTool {
        private final AtomicInteger myCreated = new AtomicInteger();

        @Override
        public InspectionToolState<?> createStateProvider() {
            myCreated.incrementAndGet();
            try {
                // a slow settings object, so that a second caller comes while the first one is still creating it
                Thread.sleep(100);
            }
            catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
            return new State();
        }

        @Override
        public LocalizeValue getGroupDisplayName() {
            return LocalizeValue.empty();
        }

        @Override
        public LocalizeValue getDisplayName() {
            return LocalizeValue.empty();
        }

        @Override
        public HighlightDisplayLevel getDefaultLevel() {
            throw new UnsupportedOperationException();
        }
    }

    /**
     * The settings object is what a test or the settings UI changes and what the highlighting passes read, so a
     * wrapper must never hand out two of them - a change made to the first would be lost.
     */
    @Test
    public void concurrentCallersShareOneSettingsObject() throws Exception {
        SlowStateTool tool = new SlowStateTool();
        LocalInspectionToolWrapper wrapper = new LocalInspectionToolWrapper(tool, new HighlightDisplayKey("slow", "slow"));

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CyclicBarrier barrier = new CyclicBarrier(2);
            Future<InspectionToolState<Object>> first = executor.submit(() -> {
                barrier.await();
                return wrapper.getToolState();
            });
            Future<InspectionToolState<Object>> second = executor.submit(() -> {
                barrier.await();
                return wrapper.getToolState();
            });

            assertThat(second.get()).isSameAs(first.get()).isSameAs(wrapper.getToolState());
            assertThat(tool.myCreated.get()).isEqualTo(1);
        }
        finally {
            executor.shutdownNow();
        }
    }
}
