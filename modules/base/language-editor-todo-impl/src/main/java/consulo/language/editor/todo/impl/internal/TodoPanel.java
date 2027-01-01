// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.todo.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.HelpManager;
import consulo.application.ui.util.TodoPanelSettings;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.RangeMarker;
import consulo.language.editor.todo.TodoConfiguration;
import consulo.language.editor.todo.TodoFilter;
import consulo.language.editor.todo.impl.internal.action.SetTodoFilterAction;
import consulo.language.editor.todo.impl.internal.localize.LanguageTodoLocalize;
import consulo.language.editor.todo.impl.internal.node.SmartTodoItemPointer;
import consulo.language.editor.todo.impl.internal.node.TodoFileNode;
import consulo.language.editor.todo.impl.internal.node.TodoItemNode;
import consulo.language.editor.todo.impl.internal.node.TodoTreeHelper;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRunner;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.Component;
import consulo.ui.Tree;
import consulo.ui.TreeExecutor;
import consulo.ui.TreeNode;
import consulo.ui.TreeStyle;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.ex.OccurenceNavigator;
import consulo.ui.ex.TreeExpander;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.ActionPopupMenu;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.CommonActionsManager;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.DumbAwareToggleAction;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.localize.UILocalize;
import consulo.ui.ex.tree.ApplicationTreeExecutorFactory;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LoadingLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.usage.UsageInfo;
import consulo.usage.UsagePreviewPanel;
import consulo.usage.UsagePreviewPanelFactory;
import consulo.usage.UsageViewPresentation;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * A tab of the tool window: the files of one kind with their items, and a preview of the selected item.
 *
 * @author Vladimir Kondratyev
 */
public class TodoPanel implements UiDataProvider, Disposable {
    private static final Logger LOG = Logger.getInstance(TodoPanel.class);

    public static final Key<TodoPanel> TODO_PANEL_DATA_KEY = Key.create("TodoPanel");

    private static final String HELP_ID = "find.todoList";
    private static final int SCROLL_DELAY_MILLIS = 500;

    /**
     * The items around the selected element.
     *
     * @param nextTarget null if there is no next item
     */
    private record Occurrences(
        List<AbstractTreeNode> next,
        @Nullable Navigatable nextTarget,
        List<AbstractTreeNode> previous,
        @Nullable Navigatable previousTarget
    ) {
        private static final Occurrences NONE = new Occurrences(List.of(), null, List.of(), null);
    }

    protected final Project myProject;
    private final TodoPanelSettings mySettings;
    private final boolean myCurrentFileMode;
    private final Content myContent;
    private final TodoTreeBuilder myTodoTreeBuilder;
    private final TodoTreeNavigator myNavigator;

    private final TreeExecutor myExecutor;
    private final Tree<AbstractTreeNode> myTree;
    private final TreeExpander myTreeExpander;
    private final MyOccurenceNavigator myOccurenceNavigator = new MyOccurenceNavigator();
    private final ActionToolbar myToolbar;
    private final TwoComponentSplitLayout mySplitLayout;
    private final LoadingLayout<DockLayout> myLoadingLayout;
    private final DockLayout myRootLayout;

    private @Nullable UsagePreviewPanel myPreview;
    private Occurrences myOccurrences = Occurrences.NONE;
    // the element below the root which was opened because it is new
    private @Nullable AbstractTreeNode myOpenedNode;
    private int myRefreshCount;
    private @Nullable Future<?> myScrollFuture;
    private int myOccurrencesRequest;
    private int myPreviewRequest;
    private boolean myLoaded;
    private boolean mySelectedByCode;
    private volatile boolean myDisposed;

