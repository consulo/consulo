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
package consulo.lsp.ide.impl.internal.test;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.TopicImpl;
import consulo.application.ReadAction;
import consulo.execution.ExecutionManager;
import consulo.execution.action.Location;
import consulo.execution.test.CompositePrintable;
import consulo.execution.test.Printable;
import consulo.execution.test.Printer;
import consulo.execution.test.sm.runner.SMTRunnerEventsAdapter;
import consulo.execution.test.sm.runner.SMTestProxy;
import consulo.execution.test.sm.ui.BaseSMTRunnerConsoleView;
import consulo.execution.test.stacktrace.DiffHyperlink;
import consulo.execution.ui.RunContentDescriptor;
import consulo.execution.ui.console.ConsoleViewContentType;
import consulo.execution.ui.console.HyperlinkInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.lsp.server.LspClients;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.impl.internal.document.LspLocations;
import consulo.project.Project;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The test runs of a project as they go: each test and suite - where it sits in the tree and in the sources, how it
 * ended, what it printed and why it failed - goes to the client as {@code consulo/test/event}, so it can show the run in
 * its own test views. The events are sent in order from the queue the output of the tests is printed on, where the
 * sources of a test are looked up too.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@TopicImpl(ComponentScope.PROJECT)
public class LspTestEventsForwarder extends SMTRunnerEventsAdapter {
    public static final String METHOD = "consulo/test/event";

    private static final AtomicInteger ourNextRunId = new AtomicInteger();

    private final Project myProject;
    private final LspClients myClients;

    /**
     * The runs going on, by the root of their tests. Changed on the UI thread only, where the events come.
     */
    private final Map<SMTestProxy.SMRootTestProxy, Run> myRuns = new IdentityHashMap<>();

    @Inject
    public LspTestEventsForwarder(Project project, LspClients clients) {
        myProject = project;
        myClients = clients;
    }

    @Override
    public void onTestingStarted(SMTestProxy.SMRootTestProxy testsRoot) {
        Run run = new Run(ourNextRunId.incrementAndGet());
        myRuns.put(testsRoot, run);

        Map<String, Object> params = params(run, "runStarted");
        String name = findRunName(testsRoot);
        if (name != null) {
            params.put("name", name);
        }
        queue(() -> send(params));
    }

    @Override
    public void onTestingFinished(SMTestProxy.SMRootTestProxy testsRoot) {
        Run run = myRuns.remove(testsRoot);
        if (run != null) {
            Map<String, Object> params = params(run, "runFinished");
            queue(() -> send(params));
        }
    }

    @Override
    public void onSuiteStarted(SMTestProxy suite) {
        sendNode(suite, "started");
    }

    @Override
    public void onTestStarted(SMTestProxy test) {
        sendNode(test, "started");
    }

    @Override
    public void onTestFinished(SMTestProxy test) {
        // an ignored test counts as a defect too
        sendResult(test, test.isIgnored() ? "skipped" : test.isDefect() ? "failed" : "passed");
    }

    @Override
    public void onTestIgnored(SMTestProxy test) {
        sendResult(test, "skipped");
    }

    private void sendNode(SMTestProxy proxy, String type) {
        Run run = findRun(proxy);
        if (run == null) {
            return;
        }
        Map<String, Object> params = params(run, type);
        describe(run, proxy, params);
        queue(() -> {
            locate(run, proxy, params);
            send(params);
        });
    }

    private void sendResult(SMTestProxy test, String result) {
        Run run = findRun(test);
        if (run == null) {
            return;
        }
        Map<String, Object> params = params(run, "finished");
        describe(run, test, params);
        params.put("result", result);
        Long duration = test.getDuration();
        if (duration != null) {
            params.put("duration", duration);
        }
        DiffHyperlink diff = test.getDiffViewerProvider();
        if (diff != null) {
            params.put("expected", diff.getLeft());
            params.put("actual", diff.getRight());
        }

        // the output and the failure of a test are printed on the queue of the test output, before this is sent from it
        OutputCollector output = new OutputCollector();
        test.printOwnPrintablesOn(output);
        queue(() -> {
            locate(run, test, params);
            params.put("output", output.myText.toString());
            if (!output.myErrorText.isEmpty()) {
                params.put("message", output.myErrorText.toString().strip());
            }
            send(params);
        });
    }

