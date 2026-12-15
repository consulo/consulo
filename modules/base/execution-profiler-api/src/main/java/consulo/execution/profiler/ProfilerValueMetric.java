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

import consulo.localize.LocalizeValue;

import java.util.Locale;
import java.util.function.LongFunction;

/**
 * What the values of a call tree's stacks measure ({@link Stack#getValue()}): the name the views show
 * for the tree and how a value is written in the Total / Self columns, the flame graph and the method list.
 *
 * @param id        stable id of the metric
 * @param name      the metric's name - the selector entry when the data has several trees
 * @param formatter writes a value, e.g. a duration with its unit
 * @author VISTALL
 * @since 2026-12-15
 */
public record ProfilerValueMetric(String id, LocalizeValue name, LongFunction<String> formatter) {
    /**
     * Each value is a number of samples - the metric of the data built without one.
     */
    public static final ProfilerValueMetric SAMPLES =
        new ProfilerValueMetric("samples", LocalizeValue.localizeTODO("Samples"), value -> String.format(Locale.ROOT, "%,d", value));

    public String format(long value) {
        return formatter.apply(value);
    }
}