    /**
     * @param currentFileMode if {@code true} then view doesn't have "Group By Packages" and "Flatten Packages" actions.
     */
    @RequiredUIAccess
    public TodoPanel(Project project, TodoPanelSettings settings, boolean currentFileMode, Content content, TodoTreeBuilder treeBuilder) {
        myProject = project;
        mySettings = settings;
        myCurrentFileMode = currentFileMode;
        myContent = content;
        myTodoTreeBuilder = treeBuilder;
        Disposer.register(this, treeBuilder);

        treeBuilder.init();
        TodoTreeStructure structure = treeBuilder.getTodoTreeStructure();
        structure.setShownPackages(settings.arePackagesShown);
        structure.setShownModules(settings.areModulesShown);
        structure.setFlattenPackages(settings.areFlattenPackages);
        updateTodoFilter();
        myNavigator = new TodoTreeNavigator(structure);

        myExecutor = project.getApplication().getInstance(ApplicationTreeExecutorFactory.class).forBackgroundThreadWithReadAction(this);
        myTree = createTree(structure);
        myTreeExpander = TreeExpander.of(myTree);

        mySplitLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        mySplitLayout.setFirstComponent(ScrollableLayout.create(myTree));

        myLoadingLayout = LoadingLayout.create(DockLayout.create(), this);

        myToolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(ActionPlaces.TODO_VIEW_TOOLBAR, createToolbarActions(), ActionToolbar.Style.VERTICAL);
        myToolbar.setTargetUIComponent(myTree);

        myRootLayout = DockLayout.create();
        myRootLayout.left(myToolbar.getUIComponent());
        myRootLayout.center(myLoadingLayout);
        myRootLayout.putUserData(UiDataProvider.KEY, this);

        updatePreviewPanel();
        myLoadingLayout.startLoading();
        treeBuilder.setUpdateListener(() -> getUIAccess().give(this::refreshTree));
    }

    public Component getUIComponent() {
        return myRootLayout;
    }

    /**
     * What is above the tree and its preview.
     */
    @RequiredUIAccess
    protected void setTopComponent(Component component) {
        myRootLayout.top(component);
    }

    protected TodoTreeBuilder getTreeBuilder() {
        return myTodoTreeBuilder;
    }

    public Tree<AbstractTreeNode> getTree() {
        return myTree;
    }

    public OccurenceNavigator getOccurenceNavigator() {
        return myOccurenceNavigator;
    }

    /**
     * The project may be moved to another ui while the panel lives, so the one it has now is always asked for.
     */
    protected UIAccess getUIAccess() {
        return myProject.getUIAccess();
    }

    /**
     * @param updatable whether the panel is seen, nothing is searched while it is not
     */
    public void setUpdatable(boolean updatable) {
        myTodoTreeBuilder.setUpdatable(updatable);
    }

    // region settings

    public boolean isModulesShown() {
        return mySettings.areModulesShown;
    }

    @RequiredUIAccess
    public void setModulesShown(boolean state) {
        mySettings.areModulesShown = state;
        myTodoTreeBuilder.getTodoTreeStructure().setShownModules(state);
        refreshTree();
    }

    public boolean isPackagesShown() {
        return mySettings.arePackagesShown;
    }

    @RequiredUIAccess
    public void setPackagesShown(boolean state) {
        mySettings.arePackagesShown = state;
        myTodoTreeBuilder.getTodoTreeStructure().setShownPackages(state);
        refreshTree();
    }

    public boolean isFlattenPackages() {
        return mySettings.areFlattenPackages;
    }

    @RequiredUIAccess
    public void setFlattenPackages(boolean state) {
        mySettings.areFlattenPackages = state;
        myTodoTreeBuilder.getTodoTreeStructure().setFlattenPackages(state);
        refreshTree();
    }

    void rebuildCache() {
        myTodoTreeBuilder.rebuildCache();
    }

    /**
     * Updates current filter. If previously set filter was removed then empty filter is set.
     */
    @RequiredUIAccess
    void updateTodoFilter() {
        setTodoFilter(TodoConfiguration.getInstance().getTodoFilter(mySettings.todoFilterName));
    }

    /**
     * Sets specified {@code TodoFilter}. The method also updates window's title.
     */
    @RequiredUIAccess
    private void setTodoFilter(@Nullable TodoFilter filter) {
        // Clear name of current filter if it was removed from configuration.
        String filterName = filter != null ? filter.getName() : null;
        mySettings.todoFilterName = filterName;
        // Update filter
        myTodoTreeBuilder.getTodoTreeStructure().setTodoFilter(filter);
        myTodoTreeBuilder.rebuildCache();
        // Update content's title
        myContent.setDescription(filterName);
    }

    protected void setDisplayName(LocalizeValue tabName) {
        myContent.setDisplayName(tabName.get());
    }

    // endregion

    // region components

