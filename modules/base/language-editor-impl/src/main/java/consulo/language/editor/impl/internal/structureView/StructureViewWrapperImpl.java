/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.language.editor.impl.internal.structureView;

import consulo.fileEditor.internal.FileEditorProviderManagerEx;
import consulo.application.util.registry.Registry;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.FileEditorProvider;
import consulo.fileEditor.FileEditorProviderManager;
import consulo.fileEditor.event.FileEditorManagerEvent;
import consulo.fileEditor.event.FileEditorManagerListener;
import consulo.fileEditor.structureView.StructureView;
import consulo.fileEditor.structureView.StructureViewBuilder;
import consulo.fileEditor.structureView.StructureViewFactory;
import consulo.fileEditor.structureView.StructureViewModel;
import consulo.fileEditor.structureView.StructureViewTreeElement;
import consulo.fileEditor.structureView.StructureViewWrapper;
import consulo.fileEditor.structureView.event.StructureViewChangedListener;
import consulo.language.content.ProjectRootsUtil;
import consulo.language.editor.internal.LanguageEditorInternalHelper;
import consulo.language.editor.localize.LanguageEditorLocalize;
import consulo.language.editor.structureView.StructureViewComposite;
import consulo.language.psi.PsiElement;
import consulo.language.util.ModuleUtilCore;
import consulo.localize.LocalizeValue;
import consulo.module.Module;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.project.ui.wm.ToolWindowManagerListener;
import consulo.ui.Component;
import consulo.ui.FocusManager;
import consulo.ui.HorizontalAlignment;
import consulo.ui.Label;
import consulo.ui.LabelOptions;
import consulo.ui.ModalityState;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.content.ContentFactory;
import consulo.ui.ex.content.ContentManager;
import consulo.ui.ex.internal.ActionTicker;
import consulo.ui.ex.internal.TimerListener;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.layout.DockLayout;
import consulo.util.lang.Comparing;
import consulo.virtualFileSystem.RawFileLoader;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Shows the structure of the file the user is at - in the editor, or selected elsewhere - in the tool window.
 *
 * @author Eugene Belyaev
 */
public class StructureViewWrapperImpl implements StructureViewWrapper, Disposable {
    private final Project myProject;
    private final ToolWindow myToolWindow;
    private @Nullable UIAccess myTickerUIAccess;
    private Disposable myTicker = Disposable.newDisposable();

    private @Nullable VirtualFile myFile;

    private @Nullable StructureView myStructureView;
    private @Nullable FileEditor myFileEditor;
    private @Nullable Disposable myModuleStructure;

    private @Nullable Future<?> myRebuildFuture;
    private @Nullable Runnable myPendingSelection;
    private boolean myFirstRun = true;
    // changed by every rebuild: an answer of the providers for an older one is dropped
    private int myRebuildId;
    private boolean myVisible;

    @RequiredUIAccess
    public StructureViewWrapperImpl(Project project, ToolWindow toolWindow) {
        myProject = project;
        myToolWindow = toolWindow;
        myVisible = toolWindow.isVisible();

        followFocus();

        // the tree is there and offers its actions once a view with it is shown
        ActionManager actionManager = ActionManager.getInstance();
        toolWindow.setTitleActions(
            actionManager.getAction(IdeActions.ACTION_EXPAND_ALL),
            actionManager.getAction(IdeActions.ACTION_COLLAPSE_ALL)
        );

        Disposer.register(toolWindow.getContentManager(), this);
        project.getMessageBus().connect(this).subscribe(ToolWindowManagerListener.class, new ToolWindowManagerListener() {
            @Override
            public void stateChanged(ToolWindowManager toolWindowManager) {
                getUIAccess().giveIfNeed(() -> visibilityChanged());
            }
        });
        project.getMessageBus().connect(this).subscribe(FileEditorManagerListener.class, new FileEditorManagerListener() {
            @Override
            public void selectionChanged(FileEditorManagerEvent event) {
                VirtualFile file = event.getNewFile();
                if (file != null) {
                    getUIAccess().giveIfNeed(() -> fileSelected(file));
                }
            }
        });
        project.getApplication().getMessageBus().connect(this).subscribe(StructureViewChangedListener.class, this::clearCaches);

        scheduleRebuild();
    }

    /**
     * The project may be moved to another ui while the tool window lives, so the one it has now is always asked for.
     */
    private UIAccess getUIAccess() {
        return myProject.getUIAccess();
    }

