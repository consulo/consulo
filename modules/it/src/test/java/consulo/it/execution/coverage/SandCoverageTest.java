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
import consulo.execution.coverage.CoverageRunner;
import consulo.execution.coverage.CoverageSuite;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.DefaultCoverageFileProvider;
import consulo.execution.coverage.data.CoverageLine;
import consulo.execution.coverage.data.CoverageProjectData;
import consulo.it.HeadlessAnswers;
import consulo.it.HeadlessModules;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.it.HeadlessUIThread;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.module.Module;
import consulo.project.Project;
import consulo.sandboxPlugin.ide.coverage.SandCoverageRecorder;
import consulo.sandboxPlugin.ide.coverage.SandCoverageRunner;
import consulo.sandboxPlugin.ide.coverage.SandExecutableCoverageRunner;
import consulo.ui.MessageButtonRole;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.EmptyAction;
import consulo.ui.ex.action.IdeActions;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The platform side of the coverage over the sand engine, whose data follow only from the text of the files.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
@ExtendWith(HeadlessProjectExtension.class)
public class SandCoverageTest {
    private static final String MAIN = """
        // comment
        class A {
            "covered"
            "partial"
            "not covered"
            "one test"
        }

        class B {
        }
        """;
    private static final String OTHER = """
        class C {
        }
        """;
    private static final String TESTS = """
        class CalculatorTest {
        }
        """;
    private static final List<String> TEST_NAMES = List.of("CalculatorTest.add", "ShapeTest.area");

    private Project myProject;
    private Path mySource;
    private Path myDataDirectory;
    private CoverageDataManager myManager;
    private Disposable myDisposable;

    @BeforeEach
    public void setUp(HeadlessProjects projects) throws Exception {
        myDisposable = Disposable.newDisposable();
        Path directory = projects.newDirectory();
        myDataDirectory = projects.newDirectory();
        mySource = Files.createDirectories(directory.resolve("src"));
        Files.createDirectories(mySource.resolve("sub"));
        Files.writeString(mySource.resolve("main.sand"), MAIN);
        Files.writeString(mySource.resolve("sub/other.sand"), OTHER);
        Files.writeString(mySource.resolve("CalculatorTests.sand"), TESTS);

        myProject = projects.open(directory);
        VirtualFile root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(directory);
        Module module = HeadlessModules.createModule(myProject, "main", root);
        HeadlessModules.addSourceRoot(module, root.findChild("src"));
        HeadlessProjects.awaitIdle(myProject);
        myManager = CoverageDataManager.getInstance(myProject);
        // a headless application cannot activate a tool window
        CoverageOptionsProvider.getInstance(myProject).setActivateViewOnRun(false);

        // the coverage window is still a swing table, its speed search copies the shortcut of this action
        ActionManager actionManager = ActionManager.getInstance();
        if (actionManager.getAction(IdeActions.ACTION_SELECT_ALL) == null) {
            actionManager.registerAction(IdeActions.ACTION_SELECT_ALL, new EmptyAction());
            Disposer.register(myDisposable, () -> actionManager.unregisterAction(IdeActions.ACTION_SELECT_ALL));
        }
    }

    @AfterEach
    public void tearDown() {
        Disposer.dispose(myDisposable);
    }

    @Test
    public void recordedLines() throws Exception {
        CoverageProjectData data = new CoverageSuitesBundle(newSuite("a", SandCoverageRunner.class, List.of())).getCoverageData();

        assertThat(lines(data, "main.sand")).containsExactly(
            "2 COVERED 2",
            "3 COVERED 1",
            "4 PARTIALLY_COVERED 1 branch 1,0",
            "5 NOT_COVERED 0",
            "6 COVERED 1",
            "9 COVERED 2"
        );
        assertThat(lines(data, "sub/other.sand")).containsExactly("1 COVERED 2");
        assertThat(data.getUnit(path("CalculatorTests.sand"))).isNull();
    }

