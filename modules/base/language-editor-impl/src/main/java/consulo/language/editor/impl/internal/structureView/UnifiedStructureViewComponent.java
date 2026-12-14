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
package consulo.language.editor.impl.internal.structureView;

import consulo.navigation.NavigationRunner;
import consulo.application.dumb.DumbAware;
import consulo.application.dumb.IndexNotReadyException;
import consulo.dataContext.DataManager;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposer;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.structureView.StructureView;
import consulo.fileEditor.structureView.StructureViewFactory;
import consulo.fileEditor.structureView.StructureViewModel;
import consulo.fileEditor.structureView.event.FileEditorPositionListener;
import consulo.fileEditor.structureView.event.ModelListener;
import consulo.fileEditor.structureView.tree.*;
import consulo.language.editor.PlatformDataKeys;
import consulo.language.editor.PsiCopyPasteManager;
import consulo.language.editor.refactoring.ui.CopyPasteDelegator;
import consulo.language.editor.structureView.StructureViewFactoryEx;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiUtilCore;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.navigation.Navigatable;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.application.HelpManager;
import consulo.ui.Component;
import consulo.ui.Tree;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.event.KeyPressedEvent;
import consulo.ui.event.details.KeyCode;
import consulo.ui.ex.CopyProvider;
import consulo.ui.ex.CutProvider;
import consulo.ui.ex.OpenSourceUtil;
import consulo.ui.ex.PasteProvider;
import consulo.ui.ex.TreeExpander;
import consulo.ui.ex.action.*;
import consulo.ui.ex.localize.UILocalize;
import consulo.ui.ex.tree.UITreeState;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The structure of a file in the tool window, on every frontend.
 *
 * @author VISTALL
 * @since 2026-12-06
 */
class UnifiedStructureViewComponent implements StructureView, TreeActionsOwner, UiDataProvider {
    private static final Logger LOG = Logger.getInstance(UnifiedStructureViewComponent.class);

    private static final int REBUILD_DELAY_MILLIS = 200;
    private static final int SCROLL_TO_SOURCE_DELAY_MILLIS = 500;
    private static final int SCROLL_FROM_SOURCE_DELAY_MILLIS = 1000;

    private final Project myProject;
    private @Nullable FileEditor myFileEditor;
    private final StructureViewModel myTreeModel;
    private final StructureViewTree myStructureTree;
    private final Tree<AbstractTreeNode> myTree;
    private final DockLayout myRootLayout;
    private final CopyPasteDelegator myCopyPasteDelegator;
    private final List<UiDataProvider> myDataProviders;
    private final boolean myScrollToFromSource;
    private final String myHelpId;

    private @Nullable Future<?> myRebuildFuture;
    private @Nullable Future<?> myScrollFuture;
    private boolean myAutoscrollFeedback;
    private boolean myStateRestored;
    private boolean myStoreStateDisabled;
    private boolean myDisposed;

    @RequiredUIAccess
    UnifiedStructureViewComponent(StructureViewBuilderImpl builder) {
        Project project = builder.myProject;
        myProject = project;
        myFileEditor = builder.myFileEditor;
        myTreeModel = builder.myTreeModel;
        myDataProviders = List.copyOf(builder.myDataProviders);
        myScrollToFromSource = builder.myShowScrollToFromSourceActions;
        myHelpId = builder.myHelpId;

        TreeModelWrapper modelWrapper = new TreeModelWrapper(myTreeModel, this);
        Disposer.register(this, modelWrapper);

        myStructureTree = new StructureViewTree(project, myTreeModel, modelWrapper, builder.myShowRootNode, node -> {
            boolean canNavigate = node.calcNavigateOptions().canNavigateToSource();
            if (canNavigate) {
                NavigationRunner.navigate(project, node, true);
            }
            return canNavigate;
        });
        Disposer.register(this, myStructureTree);
        myTree = myStructureTree.getTree();
        myTree.setAllowMultipleSelect(true);

        myCopyPasteDelegator = new CopyPasteDelegator(project, myTree);

        ActionToolbar toolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(ActionPlaces.STRUCTURE_VIEW_TOOLBAR, createActionGroup(builder.myGroupByActions), ActionToolbar.Style.HORIZONTAL);
        toolbar.setTargetUIComponent(myTree);

        myRootLayout = DockLayout.create();
        myRootLayout.top(toolbar.getUIComponent());
        myRootLayout.center(ScrollableLayout.create(myTree));
        myRootLayout.putUserData(UiDataProvider.KEY, this);

        myTree.addContextMenuListener(this::showContextMenu);
        myTree.addKeyPressedListener(this::keyPressed);
        myTree.addSelectListener(event -> scrollToSourceLater());

        ModelListener modelListener = this::queueUpdate;
        modelWrapper.addModelListener(modelListener);
        FileEditorPositionListener positionListener = this::scrollFromSourceLater;
        modelWrapper.addEditorPositionListener(positionListener);
        Disposer.register(this, () -> {
            storeState();
            modelWrapper.removeModelListener(modelListener);
            modelWrapper.removeEditorPositionListener(positionListener);
        });
        StructureViewNodes.registerPsiListener(project, this, this::queueUpdate);

        restoreState();
        // otherwise on any tab switching selection will be staying at the top file node until we made a first caret move
        scrollFromSourceLater();
    }

