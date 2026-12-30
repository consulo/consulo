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
package consulo.it.execution.coverage;

import consulo.application.ReadAction;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.coverage.CoverageAnnotator;
import consulo.execution.coverage.CoverageDataManager;
import consulo.execution.coverage.CoverageOptionsProvider;
import consulo.execution.coverage.CoverageSuite;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.data.CoverageLine;
import consulo.execution.coverage.data.CoverageProjectData;
import consulo.execution.coverage.data.CoverageUnit;
import consulo.execution.coverage.impl.internal.CoverageDataManagerImpl;
import consulo.execution.coverage.impl.internal.action.ExternalReportImportManager;
import consulo.it.HeadlessModules;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.it.HeadlessUIThread;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.project.Project;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Import of the reports which are made outside of the ide.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@ExtendWith(HeadlessProjectExtension.class)
public class LcovImportTest {
    private static final String TEXT = "one\ntwo\nthree\nfour\n";

    private Disposable myDisposable;
    private Path myDirectory;
    private Project myProject;
    private CoverageDataManager myManager;

    @BeforeEach
    public void setUp(HeadlessProjects projects) throws Exception {
        myDisposable = Disposable.newDisposable();
        myDirectory = projects.newDirectory();
        write("index.txt", TEXT);
        write("src/a.txt", TEXT);
        write("src/b.txt", TEXT);
        write("packages/core/src/a.txt", TEXT);
        myProject = projects.open(myDirectory);
        VirtualFile root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(myDirectory);
        HeadlessModules.createModule(myProject, "main", root);
        HeadlessProjects.awaitIdle(myProject);
        myManager = CoverageDataManager.getInstance(myProject);
        // a headless application cannot activate a tool window
        CoverageOptionsProvider.getInstance(myProject).setActivateViewOnRun(false);
    }

    @AfterEach
    public void tearDown() {
        Disposer.dispose(myDisposable);
    }

    @Test
    public void linesAndBranches() throws Exception {
        CoverageProjectData data = load("lcov.info", """
            TN:unit
            SF:src/a.txt
            FN:1,main
            FNDA:2,main
            BRDA:2,0,0,3
            BRDA:2,0,1,-
            BRDA:3,0,a < b, c,1
            BRDA:3,0,else,2
            BRDA:9,0,0,1
            DA:1,2,checksum
            DA:2,3
            DA:3,1.5e+10
            DA:4,0
            DA:broken
            DA:-1,4
            LF:4
            end_of_record
            TN:other
            SF:src/a.txt
            DA:1,5
            DA:4,1
            end_of_record
            """);

        assertThat(lines(data, "src/a.txt")).containsExactly(
            "1 COVERED 7",
            "2 PARTIALLY_COVERED 3 [3, 0]",
            "3 COVERED 2147483647 [1, 2]",
            "4 COVERED 1"
        );
    }

    /**
     * Those of a build server, one of them right in its root, and those relative to the directory of a subproject.
     */
    @Test
    public void pathsOfAnotherMachine() throws Exception {
        CoverageProjectData data = load("lcov.info", """
            SF:/home/runner/work/demo/index.txt
            DA:1,1
            end_of_record
            SF:/home/runner/work/demo/src/a.txt
            DA:1,1
            end_of_record
            SF:C:\\\\agent\\\\demo\\\\src\\\\b.txt
            DA:1,1
            end_of_record
            SF:/usr/lib/other.txt
            DA:1,1
            end_of_record
            """.replace("\\\\", "\\"));

        assertThat(data.getUnits()).extracting(CoverageUnit::getName)
            .containsExactlyInAnyOrder(path("index.txt"), path("src/a.txt"), path("src/b.txt"), "/usr/lib/other.txt");
    }

    @Test
    public void reportOfASubproject() throws Exception {
        CoverageProjectData data = load("packages/core/coverage/lcov.info", """
            SF:src/a.txt
            DA:1,1
            end_of_record
            SF:src/b.txt
            DA:1,1
            end_of_record
            """);

        assertThat(data.getUnits()).extracting(CoverageUnit::getName)
            .containsExactlyInAnyOrder(path("packages/core/src/a.txt"), path("src/b.txt"));
    }

    @Test
    public void onlyReportsAreAccepted() throws Exception {
        assertThat(ExternalReportImportManager.findRunner(write("package.info", "name=demo\n"))).isNull();
        assertThat(ExternalReportImportManager.findRunner(write("empty.info", ""))).isNull();
        assertThat(ExternalReportImportManager.findRunner(write("a.txt", "SF:src/a.txt\n"))).isNull();
        assertThat(ExternalReportImportManager.findRunner(write("a.lcov", "SF:src/a.txt\n")).getId()).isEqualTo("lcov");
    }

