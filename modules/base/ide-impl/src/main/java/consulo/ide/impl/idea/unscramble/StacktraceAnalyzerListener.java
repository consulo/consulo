/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

import consulo.application.Application;
import consulo.execution.unscramble.StacktraceAnalyzer;
import consulo.ide.impl.idea.openapi.application.ex.ClipboardAnalyzeListener;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

/**
 * Shows a stack trace which was copied outside, the way the dialog would do with what was chosen in it the last time.
 *
 * @author Konstantin Bulenkov
 */
public class StacktraceAnalyzerListener extends ClipboardAnalyzeListener<StacktraceAnalyzer> {
    private final Application myApplication;
    private final UnscrambleManager myUnscrambleManager;

    public StacktraceAnalyzerListener(Application application, UnscrambleManager unscrambleManager) {
        myApplication = application;
        myUnscrambleManager = unscrambleManager;
    }

    @RequiredUIAccess
    @Override
    protected void handle(Project project, String value, StacktraceAnalyzer stacktraceAnalyzer) {
        new StacktraceAnalysis(
            stacktraceAnalyzer,
            myUnscrambleManager.getLastUnscrambler(stacktraceAnalyzer),
            myUnscrambleManager.getLastLogFile(),
            stacktraceAnalyzer.normalizeStacktrace(StringUtil.convertLineSeparators(value))
        ).start(project, () -> {
            // nobody asked for this analysis, so nobody is told that it failed
        });
    }

    @Override
    public @Nullable StacktraceAnalyzer canHandle(String value) {
        for (StacktraceAnalyzer stacktraceAnalyzer : myApplication.getExtensionList(StacktraceAnalyzer.class)) {
            if (stacktraceAnalyzer.isStacktrace(value)) {
                return stacktraceAnalyzer;
            }
        }
        return null;
    }
}
