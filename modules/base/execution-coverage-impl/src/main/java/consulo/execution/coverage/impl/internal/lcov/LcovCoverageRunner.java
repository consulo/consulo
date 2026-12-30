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

import consulo.annotation.component.ExtensionImpl;
import consulo.application.ReadAction;
import consulo.execution.coverage.CoverageEngine;
import consulo.execution.coverage.CoverageRunner;
import consulo.execution.coverage.CoverageSuite;
import consulo.execution.coverage.data.CoverageProjectData;
import consulo.execution.coverage.data.CoverageProjectDataImpl;
import consulo.logging.Logger;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Goes first: the file extension is shared with the runners of single languages, and this one shows the files of all of them.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@ExtensionImpl(id = "lcov", order = "first")
public class LcovCoverageRunner extends CoverageRunner {
    private static final Logger LOG = Logger.getInstance(LcovCoverageRunner.class);

    @Override
    public CoverageProjectData loadCoverageData(File sessionDataFile, @Nullable CoverageSuite baseCoverageSuite) {
        Path file = sessionDataFile.toPath().toAbsolutePath();
        try {
            LcovReport report = LcovReport.read(file);
            Project project = baseCoverageSuite == null ? null : baseCoverageSuite.getProject();
            Map<String, String> paths = new LcovPathResolver(file, getRoots(project)).resolve(report.getPaths());
            return report.toProjectData(paths::get);
        }
        catch (IOException e) {
            LOG.warn("Cannot load " + file, e);
            return new CoverageProjectDataImpl();
        }
    }

    private static List<Path> getRoots(@Nullable Project project) {
        List<Path> roots = new ArrayList<>();
        if (project != null) {
            String basePath = project.getBasePath();
            if (basePath != null) {
                roots.add(Path.of(basePath));
            }
            for (VirtualFile root : ReadAction.compute(() -> ProjectRootManager.getInstance(project).getContentRoots())) {
                roots.add(Path.of(root.getPath()));
            }
        }
        return roots;
    }

    @Override
    public String getPresentableName() {
        return "LCOV";
    }

    @Override
    public String getId() {
        return "lcov";
    }

    @Override
    public String getDataFileExtension() {
        return "info";
    }

    @Override
    public String[] getDataFileExtensions() {
        return new String[]{"info", "lcov"};
    }

    @Override
    public boolean canBeLoaded(Path candidate) {
        return LcovReport.isReport(candidate);
    }

    @Override
    public boolean acceptsCoverageEngine(CoverageEngine engine) {
        return engine instanceof LcovCoverageEngine;
    }
}