    @RequiredUIAccess
    private Tree<AbstractTreeNode> createTree(TodoTreeStructure structure) {
        Tree<AbstractTreeNode> tree = Tree.create(null, new TodoTreeModel(structure), myExecutor);
        Disposer.register(this, tree.destroyHook());
        // an item with several lines shows all of them
        tree.addStyle(TreeStyle.UNSTABLE_HEIGHT);
        tree.setSpeedSearchConverter(node -> node.getValue() == null ? "" : node.getValue().getPresentation().getPresentableText().get());
        tree.addSelectListener(event -> selectionChanged());
        tree.addDoubleClickListener(event -> {
            if (event.getValue().getValue() instanceof TodoItemNode) {
                navigateToSelected(true);
            }
        });
        tree.addContextMenuListener(this::showContextMenu);
        DumbAwareAction.create(e -> {
            if (getSelectedNode() instanceof TodoItemNode) {
                navigateToSelected(false);
            }
        }).registerCustomShortcutSet(CommonShortcuts.ENTER, tree, this);
        return tree;
    }

    private ActionGroup createToolbarActions() {
        CommonActionsManager actionsManager = CommonActionsManager.getInstance();
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        group.add(actionsManager.createPrevOccurenceAction(myOccurenceNavigator));
        group.add(actionsManager.createNextOccurenceAction(myOccurenceNavigator));
        group.add(new SetTodoFilterAction(myProject, mySettings, this::setTodoFilter));
        group.add(createAutoScrollToSourceAction());
        if (!myCurrentFileMode) {
            group.add(createGroupByActionGroup());
        }
        group.add(new MyPreviewAction());
        return group.build();
    }

    static ActionGroup createGroupByActionGroup() {
        return (ActionGroup) Objects.requireNonNull(ActionManager.getInstance().getAction("TodoViewGroupByGroup"));
    }

    AnAction createAutoScrollToSourceAction() {
        return new MyAutoScrollToSourceAction();
    }

    @RequiredUIAccess
    private void showContextMenu(ContextMenuEvent event) {
        ActionManager actionManager = ActionManager.getInstance();
        CommonActionsManager actionsManager = CommonActionsManager.getInstance();
        ActionGroup group = ActionGroup.newImmutableBuilder()
            .add(actionManager.getAction(IdeActions.ACTION_EDIT_SOURCE))
            .addSeparator()
            .add(actionsManager.createExpandAllAction(myTreeExpander))
            .add(actionsManager.createCollapseAllAction(myTreeExpander))
            .addSeparator()
            .add(actionManager.getAction(IdeActions.GROUP_VERSION_CONTROLS))
            .build();
        ActionPopupMenu menu = actionManager.createActionPopupMenu(ActionPlaces.TODO_VIEW_POPUP, group);
        menu.setTargetComponent(myTree);
        menu.show(event.getComponent(), event.getInputDetails().getX(), event.getInputDetails().getY());
    }

    // endregion

    // region tree

    /**
     * Reads the elements again. What is open stays so, and the selected item is found again if it is in another place now.
     */
    @RequiredUIAccess
    private void refreshTree() {
        if (myDisposed) {
            return;
        }
        if (!myLoaded) {
            myLoaded = true;
            // a tree which is not on the screen may put off reading its elements
            myLoadingLayout.stopLoading(layout -> layout.center(mySplitLayout));
        }
        myRefreshCount++;
        AbstractTreeNode selected = getSelectedNode();
        myTree.refreshAll()
            .thenComposeAsync(ignored -> openFirstNode(), getUIAccess())
            .whenCompleteAsync((ignored, error) -> {
                if (error != null) {
                    LOG.warn("The tree is not updated", error);
                }
                if (myDisposed) {
                    return;
                }
                if (selected != null && getSelectedNode() == null) {
                    selectAgain(selected);
                }
                updateOccurrences();
                updatePreview();
            }, getUIAccess());
    }

    @RequiredUIAccess
    private CompletableFuture<?> openFirstNode() {
        TreeNode<AbstractTreeNode> root = myDisposed ? null : myTree.getRootNode();
        if (root == null) {
            return CompletableFuture.completedFuture(null);
        }
        // a tree which was not on the screen before the refresh may have no children yet
        return root.findChild(value -> true).thenComposeAsync(this::openNewNode, getUIAccess());
    }