    /**
     * The project may be moved to another ui while the view lives, so the one it has now is always asked for.
     */
    private UIAccess getUIAccess() {
        return myProject.getUIAccess();
    }

    private StructureViewFactoryImpl.State getSettings() {
        return ((StructureViewFactoryImpl) StructureViewFactory.getInstance(myProject)).getState();
    }

    @Override
    public @Nullable FileEditor getFileEditor() {
        return myFileEditor;
    }

    @Override
    public Component getUIComponent() {
        return myRootLayout;
    }

    @Override
    public StructureViewModel getTreeModel() {
        return myTreeModel;
    }

    private ActionGroup createActionGroup(List<AnAction> groupByActions) {
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        Sorter[] sorters = myTreeModel.getSorters();
        for (Sorter sorter : sorters) {
            if (sorter.isVisible()) {
                group.add(new TreeActionWrapper(sorter, this));
            }
        }
        if (sorters.length > 0) {
            group.addSeparator();
        }

        for (Grouper grouper : myTreeModel.getGroupers()) {
            group.add(new TreeActionWrapper(grouper, this));
        }
        for (AnAction action : groupByActions) {
            group.add(action);
        }
        for (Filter filter : myTreeModel.getFilters()) {
            group.add(new TreeActionWrapper(filter, this));
        }
        if (myTreeModel instanceof ProvidingTreeModel providingTreeModel) {
            for (NodeProvider provider : providingTreeModel.getNodeProviders()) {
                group.add(new TreeActionWrapper(provider, this));
            }
        }

        if (myScrollToFromSource) {
            addScrollActions(group);
        }
        return group.build();
    }

    private void addScrollActions(ActionGroup.Builder group) {
        group.addSeparator();
        group.add(new SettingToggleAction(
            UILocalize.autoscrollToSourceActionName(),
            UILocalize.autoscrollToSourceActionDescription(),
            PlatformIconGroup.generalAutoscrolltosource(),
            () -> getSettings().AUTOSCROLL_MODE,
            state -> getSettings().AUTOSCROLL_MODE = state
        ));
        group.add(new SettingToggleAction(
            UILocalize.autoscrollFromSourceActionName(),
            UILocalize.autoscrollFromSourceActionDescription(),
            PlatformIconGroup.generalAutoscrollfromsource(),
            () -> getSettings().AUTOSCROLL_FROM_SOURCE,
            state -> {
                getSettings().AUTOSCROLL_FROM_SOURCE = state;
                if (state) {
                    selectEditorElement(false);
                }
            }
        ));
    }

    // region updates

    private void queueUpdate() {
        getUIAccess().giveIfNeed(() -> {
            cancel(myRebuildFuture);
            myRebuildFuture = schedule(myStructureTree::rebuild, REBUILD_DELAY_MILLIS);
        });
    }

    private Future<?> schedule(Runnable runnable, int delayMillis) {
        return getUIAccess().getScheduler().schedule(() -> {
            if (!myDisposed && !myProject.isDisposed()) {
                runnable.run();
            }
        }, delayMillis, TimeUnit.MILLISECONDS);
    }

    private static void cancel(@Nullable Future<?> future) {
        if (future != null) {
            future.cancel(false);
        }
    }

    @Override
    @RequiredUIAccess
    public void setActionActive(String name, boolean state) {
        StructureViewFactoryEx.getInstanceEx(myProject).setActiveAction(name, state);
        myStructureTree.rebuild().thenRunAsync(this::expandMinimum, getUIAccess());
    }