    @Test
    public void includePattern() throws Exception {
        Path dataFile = myDataDirectory.resolve("include.coverage");
        SandCoverageRecorder.record(myProject, dataFile, "oth*", List.of());

        CoverageProjectData data = new CoverageSuitesBundle(addSuite(dataFile, SandCoverageRunner.class)).getCoverageData();
        assertThat(data.getUnits()).extracting("name").containsExactly(path("sub/other.sand"));
    }

    @Test
    public void mergedSuites() throws Exception {
        CoverageSuitesBundle bundle = new CoverageSuitesBundle(new CoverageSuite[]{
            newSuite("a", SandCoverageRunner.class, List.of()),
            newSuite("b", SandCoverageRunner.class, List.of())
        });

        assertThat(lines(bundle.getCoverageData(), "main.sand"))
            .contains("2 COVERED 4", "4 PARTIALLY_COVERED 2 branch 2,0", "5 NOT_COVERED 0");
    }

    @Test
    public void percentagesOfFilesAndDirectories() throws Exception {
        CoverageSuitesBundle bundle = new CoverageSuitesBundle(newSuite("a", SandCoverageRunner.class, List.of()));
        choose(bundle);

        CoverageAnnotator annotator = bundle.getCoverageEngine().getCoverageAnnotator(myProject);
        waitFor(() -> fileInformation(annotator, bundle, "main.sand") != null);

        assertThat(fileInformation(annotator, bundle, "main.sand")).isEqualTo("83% lines covered");
        assertThat(fileInformation(annotator, bundle, "CalculatorTests.sand")).isNull();
        assertThat(ReadAction.<String, RuntimeException>compute(() -> {
            PsiDirectory directory = PsiManager.getInstance(myProject).findDirectory(findFile(""));
            return annotator.getDirCoverageInformationString(directory, bundle, myManager);
        })).isEqualTo("100% files, 85% lines covered");
    }

    @Test
    public void linesOfOneTestKeepTheirNumbers() throws Exception {
        CoverageSuitesBundle bundle = new CoverageSuitesBundle(newSuite("a", SandCoverageRunner.class, TEST_NAMES));
        choose(bundle);

        HeadlessUIThread.run(() -> myManager.selectSubCoverage(bundle, List.of("ShapeTest.area")));
        assertThat(lines(bundle.getCoverageData(), "main.sand"))
            .containsExactly("2 COVERED 0", "3 COVERED 0", "4 COVERED 0", "9 COVERED 0");

        // the first test is the only one which covers the line 6
        HeadlessUIThread.run(() -> myManager.selectSubCoverage(bundle, List.of("CalculatorTest.add")));
        assertThat(lines(bundle.getCoverageData(), "main.sand")).contains("6 COVERED 0");
        assertThat(myManager.isSubCoverageActive()).isTrue();

        HeadlessUIThread.run(() -> myManager.restoreMergedCoverage(bundle));
        assertThat(lines(bundle.getCoverageData(), "main.sand")).contains("5 NOT_COVERED 0");
    }

    @Test
    public void newSuiteReplacesTheActiveOne() throws Exception {
        assertThat(gather(SandCoverageRunner.class, MessageButtonRole.YES)).containsExactly("second.coverage");
    }

    @Test
    public void newSuiteIsAddedToTheActiveOne() throws Exception {
        assertThat(gather(SandCoverageRunner.class, MessageButtonRole.NO)).containsExactly("first.coverage", "second.coverage");
    }

    @Test
    public void newSuiteIsNotApplied() throws Exception {
        assertThat(gather(SandCoverageRunner.class, MessageButtonRole.CANCEL)).containsExactly("first.coverage");
    }

    @Test
    public void newSuiteOfAnotherEngineIsNotApplied() throws Exception {
        assertThat(gather(SandExecutableCoverageRunner.class, MessageButtonRole.CANCEL)).containsExactly("first.coverage");
    }

    @Test
    public void newSuiteOfAnotherEngineReplacesTheActiveOne() throws Exception {
        assertThat(gather(SandExecutableCoverageRunner.class, MessageButtonRole.YES)).containsExactly("second.coverage");
    }