    @Test
    public void openedReportFollowsItsFile() throws Exception {
        VirtualFile report = write("lcov.info", "SF:src/a.txt\nDA:1,1\nDA:2,0\nend_of_record\n");
        open(report);
        assertThat(myManager.getCurrentSuitesBundle().getPresentableName()).isEqualTo("lcov.info");
        waitFor(() -> "50% lines covered".equals(information("src/a.txt")));
        assertThat(information("src/a.txt")).isEqualTo("50% lines covered");
        assertThat(information("src/b.txt")).isNull();

        Path file = myDirectory.resolve("lcov.info");
        Files.writeString(file, "SF:src/b.txt\nDA:1,1\nDA:2,1\nend_of_record\n");
        Files.setLastModifiedTime(file, FileTime.fromMillis(report.getTimeStamp() + 5000));
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(file).refresh(false, false);

        waitFor(() -> "100% lines covered".equals(information("src/b.txt")));
        assertThat(information("src/b.txt")).isEqualTo("100% lines covered");
        assertThat(information("src/a.txt")).isNull();
        assertThat(myManager.getCurrentSuitesBundle().getLastCoverageTimeStamp()).isEqualTo(report.getTimeStamp());
    }

    @Test
    public void reportOpenedAgainHasNewData() throws Exception {
        load("lcov.info", "SF:src/a.txt\nDA:1,1\nend_of_record\n");
        CoverageProjectData data = load("lcov.info", "SF:src/b.txt\nDA:1,1\nend_of_record\n");

        assertThat(data.getUnits()).extracting(CoverageUnit::getName).containsExactly(path("src/b.txt"));
        assertThat(List.of(myManager.getSuites())).singleElement()
            .satisfies(suite -> assertThat(suite.getCoverageData(myManager).getUnit(path("src/b.txt"))).isNotNull());
    }

    /**
     * The paths can be found only with the project, which a loaded suite has to know.
     */
    @Test
    public void reportOfTheSettings() throws Exception {
        load("lcov.info", "SF:src/a.txt\nDA:1,1\nend_of_record\n");

        CoverageDataManagerImpl loaded = new CoverageDataManagerImpl(myProject);
        loaded.loadState(((CoverageDataManagerImpl) myManager).getState());
        assertThat(List.of(loaded.getSuites())).singleElement()
            .satisfies(suite -> assertThat(suite.getCoverageData(loaded).getUnit(path("src/a.txt"))).isNotNull());
    }

    private CoverageProjectData load(String name, String text) throws Exception {
        List<CoverageSuite> suites = ExternalReportImportManager.getInstance(myProject).importReports(List.of(write(name, text)));
        assertThat(suites).hasSize(1);
        return new CoverageSuitesBundle(suites.getFirst()).getCoverageData();
    }

    private void open(VirtualFile report) throws Exception {
        ExternalReportImportManager manager = ExternalReportImportManager.getInstance(myProject);
        HeadlessUIThread.run(() -> {
            manager.openSuites(manager.importReports(List.of(report)));
        });
        waitFor(() -> myManager.getCurrentSuitesBundle() != null);
        HeadlessProjects.awaitIdle(myProject);
    }

    private VirtualFile write(String name, String text) throws Exception {
        Path file = myDirectory.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        return LocalFileSystem.getInstance().refreshAndFindFileByNioFile(file);
    }

    private String path(String name) {
        return LocalFileSystem.getInstance().findFileByNioFile(myDirectory.resolve(name)).getPath();
    }

    private @Nullable String information(String name) {
        CoverageSuitesBundle bundle = myManager.getCurrentSuitesBundle();
        CoverageAnnotator annotator = bundle.getAnnotator(myProject);
        return ReadAction.compute(() -> {
            VirtualFile file = LocalFileSystem.getInstance().findFileByNioFile(myDirectory.resolve(name));
            PsiFile psiFile = PsiManager.getInstance(myProject).findFile(file);
            return annotator.getFileCoverageInformationString(psiFile, bundle, myManager);
        });
    }

    private List<String> lines(CoverageProjectData data, String name) {
        List<String> result = new ArrayList<>();
        for (CoverageLine line : data.getUnit(path(name)).getLines()) {
            if (line != null) {
                List<Integer> hits = new ArrayList<>();
                line.getBranches().forEach(branch -> {
                    for (int outcome = 0; outcome < branch.getOutcomeCount(); outcome++) {
                        hits.add(branch.getHits(outcome));
                    }
                });
                result.add(line.getLineNumber() + " " + line.getStatus() + " " + line.getHits() + (hits.isEmpty() ? "" : " " + hits));
            }
        }
        return result;
    }

    private static void waitFor(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + HeadlessProjects.TIMEOUT_SECONDS * 1_000_000_000L;
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            Thread.sleep(50);
        }
    }
}