    @Override
    public boolean isActionActive(String name) {
        return !myProject.isDisposed() && StructureViewFactoryEx.getInstanceEx(myProject).isActionActive(name);
    }

    // endregion

    // region state

    private CompletableFuture<?> expandMinimum() {
        return myStructureTree.expandLevels(StructureViewNodes.getMinimumExpandDepth(myTreeModel));
    }

    @Override
    public void storeState() {
        if (myDisposed || !myProject.isOpen() || myStoreStateDisabled || myFileEditor == null) {
            return;
        }
        UITreeState state = UITreeState.createOn(myTree);
        myFileEditor.putUserData(StructureViewNodes.STATE_KEY, state.isEmpty() ? null : state);
    }

    @Override
    public void disableStoreState() {
        myStoreStateDisabled = true;
    }

    @Override
    public void restoreState() {
        Object savedState = myFileEditor == null ? null : myFileEditor.getUserData(StructureViewNodes.STATE_KEY);
        if (myFileEditor != null && savedState instanceof UITreeState state) {
            myFileEditor.putUserData(StructureViewNodes.STATE_KEY, null);
            myStateRestored = true;
            myStructureTree.disableAutoExpand();
            logError(state.applyTo(myTree));
        }
        else if (!myStateRestored) {
            logError(expandMinimum());
        }
    }

    private static void logError(CompletableFuture<?> future) {
        future.whenComplete((ignored, error) -> {
            if (error != null) {
                LOG.warn("The state of the structure view was not restored", error);
            }
        });
    }

    // endregion

    // region selection

    @Override
    @RequiredUIAccess
    public boolean navigateToSelectedElement(boolean requestFocus) {
        selectEditorElement(requestFocus);
        return true;
    }

    @Override
    public void centerSelectedRow() {
        // selecting a node scrolls to it
    }

    @RequiredUIAccess
    private void selectEditorElement(boolean requestFocus) {
        PsiDocumentManager.getInstance(myProject).performWhenAllCommitted(() -> getUIAccess().giveIfNeed(() -> myStructureTree.select(
            () -> {
                try {
                    return myTreeModel.getCurrentEditorElement();
                }
                catch (IndexNotReadyException ignored) {
                    return null;
                }
            },
            false,
            () -> {
                myAutoscrollFeedback = true;
                if (requestFocus) {
                    myTree.focus();
                }
            }
        )));
    }

    @Override
    @RequiredUIAccess
    public @Nullable Object getSelectedValue() {
        List<AbstractTreeNode> nodes = myStructureTree.getSelectedNodes();
        return nodes.size() == 1 ? StructureViewNodes.unwrapValue(nodes.get(0)) : null;
    }

    @Override
    @RequiredUIAccess
    public CompletableFuture<Boolean> select(Object value, boolean requestFocus) {
        return myStructureTree.select(() -> value, false, () -> {
            myAutoscrollFeedback = true;
            if (requestFocus) {
                myTree.focus();
            }
        });
    }

    @Override
    @RequiredUIAccess
    public void addSelectionListener(Runnable listener) {
        myTree.addSelectListener(event -> listener.run());
    }

    private void scrollFromSourceLater() {
        getUIAccess().giveIfNeed(() -> {
            if (myDisposed || !myScrollToFromSource || !getSettings().AUTOSCROLL_FROM_SOURCE) {
                return;
            }
            cancel(myScrollFuture);
            myScrollFuture = schedule(() -> {
                if (!myTree.hasFocus()) {
                    selectEditorElement(false);
                }
            }, SCROLL_FROM_SOURCE_DELAY_MILLIS);
        });
    }

    @RequiredUIAccess
    private void scrollToSourceLater() {
        boolean selectedFromSource = myAutoscrollFeedback;
        myAutoscrollFeedback = false;
        if (selectedFromSource || !myScrollToFromSource || !getSettings().AUTOSCROLL_MODE || !myTree.hasFocus()) {
            return;
        }

        cancel(myScrollFuture);
        myScrollFuture = schedule(() -> {
            AbstractTreeNode node = myStructureTree.getSelectedNode();
            if (myFileEditor != null && node != null && node.calcNavigateOptions().canNavigateToSource()) {
                NavigationRunner.navigate(myProject, node, false);
            }
        }, SCROLL_TO_SOURCE_DELAY_MILLIS);
    }

