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
package consulo.execution.test.sm.ui;

import consulo.application.Application;
import consulo.execution.test.AbstractTestProxy;
import consulo.execution.test.HyperLink;
import consulo.execution.test.TestConsoleProperties;
import consulo.execution.test.TestFrameworkRunningModel;
import consulo.execution.test.sm.SMRunnerUtil;
import consulo.execution.test.sm.runner.SMTestProxy;
import consulo.execution.test.ui.BaseTestsOutputConsoleView;
import consulo.execution.ui.console.ConsoleViewContentType;
import consulo.execution.ui.console.HyperlinkInfo;
import consulo.process.ProcessHandler;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.Lists;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The console of a test run, whatever draws its results: the output of the run printed for the test selected in the
 * results, the processes it is attached to told to its listeners.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public abstract class BaseSMTRunnerConsoleView extends BaseTestsOutputConsoleView {
    private final List<AttachToProcessListener> myAttachToProcessListeners = Lists.newLockFreeCopyOnWriteList();

    protected BaseSMTRunnerConsoleView(TestConsoleProperties consoleProperties, @Nullable AbstractTestProxy unboundOutputRoot) {
        super(consoleProperties, unboundOutputRoot);
    }

    /**
     * @return the results the events of the run go to
     */
    public abstract SMTestRunnerResultsViewer getResultsViewer();

    /**
     * Prints the output of a test when it is selected in the results.
     */
    protected void installPrintingOfSelectedTest() {
        getResultsViewer().addEventsListener(new TestResultsViewer.SMEventsAdapter() {
            @Override
            @RequiredUIAccess
            public void onSelected(
                @Nullable SMTestProxy selectedTestProxy,
                TestResultsViewer viewer,
                TestFrameworkRunningModel model
            ) {
                if (selectedTestProxy == null) {
                    return;
                }

                // print selected content
                SMRunnerUtil.runInEventDispatchThread(
                    () -> getPrinter().updateOnTestSelected(selectedTestProxy),
                    Application.get().getNoneModalityState()
                );
            }
        });
    }

    /**
     * Prints a given string of a given type on the root node.
     * Note: it's a permanent printing, as opposed to calling the same method on {@link #getConsole()} instance.
     *
     * @param s           given string
     * @param contentType given type
     */
    @Override
    public void print(String s, ConsoleViewContentType contentType) {
        getResultsViewer().getRoot().addLast(printer -> printer.print(s, contentType));
    }

    /**
     * Prints a given hyperlink on the root node.
     * Note: it's a permanent printing, as opposed to calling the same method on {@link #getConsole()} instance.
     *
     * @param hyperlinkText hyperlink text
     * @param info          HyperlinkInfo
     */
    @Override
    public void printHyperlink(String hyperlinkText, HyperlinkInfo info) {
        getResultsViewer().getRoot().addLast(new HyperLink(hyperlinkText, info));
    }

    @Override
    public void attachToProcess(ProcessHandler processHandler) {
        super.attachToProcess(processHandler);
        for (AttachToProcessListener listener : myAttachToProcessListeners) {
            listener.onAttachToProcess(processHandler);
        }
    }

    public void addAttachToProcessListener(AttachToProcessListener listener) {
        myAttachToProcessListeners.add(listener);
    }

    public void remoteAttachToProcessListener(AttachToProcessListener listener) {
        myAttachToProcessListeners.remove(listener);
    }

    @Override
    public void dispose() {
        myAttachToProcessListeners.clear();
        super.dispose();
    }
}