    /**
     * The remembered answer cannot be used for a suite of another engine.
     */
    @Test
    public void rememberedAddIsAskedForAnotherEngine() throws Exception {
        CoverageOptionsProvider.getInstance(myProject).setOptionsToReplace(CoverageOptionsProvider.ADD_SUITE);

        assertThat(gather(SandExecutableCoverageRunner.class, MessageButtonRole.CANCEL)).containsExactly("first.coverage");
    }

    @Test
    public void rememberedAddIsNotAsked() throws Exception {
        CoverageOptionsProvider.getInstance(myProject).setOptionsToReplace(CoverageOptionsProvider.ADD_SUITE);

        assertThat(gather(SandCoverageRunner.class, null)).containsExactly("first.coverage", "second.coverage");
    }

    /**
     * @param answer {@code null} if no question is expected
     * @return names of the active suites after the second suite is gathered
     */
    private List<String> gather(Class<? extends SandCoverageRunner> secondRunner, @Nullable MessageButtonRole answer) throws Exception {
        HeadlessAnswers answers = HeadlessAnswers.of(myDisposable);
        if (answer != null) {
            answers.messageBox("coverage.apply.suite", answer);
        }
        CoverageSuite second = newSuite("second", secondRunner, List.of());
        choose(new CoverageSuitesBundle(newSuite("first", SandCoverageRunner.class, List.of())));

        myManager.coverageGathered(second);
        // the question and its answer take several events
        for (int i = 0; i < 5; i++) {
            HeadlessUIThread.flush();
        }
        HeadlessProjects.awaitIdle(myProject);

        answers.assertAllAnswered();
        return List.of(myManager.getCurrentSuitesBundle().getSuites()).stream().map(CoverageSuite::getPresentableName).toList();
    }

    private CoverageSuite newSuite(String name, Class<? extends SandCoverageRunner> runnerClass, List<String> testNames) throws Exception {
        Path dataFile = myDataDirectory.resolve(name + ".coverage");
        SandCoverageRecorder.record(myProject, dataFile, null, testNames);
        return addSuite(dataFile, runnerClass);
    }

    private CoverageSuite addSuite(Path dataFile, Class<? extends SandCoverageRunner> runnerClass) {
        return myManager.addExternalCoverageSuite(
            dataFile.getFileName().toString(),
            System.currentTimeMillis(),
            CoverageRunner.getInstance(runnerClass),
            new DefaultCoverageFileProvider(dataFile.toFile())
        );
    }

    private void choose(CoverageSuitesBundle bundle) throws Exception {
        HeadlessUIThread.run(() -> myManager.chooseSuitesBundle(bundle));
        HeadlessProjects.awaitIdle(myProject);
    }

    private static void waitFor(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(HeadlessProjects.TIMEOUT_SECONDS);
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            Thread.sleep(50);
        }
    }

    private @Nullable String fileInformation(CoverageAnnotator annotator, CoverageSuitesBundle bundle, String name) {
        return ReadAction.compute(() -> {
            PsiFile file = PsiManager.getInstance(myProject).findFile(findFile(name));
            return annotator.getFileCoverageInformationString(file, bundle, myManager);
        });
    }

    private VirtualFile findFile(String name) {
        return LocalFileSystem.getInstance().findFileByNioFile(mySource.resolve(name));
    }

    private String path(String name) {
        return findFile(name).getPath();
    }

    private List<String> lines(CoverageProjectData data, String name) {
        return data.getUnit(path(name)).getLines().stream()
            .filter(line -> line != null)
            .map(SandCoverageTest::toString)
            .toList();
    }

    private static String toString(CoverageLine line) {
        String text = line.getLineNumber() + " " + line.getStatus() + " " + line.getHits();
        return line.getBranches().isEmpty()
            ? text
            : text + " branch " + line.getBranches().getFirst().getHits(0) + "," + line.getBranches().getFirst().getHits(1);
    }
}
