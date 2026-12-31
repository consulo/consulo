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

import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.codeEditor.DocumentMarkupModel;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.markup.LineMarkerPresentation;
import consulo.codeEditor.markup.LineMarkerPresentationProvider;
import consulo.codeEditor.markup.MarkupModel;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.component.persist.StateJsonSerializer;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.execution.coverage.CoverageAnnotator;
import consulo.execution.coverage.CoverageDataManager;
import consulo.execution.coverage.CoverageOptionsProvider;
import consulo.execution.coverage.CoveragePresentation;
import consulo.execution.coverage.CoverageRunner;
import consulo.execution.coverage.CoverageSuite;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.CoverageViewManager;
import consulo.execution.coverage.DefaultCoverageFileProvider;
import consulo.execution.coverage.data.CoverageLine;
import consulo.execution.coverage.data.CoverageProjectData;
import consulo.execution.coverage.impl.internal.CoverageDataManagerImpl;
import consulo.execution.coverage.impl.internal.CoverageDataManagerState;
import consulo.execution.coverage.impl.internal.CoverageLineMarkerRenderer;
import consulo.execution.coverage.impl.internal.CoverageLinePopup;
import consulo.execution.coverage.impl.internal.action.CoverageSuiteChooserDialogDescriptor;
import consulo.execution.coverage.impl.internal.action.ExternalReportImportManager;
import consulo.execution.coverage.impl.internal.view.CoverageNodeFilter;
import consulo.execution.coverage.impl.internal.view.CoverageViewManagerImpl;
import consulo.execution.coverage.impl.internal.view.UnifiedCoverageView;
import consulo.execution.coverage.view.CoverageViewExtension;
import consulo.headless.ui.impl.HeadlessPopupBase;
import consulo.it.HeadlessAnswers;
import consulo.it.HeadlessDialog;
import consulo.it.HeadlessModules;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.it.HeadlessUIThread;
import consulo.it.TreeTester;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiNamedElement;
import consulo.module.Module;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.sandboxPlugin.ide.coverage.SandCoverageRecorder;
import consulo.sandboxPlugin.ide.coverage.SandCoverageRunner;
import consulo.sandboxPlugin.ide.coverage.SandExecutableCoverageRunner;
import consulo.ui.CheckBoxTree;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.LightPopup;
import consulo.ui.MessageButtonRole;
import consulo.ui.Point2D;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.ModifiedInputDetails;
import consulo.ui.event.details.MouseInputDetails;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.layout.Layout;
import consulo.undoRedo.CommandProcessor;
import consulo.util.jdom.JDOMUtil;
import consulo.util.xml.serializer.XmlSerializer;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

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
    public void window() throws Exception {
        CoverageSuitesBundle bundle = new CoverageSuitesBundle(newSuite("a", SandCoverageRunner.class, List.of()));
        choose(bundle);
        CoverageAnnotator annotator = bundle.getCoverageEngine().getCoverageAnnotator(myProject);
        waitFor(() -> fileInformation(annotator, bundle, "main.sand") != null);

        UnifiedCoverageView view = CoverageViewManagerImpl.getInstance(myProject).getToolwindow(bundle);
        TreeTester<AbstractTreeNode> tester = TreeTester.of(view.getTree()).show();
        HeadlessUIThread.run(() -> view.getTree().expandAll());
        tester.settle();

        assertThat(tester.headers()).endsWith(
            "consulo.execution.coverage.ExecutionCoverageLocalize@coverage.view.column.files",
            "consulo.execution.coverage.ExecutionCoverageLocalize@coverage.view.column.lines"
        );
        // the directory of the project has a random name, and the files of the tests have no coverage
        assertThat(tester.dump().lines().skip(1)).containsExactly(
            " -src | 100% (2/2) | 85% (6/7)",
            "  -sub | 100% (1/1) | 100% (1/1)",
            "   other.sand | | 100% (1/1)",
            "  main.sand | | 83% (5/6)"
        );

        assertThat(view.select(findFile("sub/other.sand")).get(HeadlessProjects.TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        tester.settle();
        assertThat(tester.dump()).contains("[other.sand]");
        assertThat(view.select(findFile("CalculatorTests.sand")).get(HeadlessProjects.TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        tester.settle();
        assertThat(tester.dump()).contains("[src]");

        // the lines, from the least covered
        tester.sortBy(1, true);
        assertThat(tester.dump().lines().skip(2).map(line -> line.trim().split(" ")[0])).containsExactly("main.sand", "-sub", "other.sand");
    }

    @Test
    public void filtersOfTheWindow() throws Exception {
        CoverageSuitesBundle bundle = new CoverageSuitesBundle(newSuite("a", SandCoverageRunner.class, List.of()));
        choose(bundle);
        CoverageAnnotator annotator = bundle.getCoverageEngine().getCoverageAnnotator(myProject);
        waitFor(() -> fileInformation(annotator, bundle, "main.sand") != null);

        // main.sand has a line which is not covered, and sub/other.sand has none
        CoverageViewManager.StateBean state = new CoverageViewManager.StateBean();
        assertThat(filtered(bundle, state)).containsExactlyInAnyOrder("src", "src/sub", "src/sub/other.sand", "src/main.sand");
        state.myHideFullyCovered = true;
        assertThat(filtered(bundle, state)).containsExactlyInAnyOrder("src", "src/main.sand");
        // only sub/other.sand is modified
        state.myShowOnlyModified = true;
        assertThat(filtered(bundle, state)).isEmpty();
        state.myHideFullyCovered = false;
        assertThat(filtered(bundle, state)).containsExactlyInAnyOrder("src", "src/sub", "src/sub/other.sand");
    }

    @Test
    public void windowIsFilledAgainWhenAFilterIsOff() throws Exception {
        CoverageSuitesBundle bundle = new CoverageSuitesBundle(newSuite("a", SandCoverageRunner.class, List.of()));
        choose(bundle);
        CoverageAnnotator annotator = bundle.getCoverageEngine().getCoverageAnnotator(myProject);
        waitFor(() -> fileInformation(annotator, bundle, "main.sand") != null);
        CoverageViewManager.StateBean state = CoverageViewManagerImpl.getInstance(myProject).getState();
        UnifiedCoverageView view = CoverageViewManagerImpl.getInstance(myProject).getToolwindow(bundle);
        TreeTester<AbstractTreeNode> tester = TreeTester.of(view.getTree()).show();
        tester.settle();

        // the last file with a gap is gone
        delete("main.sand");
        state.myHideFullyCovered = true;
        rebuild(view);
        tester.settle();
        assertThat(HeadlessUIThread.<Boolean>compute(view::isEmpty)).isTrue();

        state.myHideFullyCovered = false;
        rebuild(view);
        tester.settle();
        assertThat(HeadlessUIThread.<Boolean>compute(view::isEmpty)).isFalse();
        assertThat(tester.dump()).contains("src");
    }

    private void delete(String name) {
        VirtualFile file = findFile(name);
        HeadlessUIThread.run(() -> CommandProcessor.getInstance().newCommand().project(myProject).inWriteAction().run(() -> {
            try {
                file.delete(this);
            }
            catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }));
    }

    private static void rebuild(UnifiedCoverageView view) throws Exception {
        HeadlessUIThread.compute(view::rebuild).get(HeadlessProjects.TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * All of its lines are run, but one of them has a branch which is not taken.
     */
    @Test
    public void fileWithAPartialLineIsNotFullyCovered() throws Exception {
        VirtualFile file = findFile("sub/other.sand");
        HeadlessUIThread.run(() -> CommandProcessor.getInstance().newCommand().project(myProject).inWriteAction().run(
            () -> FileDocumentManager.getInstance().getDocument(file).setText("class C {\n    \"covered\"\n    \"partial\"\n}\n")
        ));
        CoverageSuitesBundle bundle = new CoverageSuitesBundle(newSuite("a", SandCoverageRunner.class, List.of()));
        assertThat(lines(bundle.getCoverageData(), "sub/other.sand")).noneMatch(line -> line.contains("NOT_COVERED")).anyMatch(
            line -> line.contains("PARTIALLY_COVERED")
        );
        choose(bundle);
        CoverageAnnotator annotator = bundle.getCoverageEngine().getCoverageAnnotator(myProject);
        waitFor(() -> fileInformation(annotator, bundle, "sub/other.sand") != null);

        CoverageViewManager.StateBean state = new CoverageViewManager.StateBean();
        state.myHideFullyCovered = true;
        assertThat(filtered(bundle, state)).contains("src/sub/other.sand");
    }

    /**
     * @return paths of the elements which are left when only {@code other.sand} is modified
     */
    private List<String> filtered(CoverageSuitesBundle bundle, CoverageViewManager.StateBean state) {
        CoverageViewExtension extension = bundle.getCoverageEngine().createCoverageViewExtension(myProject, bundle, state);
        CoverageNodeFilter filter = new CoverageNodeFilter(extension, state, file -> file.getName().equals("other.sand"));
        return ReadAction.compute(() -> {
            List<String> paths = new ArrayList<>();
            collectNodes(filter, extension.createRootNode(), "", paths);
            return paths;
        });
    }

    private static void collectNodes(CoverageNodeFilter filter, AbstractTreeNode<?> parent, String prefix, List<String> paths) {
        for (AbstractTreeNode<?> node : filter.getChildren(parent)) {
            String path = prefix + ((PsiNamedElement) node.getValue()).getName();
            paths.add(path);
            collectNodes(filter, node, path + "/", paths);
        }
    }

    @Test
    public void clickOnAMarkShowsTheReport() throws Exception {
        CoverageSuitesBundle bundle = new CoverageSuitesBundle(newSuite("a", SandCoverageRunner.class, List.of()));
        choose(bundle);

        Document document = ReadAction.compute(() -> FileDocumentManager.getInstance().getDocument(findFile("main.sand")));
        Editor editor = HeadlessUIThread.compute(() -> EditorFactory.getInstance().createEditor(document, myProject));
        try {
            waitFor(() -> findMark(myProject, document, 3) != null);

            // the line 4 is covered partially
            clickMark(editor, document, 3);
            assertThat(labels(CoverageLinePopup.getActivePopup(editor))).containsExactly(
                "consulo.execution.coverage.ExecutionCoverageLocalize@hits.title",
                "\u00A0\u00A0\u00A0\u00A0outcome 1: 1",
                "\u00A0\u00A0\u00A0\u00A0outcome 2: 0"
            );

            // another mark takes the place of the first popup, and a line without coverage has no report
            LightPopup first = CoverageLinePopup.getActivePopup(editor);
            clickMark(editor, document, 4);
            assertThat(first.isVisible()).isFalse();
            assertThat(labels(CoverageLinePopup.getActivePopup(editor))).isEmpty();

            HeadlessUIThread.run(
                () -> CommandProcessor.getInstance().newCommand().project(myProject).inWriteAction().run(() -> document.insertString(0, "\n"))
            );
            HeadlessUIThread.flush();
            assertThat(CoverageLinePopup.getActivePopup(editor)).isNull();
        }
        finally {
            HeadlessUIThread.run(() -> EditorFactory.getInstance().releaseEditor(editor));
        }
    }

    private void clickMark(Editor editor, Document document, int line) throws Exception {
        LightPopup previous = CoverageLinePopup.getActivePopup(editor);
        LineMarkerPresentation presentation = new CoveragePresentation(line, line + 1, null, null, line);
        MouseInputDetails details = new MouseInputDetails(
            new Point2D(0, 0),
            new Point2D(0, 0),
            EnumSet.noneOf(ModifiedInputDetails.Modifier.class),
            MouseInputDetails.MouseButton.LEFT
        );
        LineMarkerPresentationProvider provider = findMark(myProject, document, line);
        assertThat(provider.canDoAction(presentation, details)).isTrue();
        HeadlessUIThread.run(() -> provider.doAction(editor, presentation, details));
        waitFor(() -> CoverageLinePopup.getActivePopup(editor) != null && CoverageLinePopup.getActivePopup(editor) != previous);
        HeadlessUIThread.flush();
    }

    private static @Nullable LineMarkerPresentationProvider findMark(Project project, Document document, int line) {
        return HeadlessUIThread.compute(() -> {
            MarkupModel markupModel = DocumentMarkupModel.forDocument(document, project, false);
            for (RangeHighlighter highlighter : markupModel == null ? new RangeHighlighter[0] : markupModel.getAllHighlighters()) {
                if (highlighter.getLineMarkerPresentationProvider() instanceof CoverageLineMarkerRenderer renderer
                    && document.getLineNumber(highlighter.getStartOffset()) == line) {
                    return renderer;
                }
            }
            return null;
        });
    }

    private static List<String> labels(LightPopup popup) {
        List<String> texts = new ArrayList<>();
        collectLabels(((HeadlessPopupBase) popup).getContent(), texts);
        return texts;
    }

    private static void collectLabels(Component component, List<String> texts) {
        if (component instanceof Label label) {
            texts.add(label.getText().get());
        }
        else if (component instanceof Layout<?> layout) {
            layout.forEachChild(child -> collectLabels(child, texts));
        }
    }

    @Test
    public void suitesAreSavedAsJson() throws Exception {
        newSuite("a", SandCoverageRunner.class, TEST_NAMES);
        CoverageDataManagerImpl manager = (CoverageDataManagerImpl) myManager;
        CoverageDataManagerState state = manager.getState();
        assertThat(state.suites).hasSize(1);

        StateJsonSerializer serializer = Application.get().getInstance(StateJsonSerializer.class);
        assertThat(serializer.isJsonCapable(CoverageDataManagerState.class)).isTrue();
        assertThat(serializer.isJsonCapable(CoverageOptionsProvider.State.class)).isTrue();
        assertThat(serializer.isJsonCapable(CoverageViewManager.StateBean.class)).isTrue();

        CoverageDataManagerState loaded =
            serializer.deserialize(CoverageDataManagerState.class, serializer.serialize(state));
        CoverageDataManagerImpl otherManager = new CoverageDataManagerImpl(myProject);
        otherManager.loadState(loaded);
        assertThat(List.of(otherManager.getSuites())).singleElement().satisfies(suite -> {
            assertThat(suite.getPresentableName()).isEqualTo("a.coverage");
            assertThat(suite.getRunner()).isInstanceOf(SandCoverageRunner.class);
            assertThat(lines(suite.getCoverageData(otherManager), "main.sand")).contains("2 COVERED 2");
        });
    }

    @Test
    public void suitesOfOldXmlAreRead() throws Exception {
        CoverageDataManagerState state = XmlSerializer.deserialize(JDOMUtil.load(new StringReader("""
            <component name="CoverageDataManager">
              <SUITE FILE_PATH="coverage/demo$A.ic" NAME="A Coverage Results" MODIFIED="1767100000000"
                     SOURCE_PROVIDER="consulo.execution.coverage.DefaultCoverageFileProvider" RUNNER="idea"
                     COVERAGE_BY_TEST_ENABLED="true" COVERAGE_TRACING_ENABLED="false">
                <FILTER>demo.*</FILTER>
                <FILTER>other.Main</FILTER>
              </SUITE>
            </component>
            """)), CoverageDataManagerState.class);

        assertThat(state.suites).singleElement().satisfies(suite -> {
            assertThat(suite.filePath).isEqualTo("coverage/demo$A.ic");
            assertThat(suite.name).isEqualTo("A Coverage Results");
            assertThat(suite.modified).isEqualTo(1767100000000L);
            assertThat(suite.runner).isEqualTo("idea");
            assertThat(suite.coverageByTestEnabled).isTrue();
            assertThat(suite.tracingEnabled).isFalse();
            assertThat(suite.filters).containsExactly("demo.*", "other.Main");
        });
    }

    @Test
    public void testsAreFoundByTheNamesOfTheirTraces() throws Exception {
        CoverageSuite suite = newSuite("a", SandCoverageRunner.class, TEST_NAMES);
        try (Stream<Path> traces = Files.list(myDataDirectory.resolve("a"))) {
            String[] names = traces.map(trace -> trace.getFileName().toString().replace(".tr", "")).sorted().toArray(String[]::new);
            // the project has no class of the second test
            assertThat(names).containsExactly("CalculatorTest_add", "ShapeTest_area");
            assertThat(suite.getCoverageEngine().findTestsByNames(names, myProject))
                .singleElement()
                .satisfies(test -> assertThat(ReadAction.<String, RuntimeException>compute(((PsiNamedElement) test)::getName)).isEqualTo("CalculatorTest"));
        }
    }

    @Test
    public void chooserShowsTheCheckedSuites() throws Exception {
        CoverageSuite first = newSuite("first", SandCoverageRunner.class, List.of());
        CoverageSuite second = newSuite("second", SandCoverageRunner.class, List.of());
        choose(new CoverageSuitesBundle(first));

        HeadlessAnswers answers = HeadlessAnswers.of(myDisposable);
        answers.dialog(CoverageSuiteChooserDialogDescriptor.class, dialog -> {
            CheckBoxTree<Object> tree = suitesTree(dialog);
            assertThat(tree.getCheckedValues()).containsExactly(first);
            tree.setChecked(first, false);
            tree.setChecked(second, true);
            dialog.pressOk();
        });
        showChooser(answers);

        assertThat(myManager.getCurrentSuitesBundle().getSuites()).containsExactly(second);
    }

    @Test
    public void chooserRejectsSuitesOfSeveralEngines() throws Exception {
        CoverageSuite first = newSuite("first", SandCoverageRunner.class, List.of());
        CoverageSuite second = newSuite("second", SandExecutableCoverageRunner.class, List.of());
        choose(new CoverageSuitesBundle(first));

        HeadlessAnswers answers = HeadlessAnswers.of(myDisposable);
        answers.messageBox(ExternalReportImportManager.DIFFERENT_ENGINES_MESSAGE_ID, MessageButtonRole.OK);
        answers.dialog(CoverageSuiteChooserDialogDescriptor.class, dialog -> {
            suitesTree(dialog).setChecked(second, true);
            dialog.pressOk();
            dialog.pressCancel();
        });
        showChooser(answers);

        assertThat(myManager.getCurrentSuitesBundle().getSuites()).containsExactly(first);
    }

    @SuppressWarnings("unchecked")
    @RequiredUIAccess
    private static CheckBoxTree<Object> suitesTree(HeadlessDialog dialog) {
        return dialog.find(CoverageSuiteChooserDialogDescriptor.TREE_ID, CheckBoxTree.class);
    }

    private void showChooser(HeadlessAnswers answers) throws Exception {
        HeadlessUIThread.run(() -> {
            Application.get().getInstance(DialogService.class)
                .build(myProject, new CoverageSuiteChooserDialogDescriptor(myProject, (CoverageDataManagerImpl) myManager))
                .showAsync();
        });
        answers.awaitAllAnswered();
        HeadlessUIThread.flush();
        HeadlessProjects.awaitIdle(myProject);
    }

    @Test
    public void dataFileOfARemovedSuiteIsKept() throws Exception {
        assertThat(removeSuite(MessageButtonRole.NO)).exists();
    }

    @Test
    public void dataFileOfARemovedSuiteIsDeleted() throws Exception {
        assertThat(removeSuite(MessageButtonRole.YES)).doesNotExist();
    }

    /**
     * @return the data file of the suite
     */
    private Path removeSuite(MessageButtonRole answer) throws Exception {
        CoverageSuite suite = newSuite("a", SandCoverageRunner.class, List.of());
        choose(new CoverageSuitesBundle(suite));

        HeadlessAnswers answers = HeadlessAnswers.of(myDisposable).messageBox(CoverageDataManagerImpl.DELETE_DATA_QUESTION_ID, answer);
        HeadlessUIThread.run(() -> myManager.removeCoverageSuite(suite));
        assertThat(myManager.getSuites()).isEmpty();
        assertThat(myManager.getCurrentSuitesBundle()).isNull();
        answers.awaitAllAnswered();
        HeadlessUIThread.flush();
        return myDataDirectory.resolve("a.coverage");
    }

    /**
     * A run writes to the file of the previous one, a question answered later would delete the new data.
     */
    @Test
    public void replacedSuiteIsNotAskedAbout() throws Exception {
        CoverageSuite suite = newSuite("a", SandCoverageRunner.class, List.of());
        HeadlessAnswers answers = HeadlessAnswers.of(myDisposable);
        HeadlessUIThread.run(() -> myManager.addCoverageSuite(
            "a.coverage",
            suite.getCoverageDataFileProvider(),
            new String[0],
            System.currentTimeMillis(),
            null,
            suite.getRunner(),
            false,
            false
        ));
        HeadlessUIThread.flush();

        assertThat(answers.shown()).isEmpty();
        assertThat(myManager.getSuites()).hasSize(1);
        assertThat(myDataDirectory.resolve("a.coverage")).exists();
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
