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
package consulo.virtualFileSystem.fileWatcher.impl.ui;

import consulo.application.concurrent.coroutine.CurrentUICoroutineContext;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.InputBoxBuilder;
import consulo.ui.InputProblem;
import consulo.ui.Space;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.UIAction;
import consulo.ui.ValueComponent;
import consulo.ui.WidthAndHeight;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.layout.DockLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.fileWatcher.BackgroundTaskByVfsChangeManager;
import consulo.virtualFileSystem.fileWatcher.BackgroundTaskByVfsChangeProvider;
import consulo.virtualFileSystem.fileWatcher.BackgroundTaskByVfsChangeTask;
import consulo.virtualFileSystem.fileWatcher.impl.BackgroundTaskByVfsParametersImpl;
import consulo.virtualFileSystem.fileWatcher.impl.localize.FileWatcherLocalize;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The tasks which run when a file changes, in the order they run, with the parameters of the selected one.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
public final class BackgroundTasksDialogDescriptor extends DialogDescriptor {
    private static final int CHECK_COLUMN_WIDTH = 32;

    private final class AddTaskAction extends AddAction<BackgroundTaskByVfsChangeTask> {
        @RequiredUIAccess
        @Override
        public void updateAtUI(AnActionEvent e) {
            super.updateAtUI(e);
            if (myProviders.isEmpty()) {
                e.getPresentation().setEnabled(false);
            }
        }

        @RequiredUIAccess
        @Override
        protected void doAdd(AnActionEvent e) {
            if (myProviders.size() == 1) {
                askName(myProviders.getFirst());
                return;
            }

            ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
            for (BackgroundTaskByVfsChangeProvider provider : myProviders) {
                group.add(new DumbAwareAction(LocalizeValue.of(provider.getTemplateName())) {
                    @RequiredUIAccess
                    @Override
                    public void actionPerformed(AnActionEvent event) {
                        askName(provider);
                    }
                });
            }

            JBPopupFactory.getInstance().createActionGroupPopup(
                CommonLocalize.buttonAdd().get(),
                group.build(),
                e.getDataContext(),
                JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
                false
            ).showUnderneathOf(e);
        }
    }

    private final class EnabledEditor implements TableItemEditor<BackgroundTaskByVfsChangeTask, Boolean> {
        @RequiredUIAccess
        @Override
        public ValueComponent<Boolean> createComponent(BackgroundTaskByVfsChangeTask task) {
            return CheckBox.create(LocalizeValue.empty(), task.isEnabled());
        }

        @RequiredUIAccess
        @Override
        public void commit(BackgroundTaskByVfsChangeTask task, @Nullable Boolean value) {
            task.setEnabled(Boolean.TRUE.equals(value));
        }
    }

    private final Project myProject;
    private final VirtualFile myVirtualFile;
    private final List<BackgroundTaskByVfsChangeProvider> myProviders;
    private final MutableFlatDataModel<BackgroundTaskByVfsChangeTask> myTasks;
    private final Table<BackgroundTaskByVfsChangeTask> myTable;

    private @Nullable BackgroundTaskByVfsChangeLayout myParametersLayout;
    private @Nullable BackgroundTaskByVfsChangeTask myShownTask;
    private boolean myDisposed;

    /**
     * @param providers of the tasks which can be added for the file
     * @param tasks     copies, which are edited in place
     */
    @RequiredUIAccess
    public BackgroundTasksDialogDescriptor(
        Project project,
        VirtualFile virtualFile,
        List<BackgroundTaskByVfsChangeProvider> providers,
        List<BackgroundTaskByVfsChangeTask> tasks
    ) {
        super(FileWatcherLocalize.backgroundTasksDialogTitle());
        myProject = project;
        myVirtualFile = virtualFile;
        myProviders = providers;
        myTasks = FlatDataModel.of(tasks);

        myTable = Table.create(myTasks);
        myTable.setShowHeader(false);
        myTable.setSpeedSearchConverter(BackgroundTaskByVfsChangeTask::getName);
        myTable.addColumn(LocalizeValue.empty(), BackgroundTaskByVfsChangeTask::isEnabled)
            .setWidth(CHECK_COLUMN_WIDTH)
            .setResizable(false)
            .setRenderer(ComponentItemRenderer.reusable(
                () -> CheckBox.create(LocalizeValue.empty()),
                (checkBox, item) -> checkBox.setValue(Boolean.TRUE.equals(item.getValue()), false)
            ))
            .setEditor(new EnabledEditor());
        myTable.addColumn(LocalizeValue.empty(), BackgroundTaskByVfsChangeTask::getName);
    }

    @Override
    public String getDimensionServiceKey() {
        return "#BackgroundTaskByVfsChangeManageDialog";
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(56, 40);
    }