    @RequiredUIAccess
    private CompletableFuture<?> openNewNode(@Nullable TreeNode<AbstractTreeNode> node) {
        if (myDisposed) {
            return CompletableFuture.completedFuture(null);
        }
        AbstractTreeNode value = node == null || node.isLeaf() ? null : node.getValue();
        if (value == null) {
            myOpenedNode = null;
            return CompletableFuture.completedFuture(null);
        }
        if (value.equals(myOpenedNode) || !myTodoTreeBuilder.getTodoTreeStructure().isAutoExpandNode(value)) {
            return CompletableFuture.completedFuture(null);
        }
        if (myTree.getSelectedNode() == null) {
            mySelectedByCode = true;
            myTree.select(node);
        }
        int refreshCount = myRefreshCount;
        return myTree.expand(node).whenCompleteAsync((ignored, error) -> {
            // another refresh may have replaced the node before it was open, then this one opens it again
            if (error == null && refreshCount == myRefreshCount) {
                myOpenedNode = value;
            }
        }, getUIAccess());
    }

    @RequiredUIAccess
    private void selectAgain(AbstractTreeNode selected) {
        myExecutor.execute(myTree, () -> findPath(selected)).whenCompleteAsync((path, error) -> {
            if (path != null && !path.isEmpty() && !myDisposed && myTree.getSelectedNode() == null) {
                select(path);
            }
        }, getUIAccess());
    }

    @RequiredReadAction
    private List<AbstractTreeNode> findPath(AbstractTreeNode node) {
        if (node instanceof TodoItemNode itemNode) {
            SmartTodoItemPointer pointer = itemNode.getValue();
            return pointer == null ? List.of() : myNavigator.findPath(getFile(pointer), pointer.getTodoItem());
        }
        if (node instanceof TodoFileNode fileNode) {
            PsiFile file = fileNode.getValue();
            return file == null || !file.isValid() ? List.of() : myNavigator.findPath(file.getVirtualFile(), null);
        }
        return List.of();
    }

    @RequiredUIAccess
    private CompletableFuture<?> select(List<AbstractTreeNode> path) {
        TreeNode<AbstractTreeNode> root = myTree.getRootNode();
        if (root == null) {
            return CompletableFuture.completedFuture(null);
        }
        return findNode(root, path, 0).whenCompleteAsync((node, error) -> {
            if (node != null && !myDisposed) {
                mySelectedByCode = true;
                myTree.select(node);
            }
        }, getUIAccess());
    }

    private static CompletableFuture<@Nullable TreeNode<AbstractTreeNode>> findNode(
        TreeNode<AbstractTreeNode> parent,
        List<AbstractTreeNode> path,
        int index
    ) {
        AbstractTreeNode value = path.get(index);
        return parent.findChild(value::equals).thenCompose(
            node -> node == null || index == path.size() - 1 ? CompletableFuture.completedFuture(node) : findNode(node, path, index + 1)
        );
    }

    private @Nullable AbstractTreeNode getSelectedNode() {
        TreeNode<AbstractTreeNode> node = myTree.getSelectedNode();
        return node == null ? null : node.getValue();
    }

    private List<AbstractTreeNode> getSelectedPath() {
        List<AbstractTreeNode> path = new ArrayList<>();
        for (TreeNode<AbstractTreeNode> node : myTree.getSelectedPath()) {
            // the root is not shown
            if (node.getValue() != null) {
                path.add(node.getValue());
            }
        }
        return path;
    }

    // endregion

    // region selection

    @RequiredUIAccess
    private void selectionChanged() {
        updateOccurrences();
        updatePreview();

        boolean selectedByCode = mySelectedByCode;
        mySelectedByCode = false;
        if (myScrollFuture != null) {
            myScrollFuture.cancel(false);
            myScrollFuture = null;
        }
        if (!selectedByCode && mySettings.isAutoScrollToSource && myTree.hasFocus()) {
            myScrollFuture = getUIAccess().getScheduler().schedule(() -> {
                if (!myDisposed && !myProject.isDisposed()) {
                    navigateToSelected(false);
                }
            }, SCROLL_DELAY_MILLIS, TimeUnit.MILLISECONDS);
        }
    }

    /**
     * Finds the items around the selected one, so the actions have nothing to read when they are asked.
     */
    @RequiredUIAccess
    private void updateOccurrences() {
        int request = ++myOccurrencesRequest;
        List<AbstractTreeNode> path = getSelectedPath();
        myExecutor.execute(myTree, () -> {
            List<AbstractTreeNode> next = myNavigator.findNext(path);
            List<AbstractTreeNode> previous = myNavigator.findPrevious(path);
            return new Occurrences(next, createNavigatable(next), previous, createNavigatable(previous));
        }).whenCompleteAsync((occurrences, error) -> {
            if (request == myOccurrencesRequest && !myDisposed) {
                myOccurrences = occurrences == null ? Occurrences.NONE : occurrences;
                myToolbar.updateActionsAsync();
            }
        }, getUIAccess());
    }