    /**
     * Looks regularly at what the user is at. The ticks belong to one ui, so they are started again in the ui the project was
     * moved to.
     */
    private void followFocus() {
        UIAccess uiAccess = getUIAccess();
        if (uiAccess == myTickerUIAccess) {
            return;
        }
        myTickerUIAccess = uiAccess;
        Disposer.dispose(myTicker);
        myTicker = ActionTicker.getInstance().addListener(uiAccess, new TimerListener() {
            @Override
            public ModalityState getModalityState() {
                return ModalityState.nonModal();
            }

            @Override
            @RequiredUIAccess
            public void run() {
                checkUpdate();
            }
        });
    }

    private void clearCaches() {
        StructureViewNodes.clearState(myProject);
        if (myStructureView != null) {
            myStructureView.disableStoreState();
        }
        scheduleRebuild();
    }

    @RequiredUIAccess
    private void visibilityChanged() {
        if (myProject.isDisposed() || myToolWindow.isDisposed()) {
            return;
        }
        boolean visible = myToolWindow.isVisible();
        if (visible != myVisible) {
            myVisible = visible;
            scheduleRebuild();
        }
    }

    @RequiredUIAccess
    private void checkUpdate() {
        if (myProject.isDisposed()) {
            return;
        }

        Component focused = FocusManager.get().getFocusedComponent();
        if (focused == null) {
            return;
        }

        DataContext dataContext = DataManager.getInstance().getDataContext(focused);
        if (dataContext.getData(Project.KEY) != myProject) {
            return;
        }
        boolean insideToolWindow = dataContext.getData(ToolWindow.KEY) == myToolWindow;
        if (insideToolWindow || !myFirstRun && JBPopupFactory.getInstance().isPopupActive()) {
            return;
        }

        VirtualFile[] files = dataContext.getData(VirtualFile.KEY_OF_ARRAY);
        if (files != null && files.length > 0) {
            fileSelected(files.length == 1 ? files[0] : null);
        }
        myFirstRun = false;
    }

    @RequiredUIAccess
    private void fileSelected(@Nullable VirtualFile file) {
        if (myToolWindow.isVisible()) {
            setFile(file);
        }
        else if (file != null) {
            myFile = file;
        }
    }

    private void setFile(@Nullable VirtualFile file) {
        boolean forceRebuild = !Comparing.equal(file, myFile);
        if (!forceRebuild && myStructureView != null) {
            StructureViewModel model = myStructureView.getTreeModel();
            StructureViewTreeElement treeElement = model.getRoot();
            Object value = treeElement.getValue();
            if (value == null || value instanceof PsiElement element && !element.isValid()) {
                forceRebuild = true;
            }
        }
        if (forceRebuild) {
            myFile = file;
            scheduleRebuild();
        }
    }

    @Override
    public void dispose() {
        myRebuildId++;
        Disposer.dispose(myTicker);
        if (myRebuildFuture != null) {
            myRebuildFuture.cancel(false);
        }
    }

    @Override
    @RequiredUIAccess
    public boolean selectCurrentElement(FileEditor fileEditor, VirtualFile file, boolean requestFocus) {
        Runnable runnable = () -> {
            if (!Comparing.equal(myFileEditor, fileEditor)) {
                myFile = file;
                rebuild();
            }
            if (myStructureView != null) {
                myStructureView.navigateToSelectedElement(requestFocus);
            }
        };

        if (myToolWindow.isVisible() && (myRebuildFuture == null || myRebuildFuture.isDone())) {
            runnable.run();
        }
        else {
            myPendingSelection = runnable;
        }
        return true;
    }

    private void scheduleRebuild() {
        getUIAccess().giveIfNeed(() -> {
            if (myRebuildFuture != null) {
                myRebuildFuture.cancel(false);
            }
            myRebuildFuture = getUIAccess().getScheduler().schedule(() -> {
                myRebuildFuture = null;
                rebuild();
            }, Registry.intValue("structureView.coalesceTime"), TimeUnit.MILLISECONDS);
        });
    }