    @RequiredUIAccess
    @Override
    public Component getPreferredFocusedComponent() {
        return myTable;
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        Disposer.register(uiDisposable, () -> myDisposed = true);

        BackgroundTaskByVfsChangeLayout parametersLayout = new BackgroundTaskByVfsChangeLayout(
            myProject,
            myProject.getApplication().getInstance(DialogService.class),
            uiDisposable
        );
        parametersLayout.build();
        parametersLayout.getComponent().setEnabledRecursive(false);
        myParametersLayout = parametersLayout;

        DockLayout layout = DockLayout.create(Space.LARGE);
        layout.center(
            ToolbarDecoratorBuilderFactory.getInstance()
                .create(myTable)
                .addOrReplaceAction(new AddTaskAction())
                .addOrReplaceAction(new RemoveAction<BackgroundTaskByVfsChangeTask>() {
                    @RequiredUIAccess
                    @Override
                    protected void doRemove(BackgroundTaskByVfsChangeTask task, AnActionEvent e) {
                        remove(task);
                    }
                })
                .disableAction(EditAction.class)
                .build()
        );
        layout.bottom(parametersLayout.getComponent());

        myTable.addSelectListener(event -> showSelected());
        if (myTasks.getSize() > 0) {
            select(myTasks.get(0));
        }
        return layout;
    }

    @RequiredUIAccess
    private void select(BackgroundTaskByVfsChangeTask task) {
        myTable.deselectAll();
        myTable.select(task);
        myTable.scrollTo(task);
        showSelected();
    }

    /**
     * Puts the parameters of the selected task in the fields, after the ones of the task shown before were taken from there.
     */
    @RequiredUIAccess
    private void showSelected() {
        BackgroundTaskByVfsChangeTask selected = myTable.getSelectedItem();
        BackgroundTaskByVfsChangeLayout parametersLayout = myParametersLayout;
        if (parametersLayout == null || selected == myShownTask) {
            return;
        }

        storeParameters();
        myShownTask = selected;
        parametersLayout.reset(selected == null ? new BackgroundTaskByVfsParametersImpl(myProject) : selected.getParameters());
        parametersLayout.getComponent().setEnabledRecursive(selected != null);
    }

    @RequiredUIAccess
    private void storeParameters() {
        if (myParametersLayout != null && myShownTask != null) {
            myParametersLayout.apply(myShownTask.getParameters());
        }
    }

    @RequiredUIAccess
    private void askName(BackgroundTaskByVfsChangeProvider provider) {
        InputBoxBuilder.text()
            .title(FileWatcherLocalize.backgroundTasksAddTitle())
            .text(FileWatcherLocalize.backgroundTasksNameLabel())
            .value(provider.getTemplateName())
            .validator(name -> StringUtil.isEmptyOrSpaces(name)
                ? InputProblem.error(FileWatcherLocalize.backgroundTasksNameEmpty())
                : null)
            .showAsync(myTable)
            .whenComplete((name, error) -> {
                if (error == null) {
                    add(provider, name);
                }
            });
    }

    /**
     * The default parameters come from the module of the file or its SDK, so a task is created in the background.
     */
    @RequiredUIAccess
    private void add(BackgroundTaskByVfsChangeProvider provider, String name) {
        BackgroundTaskByVfsChangeManager manager = BackgroundTaskByVfsChangeManager.getInstance(myProject);
        CoroutineScope.launchAsync(
            CurrentUICoroutineContext.of(myProject.coroutineContext()),
            () -> Coroutine
                .first(ReadLock.<Object, BackgroundTaskByVfsChangeTask>apply(ignored -> manager.createTask(provider, myVirtualFile, name)))
                .then(UIAction.<BackgroundTaskByVfsChangeTask, Object>apply(task -> {
                    // the dialog can be closed by then
                    if (!myDisposed) {
                        myTable.stopEditing();
                        myTasks.add(task);
                        select(task);
                    }
                    return null;
                }))
        );
    }

    @RequiredUIAccess
    private void remove(BackgroundTaskByVfsChangeTask task) {
        int index = myTasks.indexOf(task);
        if (index < 0) {
            return;
        }

        myTable.stopEditing();
        myTasks.remove(task);
        int size = myTasks.getSize();
        if (size > 0) {
            select(myTasks.get(Math.min(index, size - 1)));
        }
        else {
            myTable.deselectAll();
            showSelected();
        }
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        if (value == getOkValue()) {
            myTable.stopEditing();
            storeParameters();
        }
        return true;
    }

    public List<BackgroundTaskByVfsChangeTask> getTasks() {
        List<BackgroundTaskByVfsChangeTask> tasks = new ArrayList<>(myTasks.getSize());
        for (BackgroundTaskByVfsChangeTask task : myTasks) {
            tasks.add(task);
        }
        return tasks;
    }
}