    private @Nullable Navigatable createNavigatable(List<AbstractTreeNode> path) {
        return !path.isEmpty() && path.getLast() instanceof TodoItemNode itemNode ? createNavigatable(itemNode) : null;
    }

    private @Nullable Navigatable createNavigatable(TodoItemNode itemNode) {
        SmartTodoItemPointer pointer = itemNode.getValue();
        if (pointer == null || !pointer.getRangeMarker().isValid()) {
            return null;
        }
        return OpenFileDescriptorFactory.getInstance(myProject)
            .newBuilder(getFile(pointer))
            .offset(pointer.getRangeMarker().getStartOffset())
            .build();
    }

    private static VirtualFile getFile(SmartTodoItemPointer pointer) {
        return pointer.getTodoItem().getFile().getVirtualFile();
    }

    /**
     * @return the item, or the first one of the file
     */
    @RequiredReadAction
    private @Nullable TodoItemNode findItem(List<AbstractTreeNode> path) {
        if (path.isEmpty()) {
            return null;
        }
        List<AbstractTreeNode> itemPath = myNavigator.findFirst(path);
        return !itemPath.isEmpty() && itemPath.getLast() instanceof TodoItemNode itemNode ? itemNode : null;
    }

    @RequiredUIAccess
    private void navigateToSelected(boolean requestFocus) {
        AbstractTreeNode node = getSelectedNode();
        if (!(node instanceof TodoItemNode || node instanceof TodoFileNode)) {
            return;
        }
        List<AbstractTreeNode> path = getSelectedPath();
        myExecutor.execute(myTree, () -> {
            TodoItemNode itemNode = findItem(path);
            return itemNode == null ? null : createNavigatable(itemNode);
        }).whenCompleteAsync((navigatable, error) -> {
            if (navigatable != null && !myDisposed) {
                NavigationRunner.navigate(myProject, navigatable, requestFocus);
            }
        }, getUIAccess());
    }

    // endregion

    // region preview

    @RequiredUIAccess
    private void updatePreviewPanel() {
        UsagePreviewPanel preview = myPreview;
        if (mySettings.showPreview == (preview != null)) {
            return;
        }
        if (preview != null) {
            myPreview = null;
            mySplitLayout.setSecondComponent(null);
            Disposer.dispose(preview);
            return;
        }
        preview = UsagePreviewPanelFactory.getInstance().createPreviewPanel(myProject, new UsageViewPresentation(), true);
        Disposer.register(this, preview);
        myPreview = preview;
        mySplitLayout.setSecondComponent(preview.getUIComponent());
        updatePreview();
    }

    @RequiredUIAccess
    private void updatePreview() {
        if (myPreview == null) {
            return;
        }
        int request = ++myPreviewRequest;
        List<AbstractTreeNode> path = getSelectedPath();
        myExecutor.execute(myTree, () -> createUsages(findItem(path))).whenCompleteAsync((usages, error) -> {
            UsagePreviewPanel preview = myPreview;
            if (request == myPreviewRequest && preview != null && !myDisposed) {
                preview.updateLayout(usages == null || usages.isEmpty() ? null : usages);
            }
        }, getUIAccess());
    }

    @RequiredReadAction
    private List<UsageInfo> createUsages(@Nullable TodoItemNode itemNode) {
        SmartTodoItemPointer pointer = itemNode == null ? null : itemNode.getValue();
        PsiFile file = pointer == null ? null : PsiDocumentManager.getInstance(myProject).getPsiFile(pointer.getDocument());
        if (file == null) {
            return List.of();
        }
        List<RangeMarker> markers = new ArrayList<>();
        markers.add(pointer.getRangeMarker());
        markers.addAll(pointer.getAdditionalRangeMarkers());

        List<UsageInfo> usages = new ArrayList<>();
        for (RangeMarker marker : markers) {
            if (marker.isValid()) {
                usages.add(new UsageInfo(file, marker.getStartOffset(), marker.getEndOffset()));
            }
        }
        return usages;
    }

