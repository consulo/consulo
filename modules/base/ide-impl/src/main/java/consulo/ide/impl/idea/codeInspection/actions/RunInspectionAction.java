/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.ide.impl.idea.codeInspection.actions;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ActionImpl;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.content.scope.SearchScope;
import consulo.disposer.Disposable;
import consulo.externalService.statistic.FeatureUsageTracker;
import consulo.ide.impl.idea.ide.actions.GotoActionBase;
import consulo.ide.impl.idea.ide.util.gotoByName.ChooseByNameFilter;
import consulo.ide.impl.idea.ide.util.gotoByName.ChooseByNamePopup;
import consulo.ide.localize.IdeLocalize;
import consulo.language.InjectableLanguage;
import consulo.language.editor.impl.internal.inspection.RunInspectionIntention;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.scheme.InspectionProfile;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.dialog.ModelScopeItem;
import consulo.language.editor.scope.localize.AnalysisScopeLocalize;
import consulo.language.editor.ui.scope.AnalysisUIOptions;
import consulo.language.editor.ui.scope.BaseAnalysisActionDialog;
import consulo.language.psi.*;
import consulo.language.util.ModuleUtilCore;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.layout.VerticalLayout;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * @author Konstantin Bulenkov
 */
@ActionImpl(id = "RunInspection")
public class RunInspectionAction extends GotoActionBase {
    private static final Logger LOGGER = Logger.getInstance(RunInspectionAction.class);

    private final Application myApplication;

    @Inject
    public RunInspectionAction(Application application) {
        super(IdeLocalize.gotoInspectionActionText(), LocalizeValue.empty());
        myApplication = application;
    }

    @Override
    protected void gotoActionPerformed(AnActionEvent e) {
        final Project project = e.getData(Project.KEY);
        if (project == null) {
            return;
        }

        PsiDocumentManager.getInstance(project).commitAllDocuments();

        final PsiElement psiElement = e.getData(PsiElement.KEY);
        final PsiFile psiFile = e.getData(PsiFile.KEY);
        final VirtualFile virtualFile = e.getData(VirtualFile.KEY);

        FeatureUsageTracker.getInstance().triggerFeatureUsed("navigation.goto.inspection");

        showNavigationPopup(
            e,
            new GotoInspectionModel(project),
            new GotoActionCallback<>() {
                @Override
                protected ChooseByNameFilter<Object> createFilter(ChooseByNamePopup popup) {
                    popup.setSearchInAnyPlace(true);
                    return super.createFilter(popup);
                }

                @Override
                public void elementChosen(ChooseByNamePopup popup, Object element) {
                    myApplication.invokeLater(
                        () -> runInspection(project, ((InspectionToolWrapper) element).getShortName(), virtualFile, psiElement, psiFile)
                    );
                }
            },
            false
        );
    }

    public static void runInspection(
        Project project,
        String shortName,
        @Nullable VirtualFile virtualFile,
        @Nullable PsiElement psiElement,
        @Nullable PsiFile psiFile
    ) {
        ReadAction.nonBlocking(() -> {
                AnalysisScope analysisScope = createScope(project, virtualFile, psiFile);
                Module module = virtualFile != null ? ModuleUtilCore.findModuleForFile(virtualFile, project) : null;

                InspectionProfile currentProfile = InspectionProjectProfileManager.getInstance(project).getInspectionProfile();
                InspectionToolWrapper toolWrapper = currentProfile.getInspectionTool(shortName, project);
                LOGGER.assertTrue(toolWrapper != null, "Missed inspection: " + shortName);

                return new DialogData(
                    toolWrapper,
                    analysisScope,
                    BaseAnalysisActionDialog.standardItems(project, analysisScope, module, psiElement)
                );
            })
            .expireWith(project)
            .submitDefault()
            .onSuccess(data -> project.getUIAccess().give(() -> {
                RunInspectionDialog dialog = new RunInspectionDialog(data.toolWrapper(), project, data.items());
                dialog.showAsync(
                    data.scope(),
                    scope -> RunInspectionIntention.rerunInspection(
                        data.toolWrapper(),
                        project,
                        scope,
                        psiFile == null ? psiElement : psiFile
                    )
                );
            }));
    }

    @RequiredReadAction
    private static AnalysisScope createScope(Project project, @Nullable VirtualFile virtualFile, @Nullable PsiFile psiFile) {
        if (psiFile != null) {
            return new AnalysisScope(psiFile);
        }
        if (virtualFile != null && virtualFile.isDirectory()) {
            PsiDirectory psiDirectory = PsiManager.getInstance(project).findDirectory(virtualFile);
            if (psiDirectory != null) {
                return new AnalysisScope(psiDirectory);
            }
        }
        if (virtualFile != null) {
            return new AnalysisScope(project, Arrays.asList(virtualFile));
        }
        return new AnalysisScope(project);
    }

    private record DialogData(InspectionToolWrapper toolWrapper, AnalysisScope scope, List<ModelScopeItem> items) {
    }

    private static class RunInspectionDialog extends BaseAnalysisActionDialog {
        private final Project myProject;
        private @Nullable FileFilterPanel myFileFilterPanel;

        @RequiredUIAccess
        private RunInspectionDialog(InspectionToolWrapper toolWrapper, Project project, List<ModelScopeItem> items) {
            super(
                AnalysisScopeLocalize.specifyAnalysisScope(InspectionLocalize.inspectionActionTitle()),
                AnalysisScopeLocalize.analysisScopeTitle(InspectionLocalize.inspectionActionNoun()),
                project,
                items,
                AnalysisUIOptions.getInstance(project),
                true
            );
            myProject = project;

            //don't show if called for regexp inspection which makes no sense without injection
            setShowInspectInjectedCode(!(toolWrapper.getLanguage() instanceof InjectableLanguage));
        }

        @Override
        @RequiredUIAccess
        protected void extendMainLayout(VerticalLayout layout, Project project, Disposable uiDisposable) {
            myFileFilterPanel = new FileFilterPanel();
            layout.add(myFileFilterPanel.getComponent());
        }

        @Override
        @RequiredUIAccess
        protected AnalysisScope getScope(AnalysisScope defaultScope) {
            AnalysisScope scope = super.getScope(defaultScope);
            SearchScope filterScope = myFileFilterPanel == null ? null : myFileFilterPanel.getSearchScope();
            if (filterScope == null) {
                return scope;
            }
            AnalysisScope filteredScope = new AnalysisScope(filterScope.intersectWith(scope.toSearchScope()), myProject);
            filteredScope.setIncludeTestSource(scope.isIncludeTestSource());
            filteredScope.setAnalyzeInjectedCode(scope.isAnalyzeInjectedCode());
            return filteredScope;
        }
    }
}
