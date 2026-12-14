/*
 * Copyright 2013-2018 consulo.io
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
package consulo.fileEditor.impl.internal;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.disposer.Disposer;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorProvider;
import consulo.fileEditor.FileEditorWithProviderComposite;
import consulo.fileEditor.impl.internal.unified.UnifiedFileEditorWithProviderComposite;
import consulo.fileEditor.impl.internal.unified.UnifiedFileEditorsSplitters;
import consulo.fileEditor.internal.FileEditorManagerEx;
import consulo.language.editor.wolfAnalyzer.WolfTheProblemSolver;
import consulo.language.psi.PsiManager;
import consulo.navigation.internal.NavigationProgressService;
import consulo.project.Project;
import consulo.project.ui.wm.dock.DockManager;
import consulo.ui.Component;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

/**
 * @author VISTALL
 * @since 2018-05-09
 */
@Singleton
@ServiceImpl(profiles = ComponentProfiles.UNIFIED)
public class UnifiedPsiAwareFileEditorManagerImpl extends PsiAwareFileEditorManagerImpl {
    @Inject
    public UnifiedPsiAwareFileEditorManagerImpl(Application application,
                                                ApplicationConcurrency applicationConcurrency,
                                                Project project,
                                                PsiManager psiManager,
                                                Provider<WolfTheProblemSolver> problemSolver, DockManager dockManager,
                                                NavigationProgressService navigationProgressService) {
        super(application, applicationConcurrency, project, psiManager, problemSolver, dockManager, navigationProgressService);
    }

    @Override
    protected void initUI() {
        if (mySplitters == null) {
            UnifiedFileEditorsSplitters splitters = new UnifiedFileEditorsSplitters(myApplicationConcurrency, myProject, this, myDockManager, true);
            Disposer.register(myProject, splitters);
            mySplitters = splitters;
        }
    }


    @Override
    public Component getUIComponent() {
        initUI();
        return mySplitters.getUIComponent();
    }


    @Override
    protected FileEditorWithProviderComposite createEditorWithProviderComposite(VirtualFile file,
                                                                                FileEditor[] editors,
                                                                                FileEditorProvider[] providers,
                                                                                FileEditorManagerEx fileEditorManager) {
        return new UnifiedFileEditorWithProviderComposite(file, editors, providers, fileEditorManager);
    }

    @Override
    public void dispose() {
    }
}
