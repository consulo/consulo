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
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.execution.coverage.view.CoverageViewExtension;
import consulo.execution.coverage.view.DirectoryCoverageViewExtension;
import consulo.execution.test.AbstractTestProxy;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.module.Module;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.List;
import java.util.Set;

/**
 * Shows the imported reports of any language. It runs nothing itself, that is up to the engines of the languages.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@ExtensionImpl
public class LcovCoverageEngine extends CoverageEngine {
    @Override
    public boolean isApplicableTo(@Nullable RunConfigurationBase conf) {
        return false;
    }

    @Override
    public boolean canHavePerTestCoverage(@Nullable RunConfigurationBase conf) {
        return false;
    }

    @Override
    public CoverageEnabledConfiguration createCoverageEnabledConfiguration(@Nullable RunConfigurationBase conf) {
        return new CoverageEnabledConfiguration(conf) {
        };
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
        return new LcovCoverageSuite(this, covRunner, name, coverageDataFileProvider, lastCoverageTimeStamp, project);
    }

    @Override
    public @Nullable CoverageSuite createCoverageSuite(
        CoverageRunner covRunner,
        String name,
        CoverageFileProvider coverageDataFileProvider,
        CoverageEnabledConfiguration config
    ) {
        return null;
    }

    @Override
    public @Nullable CoverageSuite createEmptyCoverageSuite(CoverageRunner coverageRunner) {
        return new LcovCoverageSuite(this);
    }

    @Override
    public CoverageAnnotator getCoverageAnnotator(Project project) {
        return LcovCoverageAnnotator.getInstance(project);
    }

    @Override
    public boolean coverageEditorHighlightingApplicableTo(PsiFile psiFile) {
        return psiFile.getVirtualFile() != null;
    }

    /**
     * Files which are not in the report are not counted.
     */
    @Override
    public boolean coverageProjectViewStatisticsApplicableTo(VirtualFile fileOrDir) {
        return !fileOrDir.isDirectory();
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
        int outcomes = 0;
        int taken = 0;
        for (BranchCoverage branch : lineData == null ? List.<BranchCoverage>of() : lineData.getBranches()) {
            for (int outcome = 0; outcome < branch.getOutcomeCount(); outcome++) {
                outcomes++;
                if (branch.getHits(outcome) > 0) {
                    taken++;
                }
            }
        }
        return outcomes == 0
            ? super.generateBriefReport(editor, psiFile, lineNumber, startOffset, endOffset, lineData)
            : ExecutionCoverageLocalize.branchCoverageMessage(lineData.getHits(), taken, outcomes);
    }

    @Override
    public List<PsiElement> findTestsByNames(String[] testNames, Project project) {
        return List.of();
    }

    @Override
    public @Nullable String getTestMethodName(PsiElement element, AbstractTestProxy testProxy) {
        return null;
    }

    @Override
    public CoverageViewExtension createCoverageViewExtension(
        Project project,
        CoverageSuitesBundle suiteBundle,
        CoverageViewManager.StateBean stateBean
    ) {
        return new DirectoryCoverageViewExtension(project, getCoverageAnnotator(project), suiteBundle, stateBean);
    }

    @Override
    public String getPresentableText() {
        return "LCOV";
    }
}