    // endregion

    @Override
    public void uiDataSnapshot(DataSink sink) {
        sink.set(Project.KEY, myProject);
        sink.set(HelpManager.HELP_ID, HELP_ID);
        sink.set(TODO_PANEL_DATA_KEY, this);
        sink.set(OccurenceNavigator.KEY, myOccurenceNavigator);

        AbstractTreeNode node = getSelectedNode();
        List<AbstractTreeNode> path = getSelectedPath();
        if (node instanceof TodoItemNode itemNode) {
            sink.set(Navigatable.KEY, createNavigatable(itemNode));
        }
        else if (node instanceof TodoFileNode) {
            sink.lazy(Navigatable.KEY, () -> {
                TodoItemNode itemNode = findItem(path);
                return itemNode == null ? null : createNavigatable(itemNode);
            });
        }

        PsiFile file = getFile(node);
        if (file != null && file.getVirtualFile() != null) {
            sink.set(VirtualFile.KEY, file.getVirtualFile());
            sink.set(VirtualFile.KEY_OF_ARRAY, new VirtualFile[]{file.getVirtualFile()});
        }
        sink.lazy(PsiElement.KEY, () -> {
            PsiElement element = TodoTreeHelper.getSelectedElement(node);
            return element == null ? file : element;
        });
    }

    private static @Nullable PsiFile getFile(@Nullable AbstractTreeNode node) {
        if (node instanceof TodoFileNode fileNode) {
            return fileNode.getValue();
        }
        SmartTodoItemPointer pointer = node instanceof TodoItemNode itemNode ? itemNode.getValue() : null;
        return pointer == null ? null : pointer.getTodoItem().getFile();
    }

    @Override
    public void dispose() {
        myDisposed = true;
        if (myScrollFuture != null) {
            myScrollFuture.cancel(false);
        }
    }

    /**
     * Provides support for "Ctrl+Alt+Up/Down" navigation.
     */
    private final class MyOccurenceNavigator implements OccurenceNavigator {
        @Override
        public boolean hasNextOccurence() {
            return myOccurrences.nextTarget() != null;
        }

        @Override
        public boolean hasPreviousOccurence() {
            return myOccurrences.previousTarget() != null;
        }

        @RequiredUIAccess
        @Override
        public @Nullable OccurenceInfo goNextOccurence() {
            return go(myOccurrences.next(), myOccurrences.nextTarget());
        }

        @RequiredUIAccess
        @Override
        public @Nullable OccurenceInfo goPreviousOccurence() {
            return go(myOccurrences.previous(), myOccurrences.previousTarget());
        }

        @RequiredUIAccess
        private @Nullable OccurenceInfo go(List<AbstractTreeNode> path, @Nullable Navigatable target) {
            if (target == null) {
                return null;
            }
            // they are around the old place until the new item is selected
            myOccurrences = Occurrences.NONE;
            select(path);
            return new OccurenceInfo(target, -1, -1);
        }

        @Override
        public String getNextOccurenceActionName() {
            return LanguageTodoLocalize.actionNextTodo().get();
        }

        @Override
        public String getPreviousOccurenceActionName() {
            return LanguageTodoLocalize.actionPreviousTodo().get();
        }
    }

    private final class MyAutoScrollToSourceAction extends DumbAwareToggleAction {
        private MyAutoScrollToSourceAction() {
            super(
                UILocalize.autoscrollToSourceActionName(),
                UILocalize.autoscrollToSourceActionDescription(),
                PlatformIconGroup.generalAutoscrolltosource()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent e) {
            return mySettings.isAutoScrollToSource;
        }

        @RequiredUIAccess
        @Override
        public void setSelected(AnActionEvent e, boolean state) {
            mySettings.isAutoScrollToSource = state;
            if (state) {
                navigateToSelected(false);
            }
        }
    }

    private final class MyPreviewAction extends DumbAwareToggleAction {
        private MyPreviewAction() {
            super(LanguageTodoLocalize.actionPreviewSource(), LocalizeValue.empty(), PlatformIconGroup.actionsPreviewdetails());
        }

        @Override
        public boolean isSelected(AnActionEvent e) {
            return mySettings.showPreview;
        }

        @RequiredUIAccess
        @Override
        public void setSelected(AnActionEvent e, boolean state) {
            mySettings.showPreview = state;
            updatePreviewPanel();
        }
    }
}
