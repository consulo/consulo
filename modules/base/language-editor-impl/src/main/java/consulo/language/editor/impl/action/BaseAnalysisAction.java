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
package consulo.language.editor.impl.action;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ReadAction;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.disposer.Disposable;
import consulo.document.FileDocumentManager;
import consulo.language.editor.LangDataKeys;
import consulo.language.editor.PlatformDataKeys;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.dialog.ModelScopeItem;
import consulo.language.editor.scope.localize.AnalysisScopeLocalize;
import consulo.language.editor.ui.scope.AnalysisUIOptions;
import consulo.language.editor.ui.scope.BaseAnalysisActionDialog;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.localize.LocalizeValue;
import consulo.module.Module;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.ui.layout.VerticalLayout;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.archive.ArchiveFileType;
import consulo.virtualFileSystem.archive.ArchiveVfsUtil;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public abstract class BaseAnalysisAction extends AnAction implements AnActionWithAsyncUpdate {
    private record DialogData(AnalysisScope scope, List<ModelScopeItem> items) {
    }

    private final LocalizeValue myTitle;
    private final LocalizeValue myAnalysisNoon;

    protected BaseAnalysisAction(
        LocalizeValue text,
        LocalizeValue description,
        LocalizeValue title,
        LocalizeValue analysisNoon
    ) {
        super(text, description);
        myTitle = title;
        myAnalysisNoon = analysisNoon;
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent event) {
        return ActionSafeReadLock.run(event, presentation -> {
            presentation.setEnabled(event.getData(Project.KEY) != null);
        }, presentation -> {
            DataContext dataContext = event.getDataContext();
            Project project = event.getRequiredData(Project.KEY);
            boolean dumbMode = DumbService.getInstance(project).isDumb();
            presentation.setEnabled(!dumbMode && getInspectionScope(dataContext) != null);
        }).toCoroutine();
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        DataContext dataContext = DataManager.getInstance().createAsyncDataContext(e.getDataContext());
        boolean rememberScope = ActionPlaces.isMainMenuOrActionSearch(e.getPlace());

        ReadAction.nonBlocking(() -> {
                AnalysisScope scope = getInspectionScope(dataContext);
                if (scope == null) {
                    return null;
                }
                Module module = dataContext.getData(Module.KEY);
                PsiElement element = dataContext.getData(PsiElement.KEY);
                return new DialogData(scope, BaseAnalysisActionDialog.standardItems(project, scope, module, element));
            })
            .expireWith(project)
            .submitDefault()
            .onSuccess(data -> {
                if (data != null) {
                    project.getUIAccess().give(() -> showDialog(project, data, rememberScope));
                }
            });
    }

    @RequiredUIAccess
    private void showDialog(Project project, DialogData data, boolean rememberScope) {
        BaseAnalysisActionDialog dialog = getAnalysisDialog(
            project,
            getDialogTitle(),
            AnalysisScopeLocalize.analysisScopeTitle(myAnalysisNoon),
            rememberScope,
            AnalysisUIOptions.getInstance(project),
            data.items()
        );

        dialog.showAsync(data.scope(), scope -> {
            AnalysisUIOptions.getInstance(project).ANALYZE_TEST_SOURCES = dialog.isInspectTestSources();

            FileDocumentManager.getInstance().saveAllDocuments();
            analyze(project, scope);
        }, this::canceled);
    }

    public BaseAnalysisActionDialog getAnalysisDialog(
        Project project,
        LocalizeValue title,
        LocalizeValue scopeTitle,
        boolean rememberScope,
        AnalysisUIOptions uiOptions,
        List<? extends ModelScopeItem> items
    ) {
        return new BaseAnalysisActionDialog(title, scopeTitle, project, items, uiOptions, rememberScope) {
            @Override
            @RequiredUIAccess
            protected void extendMainLayout(VerticalLayout layout, Project project, Disposable uiDisposable) {
                BaseAnalysisAction.this.extendMainLayout(this, layout, project, uiDisposable);
            }

            @Override
            public String getHelpId() {
                return getHelpTopic();
            }
        };
    }

    protected LocalizeValue getDialogTitle() {
        return AnalysisScopeLocalize.specifyAnalysisScope(myTitle);
    }

    protected String getHelpTopic() {
        return "reference.dialogs.analyzeDependencies.scope";
    }

    @RequiredUIAccess
    protected void canceled() {
    }

    @RequiredUIAccess
    protected abstract void analyze(Project project, AnalysisScope scope);

    @RequiredReadAction
    private @Nullable AnalysisScope getInspectionScope(DataContext dataContext) {
        if (!dataContext.hasData(Project.KEY)) {
            return null;
        }

        AnalysisScope scope = getInspectionScopeImpl(dataContext);

        return scope != null && scope.getScopeType() != AnalysisScope.INVALID ? scope : null;
    }

    @RequiredReadAction
    private @Nullable AnalysisScope getInspectionScopeImpl(DataContext dataContext) {
        //Possible scopes: file, directory, package, project, module.
        Project projectContext = dataContext.getData(PlatformDataKeys.PROJECT_CONTEXT);
        if (projectContext != null) {
            return new AnalysisScope(projectContext);
        }

        AnalysisScope analysisScope = dataContext.getData(AnalysisScope.KEY);
        if (analysisScope != null) {
            return analysisScope;
        }

        PsiFile psiFile = dataContext.getData(PsiFile.KEY);
        if (psiFile != null && psiFile.getManager().isInProject(psiFile)) {
            VirtualFile file = psiFile.getVirtualFile();
            if (file != null && file.isValid() && file.getFileType() instanceof ArchiveFileType && acceptNonProjectDirectories()) {
                VirtualFile jarRoot = ArchiveVfsUtil.getArchiveRootForLocalFile(file);
                if (jarRoot != null) {
                    PsiDirectory psiDirectory = psiFile.getManager().findDirectory(jarRoot);
                    if (psiDirectory != null) {
                        return new AnalysisScope(psiDirectory);
                    }
                }
            }
            return new AnalysisScope(psiFile);
        }

        VirtualFile[] virtualFiles = dataContext.getData(VirtualFile.KEY_OF_ARRAY);
        Project project = dataContext.getData(Project.KEY);
        if (virtualFiles != null && project != null) { //analyze on selection
            ProjectFileIndex fileIndex = ProjectRootManager.getInstance(project).getFileIndex();
            if (virtualFiles.length == 1) {
                PsiDirectory psiDirectory = PsiManager.getInstance(project).findDirectory(virtualFiles[0]);
                if (psiDirectory != null && (acceptNonProjectDirectories() || psiDirectory.getManager().isInProject(psiDirectory))) {
                    return new AnalysisScope(psiDirectory);
                }
            }
            Set<VirtualFile> files = new HashSet<>();
            for (VirtualFile vFile : virtualFiles) {
                if (fileIndex.isInContent(vFile)) {
                    files.add(vFile);
                }
            }
            return new AnalysisScope(project, files);
        }

        Module moduleContext = dataContext.getData(LangDataKeys.MODULE_CONTEXT);
        if (moduleContext != null) {
            return new AnalysisScope(moduleContext);
        }

        Module[] modulesArray = dataContext.getData(LangDataKeys.MODULE_CONTEXT_ARRAY);
        if (modulesArray != null) {
            return new AnalysisScope(modulesArray);
        }
        return project == null ? null : new AnalysisScope(project);
    }

    protected boolean acceptNonProjectDirectories() {
        return false;
    }

    @RequiredUIAccess
    protected void extendMainLayout(BaseAnalysisActionDialog dialog, VerticalLayout layout, Project project, Disposable uiDisposable) {
    }
}
