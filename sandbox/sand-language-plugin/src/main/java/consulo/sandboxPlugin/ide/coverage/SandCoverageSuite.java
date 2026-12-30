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

import consulo.execution.coverage.BaseCoverageSuite;
import consulo.execution.coverage.CoverageEngine;
import consulo.execution.coverage.CoverageFileProvider;
import consulo.execution.coverage.CoverageRunner;
import consulo.project.Project;

/**
 * @author VISTALL
 * @since 2026-12-30
 */
public class SandCoverageSuite extends BaseCoverageSuite {
    private final CoverageEngine myEngine;

    /**
     * For a suite which is read from the project settings.
     */
    public SandCoverageSuite(CoverageEngine engine) {
        myEngine = engine;
    }

    public SandCoverageSuite(
        CoverageEngine engine,
        CoverageRunner runner,
        String name,
        CoverageFileProvider fileProvider,
        long lastCoverageTimeStamp,
        boolean coverageByTestEnabled,
        Project project
    ) {
        super(name, fileProvider, lastCoverageTimeStamp, coverageByTestEnabled, false, false, runner, project);
        myEngine = engine;
    }

    @Override
    public CoverageEngine getCoverageEngine() {
        return myEngine;
    }
}
