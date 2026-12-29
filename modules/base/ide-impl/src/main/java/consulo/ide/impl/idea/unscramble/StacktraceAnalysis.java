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
package consulo.ide.impl.idea.unscramble;

import consulo.application.progress.ProgressBuilderFactory;
import consulo.component.ProcessCanceledException;
import consulo.execution.icon.ExecutionIconGroup;
import consulo.execution.unscramble.AnalyzeStacktraceUtil;
import consulo.execution.unscramble.StacktraceAnalyzer;
import consulo.execution.unscramble.ThreadDumpConsoleFactory;
import consulo.execution.unscramble.ThreadState;
import consulo.execution.unscramble.UnscrambleSupport;
import consulo.ide.localize.IdeLocalize;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;

/**
 * Unscrambles a stack trace, finds out what it is of, and shows it in a console of its own.
 *
 * @param unscrambler null when the stack trace is readable as it is
 * @param logFile     the file the unscrambler reads the names from
 * @author VISTALL
 * @since 2026-12-29
 */
record StacktraceAnalysis(
    StacktraceAnalyzer analyzer,
    @Nullable UnscrambleSupport unscrambler,
    String logFile,
    String stacktrace
) {
    private static final Logger LOG = Logger.getInstance(StacktraceAnalysis.class);

    private record Result(String title, @Nullable Image icon, String text, List<ThreadState> threads) {
    }

    /**
     * @param onUnreadable called on the UI thread when the unscrambler can not read the stack trace
     */
    @RequiredUIAccess
    void start(Project project, @RequiredUIAccess Runnable onUnreadable) {
        UIAccess uiAccess = UIAccess.current();
        // an unscrambler reads its log file
        project.getApplication().getInstance(ProgressBuilderFactory.class)
            .newProgressBuilder(project, IdeLocalize.unscrambleDialogTitle())
            .cancelable()
            .execute(uiAccess, () -> Coroutine.first(CodeExecution.<Object, @Nullable Result>apply(ignored -> analyze(project))))
            .whenCompleteAsync((result, error) -> {
                if (error != null) {
                    handleError(error);
                }
                else if (project.isDisposed()) {
                    return;
                }
                else if (result == null) {
                    onUnreadable.run();
                }
                else {
                    show(project, result);
                }
            }, uiAccess);
    }

    private static void handleError(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        if (!(cause instanceof ProcessCanceledException) && !(cause instanceof CancellationException)) {
            LOG.error(cause);
        }
    }

    private @Nullable Result analyze(Project project) {
        String text = unscrambler == null ? stacktrace : unscrambler.unscramble(project, stacktrace, logFile);
        if (text == null) {
            return null;
        }

        List<ThreadState> threads = analyzer.parseAsThreadDump(text);
        if (threads.stream().anyMatch(ThreadState::isDeadlocked)) {
            return new Result(IdeLocalize.unscrambleUnscrambledDeadlockTab().get(), ExecutionIconGroup.actionKillprocess(), text, threads);
        }
        if (!threads.isEmpty()) {
            return new Result(IdeLocalize.unscrambleUnscrambledThreaddumpTab().get(), PlatformIconGroup.actionsDump(), text, threads);
        }
        String exception = analyzer.parseAsException(text);
        if (exception != null) {
            return new Result(exception, PlatformIconGroup.actionsLightning(), text, threads);
        }
        return new Result(IdeLocalize.unscrambleUnscrambledStacktraceTab().get(), null, text, threads);
    }

    @RequiredUIAccess
    private static void show(Project project, Result result) {
        AnalyzeStacktraceUtil.addConsole(
            project,
            result.threads().size() > 1 ? new ThreadDumpConsoleFactory(project, result.threads()) : null,
            result.title(),
            result.text(),
            result.icon()
        );
    }
}