    private void describe(Run run, SMTestProxy proxy, Map<String, Object> params) {
        params.put("test", run.idOf(proxy));
        SMTestProxy parent = proxy.getParent();
        if (parent != null && !(parent instanceof SMTestProxy.SMRootTestProxy)) {
            params.put("parent", run.idOf(parent));
        }
        params.put("label", proxy.getPresentableName());
        params.put("suite", proxy.isSuite());
    }

    /**
     * Where the test is in the sources, sent with the first event of the test only - the client keeps it.
     */
    private void locate(Run run, SMTestProxy proxy, Map<String, Object> params) {
        if (proxy.getLocationUrl() == null || !run.myLocated.add(proxy)) {
            return;
        }
        consulo.lsp.server.impl.internal.protocol.Location location = ReadAction.compute(() -> {
            if (myProject.isDisposed()) {
                return null;
            }
            Location<?> testLocation = proxy.getLocation(myProject, GlobalSearchScope.allScope(myProject));
            PsiElement element = testLocation == null ? null : testLocation.getPsiElement();
            return element == null || !element.isValid() ? null : LspLocations.toLocation(element);
        });
        if (location != null) {
            params.put("uri", location.uri);
            params.put("range", location.range);
        }
    }

    /**
     * After what the queue of the test output already has - the output of the tests that came before.
     */
    private static void queue(Runnable runnable) {
        CompositePrintable.invokeInAlarm(runnable, false);
    }

    private @Nullable Run findRun(SMTestProxy proxy) {
        SMTestProxy current = proxy;
        while (current != null && !(current instanceof SMTestProxy.SMRootTestProxy)) {
            current = current.getParent();
        }
        return current == null ? null : myRuns.get((SMTestProxy.SMRootTestProxy) current);
    }

    private @Nullable String findRunName(SMTestProxy.SMRootTestProxy testsRoot) {
        for (RunContentDescriptor descriptor : ExecutionManager.getInstance(myProject).getContentManager().getAllDescriptors()) {
            if (descriptor.getExecutionConsole() instanceof BaseSMTRunnerConsoleView console
                && console.getResultsViewer().getTestsRootNode() == testsRoot) {
                return descriptor.getDisplayName();
            }
        }
        return testsRoot.getPresentation();
    }

    private static Map<String, Object> params(Run run, String type) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("run", run.myId);
        params.put("type", type);
        return params;
    }

    private void send(Map<String, Object> params) {
        LspRequestContext context = myClients.find(myProject);
        if (context != null) {
            context.notify(METHOD, params);
        }
    }

    private static final class Run {
        private final int myId;
        private final Map<SMTestProxy, String> myTestIds = new IdentityHashMap<>();
        /**
         * The tests whose place in the sources was sent - changed on the queue of the test output only.
         */
        private final Set<SMTestProxy> myLocated = Collections.newSetFromMap(new IdentityHashMap<>());

        private Run(int id) {
            myId = id;
        }

        private String idOf(SMTestProxy proxy) {
            return myTestIds.computeIfAbsent(proxy, it -> String.valueOf(myTestIds.size() + 1));
        }
    }

    /**
     * What a test printed, and apart from it what it printed as errors - the message and the stack trace of a failure.
     */
    private static final class OutputCollector implements Printer {
        private final StringBuilder myText = new StringBuilder();
        private final StringBuilder myErrorText = new StringBuilder();

        @Override
        public void print(String text, ConsoleViewContentType contentType) {
            myText.append(text);
            if (contentType == ConsoleViewContentType.ERROR_OUTPUT) {
                myErrorText.append(text);
            }
        }

        @Override
        public void onNewAvailable(Printable printable) {
            printable.printOn(this);
        }

        @Override
        public void printHyperlink(String text, HyperlinkInfo info) {
            myText.append(text);
        }

        @Override
        public void mark() {
        }
    }
}
