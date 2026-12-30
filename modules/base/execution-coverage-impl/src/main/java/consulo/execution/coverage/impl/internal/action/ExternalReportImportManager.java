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
package consulo.execution.coverage.impl.internal.action;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.progress.ProgressBuilderFactory;
import consulo.execution.coverage.CoverageDataManager;
import consulo.execution.coverage.CoverageEngine;
import consulo.execution.coverage.CoverageRunner;
import consulo.execution.coverage.CoverageSuite;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.DefaultCoverageFileProvider;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.fileChooser.FileChooser;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.project.Project;
import consulo.ui.MessageBoxes;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Coverage reports which were made outside of the ide, by a build or on a build server.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
public class ExternalReportImportManager {
    public static final String DIFFERENT_ENGINES_MESSAGE_ID = "coverage.different.engines";

    private final Project myProject;
    private final CoverageDataManager myCoverageManager;
    private final ProgressBuilderFactory myProgressBuilderFactory;

    @Inject
    public ExternalReportImportManager(
        Project project,
        CoverageDataManager coverageManager,
        ProgressBuilderFactory progressBuilderFactory
    ) {
        myProject = project;
        myCoverageManager = coverageManager;
        myProgressBuilderFactory = progressBuilderFactory;
    }

    public static ExternalReportImportManager getInstance(Project project) {
        return project.getInstance(ExternalReportImportManager.class);
    }

    static boolean isOfOneEngine(Iterable<CoverageSuite> suites) {
        Set<CoverageEngine> engines = new HashSet<>();
        for (CoverageSuite suite : suites) {
            engines.add(suite.getCoverageEngine());
        }
        return engines.size() <= 1;
    }

    public static @Nullable CoverageRunner findRunner(VirtualFile file) {
        String extension = file.getExtension();
        if (extension == null || file.isDirectory()) {
            return null;
        }
        return Application.get().getExtensionPoint(CoverageRunner.class).findFirstSafe(
            runner -> List.of(runner.getDataFileExtensions()).contains(extension) && runner.canBeLoaded(Path.of(file.getPath()))
        );
    }

    /**
     * Asks for files, and makes their suites known to the project without showing them.
     *
     * @return empty if the user has cancelled
     */
    @RequiredUIAccess
    public CompletableFuture<List<CoverageSuite>> chooseReports() {
        FileChooserDescriptor descriptor = new FileChooserDescriptor(true, false, false, false, false, true) {
            @RequiredUIAccess
            @Override
            public boolean isFileSelectable(VirtualFile file) {
                return findRunner(file) != null;
            }
        };
        return FileChooser.chooseFiles(descriptor, myProject, null).handleAsync(
            (files, error) -> files == null ? List.<CoverageSuite>of() : importReports(List.of(files)),
            UIAccess.current()
        );
    }

    /**
     * @return the suites of the files some runner can read
     */
    public List<CoverageSuite> importReports(List<VirtualFile> files) {
        List<CoverageSuite> suites = new ArrayList<>();
        for (VirtualFile file : files) {
            CoverageRunner runner = findRunner(file);
            if (runner != null) {
                suites.add(myCoverageManager.addExternalCoverageSuite(
                    file.getName(),
                    file.getTimeStamp(),
                    runner,
                    new DefaultCoverageFileProvider(file.getPath())
                ));
            }
        }
        return suites;
    }

    @RequiredUIAccess
    public void chooseAndOpenReports() {
        chooseReports().whenCompleteAsync((suites, error) -> {
            if (suites != null && !suites.isEmpty()) {
                openSuites(suites);
            }
        }, UIAccess.current());
    }

    /**
     * Shows the suites instead of the active ones. The files may be large, so they are read before that.
     */
    @RequiredUIAccess
    public CompletableFuture<?> openSuites(List<CoverageSuite> suites) {
        if (!isOfOneEngine(suites)) {
            return MessageBoxes.okError(ExecutionCoverageLocalize.cannotShowCoverageReportsFromDifferentEngines())
                .id(DIFFERENT_ENGINES_MESSAGE_ID)
                .showAsync(myProject);
        }

        CoverageSuitesBundle bundle = new CoverageSuitesBundle(suites.toArray(CoverageSuite[]::new));
        UIAccess uiAccess = UIAccess.current();
        return myProgressBuilderFactory.newProgressBuilder(myProject, ExecutionCoverageLocalize.coverageViewLoadingData())
            .execute(uiAccess, () -> Coroutine.first(CodeExecution.<Object, Object>apply(ignored -> bundle.getCoverageData())))
            .thenAcceptAsync(data -> {
                if (!myProject.isDisposed()) {
                    myCoverageManager.chooseSuitesBundle(bundle);
                }
            }, uiAccess);
    }
}
