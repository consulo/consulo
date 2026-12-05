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
package consulo.execution.test.impl.internal.ui;

import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

/**
 * The text of the status line of a test run - how many tests ran, failed and were ignored - whatever draws it.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public final class TestStatusText {
    public enum Style {
        REGULAR,
        ERROR,
        IGNORED,
        GRAY
    }

    @FunctionalInterface
    public interface Sink {
        void append(String text, Style style);
    }

    private TestStatusText() {
    }

    public static void format(
        int testsTotal,
        int finishedTestsCount,
        int failuresCount,
        int ignoredTestsCount,
        @Nullable Long duration,
        long endTime,
        Sink sink
    ) {
        if (testsTotal == 0) {
            return;
        }
        if (duration == null || endTime == 0) {
            sink.append(
                finishedTestsCount + " of " + getTestsTotalMessage(testsTotal) + (failuresCount + ignoredTestsCount > 0 ? ": " : ""),
                Style.REGULAR
            );
            appendFailuresAndIgnores(failuresCount, ignoredTestsCount, sink);
            return;
        }
        String result = "";
        if (finishedTestsCount == testsTotal) {
            if (testsTotal > 1
                && (failuresCount == 0 && ignoredTestsCount == 0 || failuresCount == testsTotal || ignoredTestsCount == testsTotal)) {
                result = "All ";
            }
        }
        else {
            result = "Stopped. " + finishedTestsCount + " of ";
        }

        result += getTestsTotalMessage(testsTotal);

        if (failuresCount == 0 && ignoredTestsCount == 0) {
            sink.append(result + " passed", Style.REGULAR);
        }
        else if (failuresCount == finishedTestsCount) {
            sink.append(result + " failed", Style.ERROR);
        }
        else if (ignoredTestsCount == finishedTestsCount) {
            sink.append(result + " ignored", Style.IGNORED);
        }
        else {
            sink.append(result + " done: ", Style.REGULAR);
            appendFailuresAndIgnores(failuresCount, ignoredTestsCount, sink);
        }
        sink.append(" – " + StringUtil.formatDuration(duration), Style.GRAY);
    }

    private static String getTestsTotalMessage(int testsTotal) {
        return testsTotal + " test" + (testsTotal > 1 ? "s" : "");
    }

    private static void appendFailuresAndIgnores(int failuresCount, int ignoredTestsCount, Sink sink) {
        if (failuresCount > 0) {
            sink.append(failuresCount + " failed", Style.ERROR);
        }
        if (ignoredTestsCount > 0) {
            if (failuresCount > 0) {
                sink.append(", ", Style.ERROR);
            }
            sink.append(ignoredTestsCount + " ignored", Style.IGNORED);
        }
    }
}
