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

import consulo.annotation.component.ExtensionImpl;
import consulo.execution.configuration.ConfigurationInfoProvider;
import consulo.execution.configuration.RunProfile;
import consulo.execution.configuration.RunnerSettings;
import consulo.execution.coverage.CoverageExecutor;
import consulo.execution.coverage.CoverageRunnerData;
import consulo.execution.runner.DefaultProgramRunner;
import consulo.sandboxPlugin.ide.run.SandConfiguration;
import consulo.sandboxPlugin.ide.run.SandExecutableConfiguration;

/**
 * @author VISTALL
 * @since 2026-12-30
 */
@ExtensionImpl
public class SandCoverageProgramRunner extends DefaultProgramRunner {
    @Override
    public String getRunnerId() {
        return "SandCoverageRunner";
    }

    @Override
    public boolean canRun(String executorId, RunProfile profile) {
        return CoverageExecutor.EXECUTOR_ID.equals(executorId)
            && (profile instanceof SandConfiguration || profile instanceof SandExecutableConfiguration);
    }

    @Override
    public RunnerSettings createConfigurationData(ConfigurationInfoProvider settingsProvider) {
        return new CoverageRunnerData();
    }
}