    // endregion

    @RequiredUIAccess
    private void keyPressed(KeyPressedEvent event) {
        KeyCode keyCode = event.getInputDetails().getKeyCode();
        if (keyCode == KeyCode.ENTER) {
            OpenSourceUtil.openSourcesFrom(myProject, DataManager.getInstance().getDataContext(myTree), true);
        }
        else if (keyCode == KeyCode.ESCAPE) {
            PsiCopyPasteManager copyPasteManager = PsiCopyPasteManager.getInstance();
            boolean[] isCopied = new boolean[1];
            if (copyPasteManager.getElements(isCopied) != null && !isCopied[0]) {
                copyPasteManager.clear();
            }
        }
    }

    @RequiredUIAccess
    private void showContextMenu(ContextMenuEvent event) {
        CustomActionsSchema.getCorrectedActionAsync(IdeActions.GROUP_STRUCTURE_VIEW_POPUP).whenCompleteAsync((action, error) -> {
            if (myDisposed || !(action instanceof ActionGroup group)) {
                return;
            }
            ActionPopupMenu menu = ActionManager.getInstance().createActionPopupMenu(ActionPlaces.STRUCTURE_VIEW_POPUP, group);
            menu.setTargetComponent(myTree);
            menu.show(event.getComponent(), event.getInputDetails().getX(), event.getInputDetails().getY());
        }, getUIAccess());
    }

    @Override
    public void uiDataSnapshot(DataSink sink) {
        // the first one to answer for a key wins
        for (UiDataProvider dataProvider : myDataProviders) {
            sink.uiDataSnapshot(dataProvider);
        }

        List<AbstractTreeNode> nodes = myStructureTree.getSelectedNodes();

        sink.set(StructureView.KEY, this);
        sink.lazy(PsiElement.KEY, () -> {
            List<PsiElement> elements = getPsiElements(nodes);
            return elements.size() == 1 && elements.get(0).isValid() ? elements.get(0) : null;
        });
        sink.lazy(PsiElement.KEY_OF_ARRAY, () -> PsiUtilCore.toPsiElementArray(getPsiElements(nodes)));
        sink.set(FileEditor.KEY, myFileEditor);
        sink.set(CutProvider.KEY, myCopyPasteDelegator.getCutProvider());
        sink.set(CopyProvider.KEY, myCopyPasteDelegator.getCopyProvider());
        sink.set(PasteProvider.KEY, myCopyPasteDelegator.getPasteProvider());
        sink.set(Navigatable.KEY, nodes.isEmpty() ? null : nodes.get(0));
        sink.set(PlatformDataKeys.TREE_EXPANDER, TreeExpander.of(myTree));
        sink.set(HelpManager.HELP_ID, myHelpId);
        sink.set(Project.KEY, myProject);
    }

    private static List<PsiElement> getPsiElements(List<AbstractTreeNode> nodes) {
        List<PsiElement> elements = new ArrayList<>();
        for (AbstractTreeNode node : nodes) {
            collectPsiElements(StructureViewNodes.unwrapValue(node), elements);
        }
        return elements;
    }

    private static void collectPsiElements(@Nullable Object value, List<PsiElement> elements) {
        if (value instanceof PsiElement element) {
            elements.add(element);
        }
        else if (value instanceof Group group) {
            for (TreeElement child : group.getChildren()) {
                collectPsiElements(StructureViewNodes.unwrapValue(child), elements);
            }
        }
    }

    @Override
    @RequiredUIAccess
    public void dispose() {
        myDisposed = true;
        cancel(myRebuildFuture);
        cancel(myScrollFuture);
        myFileEditor = null;
    }

    private static class SettingToggleAction extends ToggleAction implements DumbAware {
        private final Supplier<Boolean> myGetter;
        private final Consumer<Boolean> mySetter;

        private SettingToggleAction(
            LocalizeValue text,
            LocalizeValue description,
            Image icon,
            Supplier<Boolean> getter,
            Consumer<Boolean> setter
        ) {
            super(text, description, icon);
            myGetter = getter;
            mySetter = setter;
        }

        @Override
        public boolean isSelected(AnActionEvent e) {
            return myGetter.get();
        }

        @Override
        @RequiredUIAccess
        public void setSelected(AnActionEvent e, boolean state) {
            mySetter.accept(state);
        }
    }
}
