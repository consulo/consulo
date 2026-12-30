package consulo.sandboxPlugin.ide.coverage;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.ReadAction;
import consulo.codeEditor.Editor;
import consulo.execution.configuration.RunConfigurationBase;
import consulo.execution.coverage.CoverageAnnotator;
import consulo.execution.coverage.CoverageEnabledConfiguration;
import consulo.execution.coverage.CoverageEngine;
import consulo.execution.coverage.CoverageFileProvider;
import consulo.execution.coverage.CoverageRunner;
import consulo.execution.coverage.CoverageSuite;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.CoverageViewManager;
import consulo.execution.coverage.data.BranchCoverage;
import consulo.execution.coverage.data.CoverageLine;
import consulo.execution.coverage.view.CoverageViewExtension;
import consulo.execution.coverage.view.DirectoryCoverageViewExtension;
import consulo.execution.test.AbstractTestProxy;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.module.Module;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.sandboxPlugin.ide.run.SandConfiguration;
import consulo.sandboxPlugin.ide.run.SandTestsConfigurationType;
import consulo.sandboxPlugin.lang.SandFileType;
import consulo.sandboxPlugin.lang.psi.SandClass;
import consulo.sandboxPlugin.lang.psi.SandFile;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Coverage for Sand configurations, the data are made up by {@link SandCoverageRecorder}.
 *
 * @author VISTALL
 * @since 2026-10-23
 */
@ExtensionImpl
public class SandCoverageEngine extends CoverageEngine {
    @Override
    public boolean isApplicableTo(@Nullable RunConfigurationBase conf) {
        return conf instanceof SandConfiguration;
    }

    @Override
    public boolean canHavePerTestCoverage(@Nullable RunConfigurationBase conf) {
        return conf != null && conf.getType() instanceof SandTestsConfigurationType;
    }

    protected Class<? extends SandCoverageRunner> getRunnerClass() {
        return SandCoverageRunner.class;
    }

    @Override
    public CoverageEnabledConfiguration createCoverageEnabledConfiguration(@Nullable RunConfigurationBase conf) {
        CoverageEnabledConfiguration configuration = new CoverageEnabledConfiguration(conf) {
        };
        configuration.setCoverageRunner(CoverageRunner.getInstance(getRunnerClass()));
        return configuration;
    }

    @Override
    public @Nullable CoverageSuite createCoverageSuite(
        CoverageRunner covRunner,
        String name,
        CoverageFileProvider coverageDataFileProvider,
        @Nullable String[] filters,
        long lastCoverageTimeStamp,
        @Nullable String suiteToMerge,
        boolean coverageByTestEnabled,
        boolean tracingEnabled,
        boolean trackTestFolders,
        Project project
    ) {
        return new SandCoverageSuite(
            this,
            covRunner,
            name,
            coverageDataFileProvider,
            lastCoverageTimeStamp,
            coverageByTestEnabled,
            project
        );
    }

    @Override
    public @Nullable CoverageSuite createCoverageSuite(
        CoverageRunner covRunner,
        String name,
        CoverageFileProvider coverageDataFileProvider,
        CoverageEnabledConfiguration config
    ) {
        RunConfigurationBase configuration = config.getConfiguration();
        return new SandCoverageSuite(
            this,
            covRunner,
            name,
            coverageDataFileProvider,
            System.currentTimeMillis(),
            canHavePerTestCoverage(configuration),
            configuration.getProject()
        );
    }

    @Override
    public @Nullable CoverageSuite createEmptyCoverageSuite(CoverageRunner coverageRunner) {
        return new SandCoverageSuite(this);
    }

    @Override
    public CoverageAnnotator getCoverageAnnotator(Project project) {
        return SandCoverageAnnotator.getInstance(project);
    }

    @Override
    public boolean coverageEditorHighlightingApplicableTo(PsiFile psiFile) {
        return psiFile instanceof SandFile;
    }

    @Override
    public boolean coverageProjectViewStatisticsApplicableTo(VirtualFile fileOrDir) {
        return SandCoverageRecorder.isCoverable(fileOrDir);
    }

    @Override
    public boolean acceptedByFilters(PsiFile psiFile, CoverageSuitesBundle suite) {
        return true;
    }

    @Override
    public boolean recompileProjectAndRerunAction(Module module, CoverageSuitesBundle suite, Runnable chooseSuiteAction) {
        return false;
    }

    @Override
    public @Nullable String getQualifiedName(File outputFile, PsiFile sourceFile) {
        return getPath(sourceFile);
    }

    @Override
    public Set<String> getQualifiedNames(PsiFile sourceFile) {
        String path = getPath(sourceFile);
        return path == null ? Set.of() : Set.of(path);
    }

    private static @Nullable String getPath(PsiFile sourceFile) {
        VirtualFile file = sourceFile.getVirtualFile();
        return file == null ? null : file.getPath();
    }

    @Override
    public LocalizeValue generateBriefReport(
        Editor editor,
        PsiFile psiFile,
        int lineNumber,
        int startOffset,
        int endOffset,
        @Nullable CoverageLine lineData
    ) {
        LocalizeValue hits = super.generateBriefReport(editor, psiFile, lineNumber, startOffset, endOffset, lineData);
        if (lineData == null || lineData.getBranches().isEmpty()) {
            return hits;
        }
        BranchCoverage branch = lineData.getBranches().getFirst();
        StringBuilder outcomes = new StringBuilder();
        for (int outcome = 0; outcome < branch.getOutcomeCount(); outcome++) {
            outcomes.append("\n    outcome ").append(outcome + 1).append(": ").append(branch.getHits(outcome));
        }
        return LocalizeValue.join(hits, LocalizeValue.localizeTODO(outcomes.toString()));
    }

    /**
     * A test is named by its class: {@code CalculatorTest.add}.
     */
    @Override
    public List<PsiElement> findTestsByNames(String[] testNames, Project project) {
        Set<String> classNames = new HashSet<>();
        for (String testName : testNames) {
            classNames.add(StringUtil.getPackageName(testName));
        }
        return ReadAction.compute(() -> {
            List<PsiElement> tests = new ArrayList<>();
            PsiManager psiManager = PsiManager.getInstance(project);
            ProjectRootManager.getInstance(project).getFileIndex().iterateContent(file -> {
                if (!file.isDirectory()
                    && file.getFileType() == SandFileType.INSTANCE
                    && psiManager.findFile(file) instanceof SandFile sandFile) {
                    for (SandClass sandClass : PsiTreeUtil.getChildrenOfTypeAsList(sandFile, SandClass.class)) {
                        if (classNames.contains(sandClass.getName())) {
                            tests.add(sandClass);
                        }
                    }
                }
                return true;
            });
            return tests;
        });
    }

    @Override
    public @Nullable String getTestMethodName(PsiElement element, AbstractTestProxy testProxy) {
        return testProxy.getName();
    }

    @Override
    public CoverageViewExtension createCoverageViewExtension(
        Project project,
        CoverageSuitesBundle suiteBundle,
        CoverageViewManager.StateBean stateBean
    ) {
        return new DirectoryCoverageViewExtension(project, getCoverageAnnotator(project), suiteBundle, stateBean) {
            @Override
            public List<AbstractTreeNode> getChildrenNodes(AbstractTreeNode node) {
                return super.getChildrenNodes(node).stream()
                    .filter(child -> !(child.getValue() instanceof PsiFile) || getPercentage(1, child) != null)
                    .toList();
            }
        };
    }

    @Override
    public String getPresentableText() {
        return "Sand Coverage";
    }
}
