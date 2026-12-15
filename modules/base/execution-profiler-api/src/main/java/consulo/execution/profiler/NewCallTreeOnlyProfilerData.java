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
package consulo.execution.profiler;

import consulo.execution.profiler.ui.BaseCallStackElementRenderer;

import java.util.List;

/**
 * CPU data made of call stacks only: the call tree, flame graph and method list are built from its stacks.
 * <p>
 * The data holds one tree per metric - e.g. the time spent and the number of invocations of the same capture;
 * the views offer a selector when there is more than one.
 *
 * @author VISTALL
 * @since 2026-10-03
 */
public final class NewCallTreeOnlyProfilerData implements ProfilerData {
    private final List<ProfilerMetricTree> myTrees;
    private final BaseCallStackElementRenderer myRenderer;

    /**
     * A single tree whose values are sample counts ({@link ProfilerValueMetric#SAMPLES}).
     */
    public NewCallTreeOnlyProfilerData(CallTreeBuilder<BaseCallStackElement> builder, BaseCallStackElementRenderer renderer) {
        this(builder, renderer, ProfilerValueMetric.SAMPLES);
    }

    public NewCallTreeOnlyProfilerData(
        CallTreeBuilder<BaseCallStackElement> builder,
        BaseCallStackElementRenderer renderer,
        ProfilerValueMetric metric
    ) {
        this(List.of(new ProfilerMetricTree(metric, builder)), renderer);
    }

    /**
     * @param trees one or more trees, the first is shown initially
     */
    public NewCallTreeOnlyProfilerData(List<ProfilerMetricTree> trees, BaseCallStackElementRenderer renderer) {
        if (trees.isEmpty()) {
            throw new IllegalArgumentException("At least one tree is required");
        }
        myTrees = List.copyOf(trees);
        myRenderer = renderer;
    }

    /**
     * @return the first tree's stacks
     */
    public CallTreeBuilder<BaseCallStackElement> getBuilder() {
        return myTrees.getFirst().builder();
    }

    public List<ProfilerMetricTree> getTrees() {
        return myTrees;
    }

    public BaseCallStackElementRenderer getRenderer() {
        return myRenderer;
    }
}
