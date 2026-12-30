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
package consulo.sandboxPlugin.ide.coverage;

import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.execution.ExecutionResult;
import consulo.execution.configuration.RunConfigurationBase;
import consulo.execution.configuration.RunProfileState;
import consulo.execution.coverage.CoverageEnabledConfiguration;
import consulo.execution.coverage.CoverageHelper;
import consulo.execution.executor.Executor;
import consulo.execution.runner.ExecutionEnvironment;
import consulo.execution.runner.ProgramRunner;
import consulo.logging.Logger;
import consulo.process.ExecutionException;
import consulo.process.ProcessHandler;
import consulo.process.event.ProcessEvent;
import consulo.process.event.ProcessListener;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Runs another state, and records the coverage when its process is about to end.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
public class SandCoverageRunState implements RunProfileState {
    private static final Logger LOG = Logger.getInstance(SandCoverageRunState.class);

    private final ExecutionEnvironment myEnvironment;
    private final RunProfileState myDelegate;
    private final @Nullable String myIncludePattern;
    private final List<String> myTestNames;
    private final boolean myEndless;

    /**
     * @param endless the process of the delegate does not end by itself
     */
    public SandCoverageRunState(
        ExecutionEnvironment environment,
        RunProfileState delegate,
        @Nullable String includePattern,
        List<String> testNames,
        boolean endless
    ) {
        myEnvironment = environment;
        myDelegate = delegate;
        myIncludePattern = includePattern;
        myTestNames = testNames;
        myEndless = endless;
    }

    @Override
    public @Nullable ExecutionResult execute(Executor executor, ProgramRunner runner) throws ExecutionException {
        ExecutionResult result = myDelegate.execute(executor, runner);
        ProcessHandler processHandler = result == null ? null : result.getProcessHandler();
        if (processHandler == null) {
            return result;
        }

        RunConfigurationBase configuration = (RunConfigurationBase) myEnvironment.getRunProfile();
        CoverageHelper.attachToProcess(configuration, processHandler, myEnvironment.getRunnerSettings());
        Path dataFile = Path.of(CoverageEnabledConfiguration.getOrCreate(configuration).getCoverageFilePath());

        processHandler.addProcessListener(new ProcessListener() {
            @Override
            public void startNotified(ProcessEvent event) {
                if (myEndless) {
                    AppExecutorUtil.getAppScheduledExecutorService().schedule(processHandler::destroyProcess, 500, TimeUnit.MILLISECONDS);
                }
            }

            @Override
            public void processWillTerminate(ProcessEvent event, boolean willBeDestroyed) {
                try {
                    SandCoverageRecorder.record(configuration.getProject(), dataFile, myIncludePattern, myTestNames);
                }
                catch (IOException e) {
                    LOG.warn("Cannot record " + dataFile, e);
                }
            }
        });
        return result;
    }
}