    @RequiredUIAccess
    public void rebuild() {
        if (myProject.isDisposed() || myToolWindow.isDisposed()) {
            return;
        }

        int rebuildId = ++myRebuildId;

        if (myStructureView != null) {
            myStructureView.storeState();
            Disposer.dispose(myStructureView);
            myStructureView = null;
            myFileEditor = null;
        }

        if (myModuleStructure != null) {
            Disposer.dispose(myModuleStructure);
            myModuleStructure = null;
        }

        ContentManager contentManager = myToolWindow.getContentManager();
        contentManager.removeAllContents(true);
        if (!myToolWindow.isVisible()) {
            return;
        }

        VirtualFile file = myFile;
        if (file == null) {
            VirtualFile[] selectedFiles = FileEditorManager.getInstance(myProject).getSelectedFiles();
            if (selectedFiles.length > 0) {
                file = selectedFiles[0];
            }
        }

        if (file != null && file.isValid()) {
            if (file.isDirectory()) {
                showModule(contentManager, file);
            }
            else {
                FileEditor editor = FileEditorManager.getInstance(myProject).getSelectedEditor(file);
                if (editor != null) {
                    showFile(contentManager, editor, false);
                }
                else if (file.getLength() <= RawFileLoader.getInstance().getMaxIntellisenseFileSize()) {
                    showTempFileEditor(contentManager, file, rebuildId);
                    return;
                }
            }
        }

        finishRebuild(contentManager);
    }

    /**
     * The file is not open: its providers are asked in background, and the rebuild ends on the UI thread with a
     * temporary editor of the first one.
     */
    @RequiredUIAccess
    private void showTempFileEditor(ContentManager contentManager, VirtualFile file, int rebuildId) {
        UIAccess uiAccess = UIAccess.current();
        FileEditorProviderManagerEx.getInstanceEx().findProviders(myProject, file).whenCompleteAsync((providers, error) -> {
            // another rebuild was started meanwhile, or the wrapper is disposed
            if (rebuildId != myRebuildId || myProject.isDisposed() || myToolWindow.isDisposed()) {
                return;
            }
            if (error == null && !providers.isEmpty() && file.isValid()) {
                showFile(contentManager, providers.get(0).create(), true);
            }
            finishRebuild(contentManager);
        }, uiAccess);
    }

    @RequiredUIAccess
    private void finishRebuild(ContentManager contentManager) {
        if (contentManager.getContentCount() == 0) {
            Label label = Label.create(
                LanguageEditorLocalize.structureViewNothingToShow(),
                LabelOptions.builder().horizontalAlignment(HorizontalAlignment.CENTER).build()
            );
            addContent(contentManager, DockLayout.create().center(label), LocalizeValue.empty());
        }

        if (myPendingSelection != null) {
            Runnable selection = myPendingSelection;
            myPendingSelection = null;
            selection.run();
        }
    }

    @RequiredUIAccess
    private void showModule(ContentManager contentManager, VirtualFile directory) {
        if (!ProjectRootsUtil.isModuleContentRoot(directory, myProject)) {
            return;
        }

        Module module = ModuleUtilCore.findModuleForFile(directory, myProject);
        if (module == null) {
            return;
        }

        Disposable disposable = Disposable.newDisposable();
        Disposer.register(this, disposable);
        myModuleStructure = disposable;
        Component component = LanguageEditorInternalHelper.getInstance().createModuleStructureComponent(module, disposable);
        if (component != null) {
            addContent(contentManager, component, LocalizeValue.empty());
        }
    }

    @RequiredUIAccess
    private void showFile(ContentManager contentManager, FileEditor editor, boolean needDisposeEditor) {
        StructureViewBuilder structureViewBuilder = editor.isValid() ? editor.getStructureViewBuilder() : null;
        if (structureViewBuilder != null) {
            StructureView structureView = structureViewBuilder.createStructureView(StructureViewFactory.getInstance(myProject), editor, myProject);
            myStructureView = structureView;
            myFileEditor = editor;
            Disposer.register(this, structureView);

            if (structureView instanceof StructureViewComposite composite) {
                for (StructureViewComposite.StructureViewDescriptor view : composite.getStructureViews()) {
                    addView(contentManager, view.structureView, view.title);
                }
            }
            else {
                addView(contentManager, structureView, LocalizeValue.empty());
            }

            structureView.restoreState();
            structureView.centerSelectedRow();
        }

        if (needDisposeEditor) {
            Disposer.dispose(editor);
        }
    }

    @RequiredUIAccess
    private void addView(ContentManager contentManager, StructureView view, LocalizeValue title) {
        Component component = view.getUIComponent();
        if (component != null) {
            addContent(contentManager, component, title);
        }
    }

    @RequiredUIAccess
    private void addContent(ContentManager contentManager, Component component, LocalizeValue title) {
        component.addAttachListener(event -> followFocus());
        Content content = ContentFactory.getInstance().createUIContent(component, title.get(), false);
        contentManager.addContent(content);
    }
}
