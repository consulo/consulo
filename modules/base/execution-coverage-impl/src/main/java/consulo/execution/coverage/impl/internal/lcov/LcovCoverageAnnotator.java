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
package consulo.execution.coverage.impl.internal.lcov;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.execution.coverage.SimpleCoverageAnnotator;
import consulo.project.Project;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/**
 * @author VISTALL
 * @since 2026-12-31
 */
@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
public class LcovCoverageAnnotator extends SimpleCoverageAnnotator {
    @Inject
    public LcovCoverageAnnotator(Project project) {
        super(project);
    }

    public static LcovCoverageAnnotator getInstance(Project project) {
        return project.getInstance(LcovCoverageAnnotator.class);
    }
}
