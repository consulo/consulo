/*
 * Copyright 2000-2015 JetBrains s.r.o.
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

import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.application.PowerSaveModeListener;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.application.util.UserHomeFileUtil;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorFactory;
import consulo.component.messagebus.MessageBusConnection;
import consulo.fileEditor.FileEditor;
import consulo.language.editor.wolfAnalyzer.ProblemListener;
import consulo.language.editor.wolfAnalyzer.WolfTheProblemSolver;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.event.PsiTreeChangeAdapter;
import consulo.language.psi.event.PsiTreeChangeEvent;
import consulo.language.util.ModuleUtilCore;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.navigation.internal.NavigationProgressService;
import consulo.project.Project;
import consulo.project.ui.wm.dock.DockManager;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.Comparing;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Provider;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * @author yole
 */
public abstract class PsiAwareFileEditorManagerImpl extends FileEditorManagerImpl {
    private static final Logger LOG = Logger.getInstance(PsiAwareFileEditorManagerImpl.class);

    protected final ApplicationConcurrency myApplicationConcurrency;
    private final PsiManager myPsiManager;
    private final Provider<WolfTheProblemSolver> myProblemSolver;

    /**
     * Updates icons for open files when project roots change
     */
    private final MyPsiTreeChangeListener myPsiTreeChangeListener;
    private final ProblemListener myProblemListener;

    public PsiAwareFileEditorManagerImpl(Application application,
                                         ApplicationConcurrency applicationConcurrency,
                                         Project project,
                                         PsiManager psiManager,
                                         Provider<WolfTheProblemSolver> problemSolver,
                                         DockManager dockManager,
                                         NavigationProgressService navigationProgressService) {
        super(application, applicationConcurrency, project, dockManager, navigationProgressService);
        myApplicationConcurrency = applicationConcurrency;

        myPsiManager = psiManager;
        myProblemSolver = problemSolver;
        myPsiTreeChangeListener = new MyPsiTreeChangeListener();
        myProblemListener = new MyProblemListener();
        // PSI data is now provided by TextEditorPsiDataRule (UiDataRule) via DataSink.lazy()
        // instead of TextEditorPsiDataProvider (EditorDataProvider) called synchronously on EDT

        // reinit syntax highlighter for Groovy. In power save mode keywords are highlighted by GroovySyntaxHighlighter insteadof
        // GrKeywordAndDeclarationHighlighter. So we need to drop caches for token types attributes in LayeredLexerEditorHighlighter
        project.getMessageBus().connect().subscribe(PowerSaveModeListener.class, new PowerSaveModeListener() {
            @Override
            public void powerSaveStateChanged() {
                project.getUIAccess().giveIfNeed(() -> {
                    for (Editor editor : EditorFactory.getInstance().getAllEditors()) {
                        ((EditorEx) editor).reinitSettings();
                    }
                });
            }
        });
    }

    @Override
    protected void projectOpened(MessageBusConnection connection) {
        super.projectOpened(connection);

        myPsiManager.addPsiTreeChangeListenerBackgroundable(myPsiTreeChangeListener, myProject);
        connection.subscribe(ProblemListener.class, myProblemListener);
    }

    @Override
    public boolean isProblem(VirtualFile file) {
        return myProblemSolver.get().isProblemFile(file);
    }


    @Override
    public String getFileTooltipText(VirtualFile file) {
        StringBuilder tooltipText = new StringBuilder();
        Module module = ModuleUtilCore.findModuleForFile(file, getProject());
        if (module != null) {
            tooltipText.append("[");
            tooltipText.append(module.getName());
            tooltipText.append("] ");
        }
        tooltipText.append(UserHomeFileUtil.getLocationRelativeToUserHome(file.getPresentableUrl()));
        return tooltipText.toString();
    }

    /**
     * Updates attribute of open files when roots change
     */
    private final class MyPsiTreeChangeListener extends PsiTreeChangeAdapter {
        // runs on the thread changing the PSI: the icons are updated later, on the UI thread, once per file in the meantime
        private final Set<VirtualFile> myPendingIconUpdates = ConcurrentHashMap.newKeySet();

        @Override
        @RequiredWriteAction
        public void propertyChanged(PsiTreeChangeEvent e) {
            if (PsiTreeChangeEvent.PROP_ROOTS.equals(e.getPropertyName())) {
                Application.get().getLastUIAccess().give(() -> {
                    VirtualFile[] openFiles = getOpenFiles();
                    for (int i = openFiles.length - 1; i >= 0; i--) {
                        VirtualFile file = openFiles[i];
                        LOG.assertTrue(file != null);
                        updateFileIconAsync(file);
                    }
                });
            }
        }

        @Override
        public void childAdded(PsiTreeChangeEvent event) {
            doChange(event);
        }

        @Override
        public void childRemoved(PsiTreeChangeEvent event) {
            doChange(event);
        }

        @Override
        public void childReplaced(PsiTreeChangeEvent event) {
            doChange(event);
        }

        @Override
        public void childMoved(PsiTreeChangeEvent event) {
            doChange(event);
        }

        @Override
        public void childrenChanged(PsiTreeChangeEvent event) {
            doChange(event);
        }

        private void doChange(PsiTreeChangeEvent event) {
            PsiFile psiFile = event.getFile();
            if (psiFile == null) {
                return;
            }
            VirtualFile file = psiFile.getVirtualFile();
            if (file == null || !myPendingIconUpdates.add(file)) {
                return;
            }
            Application.get().getLastUIAccess().give(() -> {
                myPendingIconUpdates.remove(file);
                updateIconIfCurrent(file);
            });
        }

        @RequiredUIAccess
        private void updateIconIfCurrent(VirtualFile file) {
            FileEditor[] editors = getAllEditors(file);
            if (editors.length == 0) {
                return;
            }

            VirtualFile currentFile = getCurrentFile();
            if (currentFile != null && Comparing.equal(file, currentFile)) {
                updateFileIconAsync(currentFile);
            }
        }
    }

    private class MyProblemListener implements ProblemListener {
        @Override
        public void problemsAppeared(VirtualFile file) {
            updateFile(file);
        }

        @Override
        public void problemsDisappeared(VirtualFile file) {
            updateFile(file);
        }

        @Override
        public void problemsChanged(VirtualFile file) {
            updateFile(file);
        }

        private void updateFile(VirtualFile file) {
            queueUpdateFile(file);
        }
    }
}
