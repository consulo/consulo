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
package consulo.sandboxPlugin.ide.run;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.execution.DefaultExecutionResult;
import consulo.execution.ExecutionResult;
import consulo.execution.action.Location;
import consulo.execution.action.PsiLocation;
import consulo.execution.configuration.RunConfiguration;
import consulo.execution.configuration.RunProfileState;
import consulo.execution.executor.Executor;
import consulo.execution.runner.ExecutionEnvironment;
import consulo.execution.runner.ProgramRunner;
import consulo.execution.test.sm.SMTestRunnerConnectionUtil;
import consulo.execution.test.sm.runner.SMTRunnerConsoleProperties;
import consulo.execution.test.sm.runner.SMTestLocator;
import consulo.execution.ui.console.ConsoleView;
import consulo.language.psi.PsiElement;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.process.ExecutionException;
import consulo.process.NopProcessHandler;
import consulo.process.ProcessOutputType;
import consulo.process.event.ProcessEvent;
import consulo.process.event.ProcessListener;
import consulo.project.Project;
import consulo.sandboxPlugin.ide.coverage.SandCoverageEngine;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * A made-up test run: the messages a test framework prints for the test runner, given out over a few seconds - suites,
 * passing tests with output, a failed comparison, an ignored test - so the test console shows a run as it goes.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public class SandTestRunState implements RunProfileState {
    private static final String FRAMEWORK = "SandTests";

    private static final List<String> MESSAGES = List.of(
        "##teamcity[enteredTheMatrix]",
        "##teamcity[testCount count='6']",
        "##teamcity[testSuiteStarted name='CalculatorTest' locationHint='sand://CalculatorTest']",
        "##teamcity[testStarted name='CalculatorTest.add' locationHint='sand://CalculatorTest.add']",
        "##teamcity[testStdOut name='CalculatorTest.add' out='1 + 2 = 3|n']",
        "##teamcity[testFinished name='CalculatorTest.add' duration='12']",
        "##teamcity[testStarted name='CalculatorTest.divide' locationHint='sand://CalculatorTest.divide']",
        "##teamcity[testFailed name='CalculatorTest.divide' message='expected: <2> but was: <3>' expected='2' actual='3' type='comparisonFailure' details='at sand.CalculatorTest.divide(CalculatorTest.sand:14)|nat sand.Runner.run(Runner.sand:3)|n']",
        "##teamcity[testFinished name='CalculatorTest.divide' duration='7']",
        "##teamcity[testIgnored name='CalculatorTest.power' message='not ready yet']",
        "##teamcity[testSuiteStarted name='CalculatorTest.Nested' locationHint='sand://CalculatorTest.Nested']",
        "##teamcity[testStarted name='CalculatorTest.Nested.zero' locationHint='sand://CalculatorTest.Nested.zero']",
        "##teamcity[testFinished name='CalculatorTest.Nested.zero' duration='3']",
        "##teamcity[testSuiteFinished name='CalculatorTest.Nested']",
        "##teamcity[testSuiteFinished name='CalculatorTest']",
        "##teamcity[testSuiteStarted name='ShapeTest' locationHint='sand://ShapeTest']",
        "##teamcity[testStarted name='ShapeTest.area' locationHint='sand://ShapeTest.area']",
        "##teamcity[testFinished name='ShapeTest.area' duration='21']",
        "##teamcity[testStarted name='ShapeTest.perimeter' locationHint='sand://ShapeTest.perimeter']",
        "##teamcity[testStdErr name='ShapeTest.perimeter' out='a warning of the test|n']",
        "##teamcity[testFinished name='ShapeTest.perimeter' duration='5']",
        "##teamcity[testSuiteFinished name='ShapeTest']"
    );

    static final List<String> TEST_NAMES = List.of(
        "CalculatorTest.add",
        "CalculatorTest.divide",
        "CalculatorTest.Nested.zero",
        "ShapeTest.area",
        "ShapeTest.perimeter"
    );

    private final ExecutionEnvironment myEnvironment;

    public SandTestRunState(ExecutionEnvironment environment) {
        myEnvironment = environment;
    }

    /**
     * A test is where its class is: {@code sand://CalculatorTest.add} at the class {@code CalculatorTest}.
     */
    @RequiredReadAction
    private static List<Location> findLocations(String protocol, String path, Project project, GlobalSearchScope scope) {
        List<Location> locations = new ArrayList<>();
        for (PsiElement sandClass : SandCoverageEngine.findClasses(Set.of(path.split("\\.", 2)[0]), project)) {
            locations.add(PsiLocation.fromPsiElement(sandClass));
        }
        return locations;
    }

    @Override
    public ExecutionResult execute(Executor executor, ProgramRunner runner) throws ExecutionException {
        NopProcessHandler processHandler = new NopProcessHandler();
        RunConfiguration configuration = (RunConfiguration) myEnvironment.getRunProfile();
        SMTRunnerConsoleProperties properties = new SMTRunnerConsoleProperties(configuration, FRAMEWORK, executor) {
            @Override
            public SMTestLocator getTestLocator() {
                return SandTestRunState::findLocations;
            }
        };
        ConsoleView console = SMTestRunnerConnectionUtil.createAndAttachConsole(FRAMEWORK, processHandler, properties);

        processHandler.addProcessListener(new ProcessListener() {
            @Override
            public void startNotified(ProcessEvent event) {
                for (int i = 0; i < MESSAGES.size(); i++) {
                    String message = MESSAGES.get(i);
                    AppExecutorUtil.getAppScheduledExecutorService().schedule(
                        () -> processHandler.notifyTextAvailable(message + "\n", ProcessOutputType.STDOUT),
                        150L * i,
                        TimeUnit.MILLISECONDS
                    );
                }
                AppExecutorUtil.getAppScheduledExecutorService().schedule(processHandler::destroyProcess, 150L * MESSAGES.size(), TimeUnit.MILLISECONDS);
            }
        });
        return new DefaultExecutionResult(console, processHandler);
    }
}
