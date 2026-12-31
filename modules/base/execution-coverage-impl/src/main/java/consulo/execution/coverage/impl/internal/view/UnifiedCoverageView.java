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
package consulo.execution.coverage.impl.internal.view;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.HelpManager;
import consulo.application.dumb.DumbAware;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.RunConfigurationEditor;
import consulo.execution.RunManager;
import consulo.execution.RunnerAndConfigurationSettings;
import consulo.execution.configuration.RunConfigurationBase;
import consulo.execution.coverage.CoverageDataManager;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.CoverageViewManager;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.execution.coverage.view.CoverageListNode;
import consulo.execution.coverage.view.CoverageViewColumn;
import consulo.execution.coverage.view.CoverageViewExtension;
import consulo.execution.localize.ExecutionLocalize;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.TextEditor;
import consulo.fileEditor.event.FileEditorManagerEvent;
import consulo.fileEditor.event.FileEditorManagerListener;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRunner;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.Component;
import consulo.ui.HorizontalAlignment;
import consulo.ui.Hyperlink;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.Tree;
import consulo.ui.TreeExecutor;
import consulo.ui.TreeNode;
import consulo.ui.TreeTable;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.event.KeyPressedEvent;
import consulo.ui.event.details.InputDetails;
import consulo.ui.event.details.KeyCode;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.ActionPopupMenu;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.CloseTabToolbarAction;
import consulo.ui.ex.action.ContextHelpAction;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.action.ToggleAction;
import consulo.ui.ex.localize.UILocalize;
import consulo.ui.ex.tree.AbstractTreeStructure;
import consulo.ui.ex.tree.AlphaComparator;
import consulo.ui.ex.tree.ApplicationTreeExecutorFactory;
import consulo.ui.ex.tree.NodeDescriptor;
import consulo.ui.ex.tree.TreeStructureWrappenModel;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.PlaceholderLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.util.dataholder.Key;
import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.ProjectLevelVcsManager;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.status.FileStatus;
import consulo.virtualFileSystem.status.FileStatusListener;
import consulo.virtualFileSystem.status.FileStatusManager;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The elements of a coverage suite as a tree, with the coverage of each one in the columns.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
public class UnifiedCoverageView implements UiDataProvider, Disposable {
    static final Key<UnifiedCoverageView> KEY = Key.create(UnifiedCoverageView.class);

    private static final Logger LOG = Logger.getInstance(UnifiedCoverageView.class);

    private static final String TOOLBAR_PLACE = "CoverageView";
    private static final String POPUP_PLACE = "CoverageViewPopup";
    private static final String HELP_ID = "reference.toolWindows.Coverage";

    // the root with its elements
    private static final int OPENED_LEVELS = 2;
    private static final int COLUMN_WIDTH = 110;
    private static final int UPDATE_DELAY_MILLIS = 200;
    private static final int SCROLL_DELAY_MILLIS = 500;

    private final Project myProject;
    private final CoverageSuitesBundle mySuitesBundle;
    private final CoverageViewManager.StateBean myStateBean;
    private final CoverageViewExtension myExtension;
    private volatile CoverageNodeFilter myNodeFilter;
    private final Consumer<UnifiedCoverageView> myDisposeHandler;
    private final TreeExecutor myExecutor;
    private final TreeTable<AbstractTreeNode> myTree;
    private final PlaceholderLayout myContentLayout;
    private final Hyperlink myShowUnmodifiedLink;
    private final Hyperlink myShowFullyCoveredLink;
    private final DockLayout myRootLayout;

    private volatile @Nullable AbstractTreeNode myRootNode;
    private @Nullable Future<?> myUpdateFuture;
    private @Nullable Future<?> myScrollFuture;
    private boolean mySelectedFromSource;
    private boolean myDisposed;

    @RequiredUIAccess
    UnifiedCoverageView(
        Project project,
        CoverageSuitesBundle suitesBundle,
        CoverageViewManager.StateBean stateBean,
        Consumer<UnifiedCoverageView> disposeHandler
    ) {
        myProject = project;
        mySuitesBundle = suitesBundle;
        myStateBean = stateBean;
        myDisposeHandler = disposeHandler;
        myExtension = suitesBundle.getCoverageEngine().createCoverageViewExtension(project, suitesBundle, stateBean);
        myNodeFilter = createNodeFilter();

        myExecutor = project.getApplication().getInstance(ApplicationTreeExecutorFactory.class).forBackgroundThreadWithReadAction(this);
        myTree = createTree();
        Disposer.register(this, myTree.destroyHook());

        myShowUnmodifiedLink = createFilterLink(
            ExecutionCoverageLocalize.coverageShowUnmodifiedElements(myExtension.getElementsName()),
            () -> myStateBean.myShowOnlyModified = false
        );
        myShowFullyCoveredLink = createFilterLink(
            ExecutionCoverageLocalize.coverageShowFullyCoveredElements(myExtension.getElementsName()),
            () -> myStateBean.myHideFullyCovered = false
        );

        myContentLayout = PlaceholderLayout.create();
        myContentLayout.setPlaceholder(createEmptyComponent());
        myContentLayout.setContent(ScrollableLayout.create(myTree));
        myContentLayout.setPlaceholderVisibility(this::isEmpty);

        ActionToolbar toolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(TOOLBAR_PLACE, createToolbarActions(), ActionToolbar.Style.HORIZONTAL);
        toolbar.setTargetUIComponent(myTree);

        myRootLayout = DockLayout.create();
        myRootLayout.top(toolbar.getUIComponent());
        myRootLayout.center(myContentLayout);
        myRootLayout.putUserData(UiDataProvider.KEY, this);

        installListeners();
        whenUpdated(myTree.expandAll(OPENED_LEVELS));
    }

    public Component getUIComponent() {
        return myRootLayout;
    }

    public TreeTable<AbstractTreeNode> getTree() {
        return myTree;
    }

    CoverageSuitesBundle getSuitesBundle() {
        return mySuitesBundle;
    }

    /**
     * The project may be moved to another ui while the view lives, so the one it has now is always asked for.
     */
    private UIAccess getUIAccess() {
        return myProject.getUIAccess();
    }

    // region components

    @RequiredUIAccess
    private TreeTable<AbstractTreeNode> createTree() {
        // the tree does not show what it is built on, so the root is the one child of nothing
        TreeTable<AbstractTreeNode> tree = TreeTable.create(null, new CoverageTreeModel(), myExecutor);
        tree.setTreeColumnHeader(ExecutionCoverageLocalize.coverageViewElement());
        for (CoverageViewColumn column : myExtension.createColumns()) {
            tree.addColumn(column.getHeader(), column::getValue)
                .setRenderer((presentation, item) -> {
                    if (item.getValue() != null) {
                        presentation.append(item.getValue().toString());
                    }
                })
                .setHorizontalAlignment(HorizontalAlignment.RIGHT)
                .setWidth(COLUMN_WIDTH)
                .setSortable(Comparator.naturalOrder());
        }
        tree.setSpeedSearchConverter(node -> node.getValue() == null ? "" : StringUtil.notNullize(node.getValue().getName()));
        return tree;
    }

    @RequiredUIAccess
    private Component createEmptyComponent() {
        VerticalLayout layout = VerticalLayout.create();
        layout.add(Label.create(ExecutionCoverageLocalize.coverageViewNoCoverageResults()));

        RunConfigurationBase configuration = mySuitesBundle.getRunConfiguration();
        if (configuration != null) {
            Hyperlink link = Hyperlink.create(ExecutionCoverageLocalize.coverageViewEditRunConfiguration1());
            link.addHyperlinkListener(event -> editConfiguration(configuration.getName()));

            HorizontalLayout line = HorizontalLayout.create();
            line.add(Label.create(ExecutionCoverageLocalize.coverageViewEditRunConfiguration0()));
            line.add(link);
            line.add(Label.create(ExecutionCoverageLocalize.coverageViewEditRunConfiguration2()));
            layout.add(line);
        }
        layout.add(myShowUnmodifiedLink);
        layout.add(myShowFullyCoveredLink);
        return layout;
    }

    @RequiredUIAccess
    private Hyperlink createFilterLink(LocalizeValue text, Runnable filterReset) {
        Hyperlink link = Hyperlink.create(text);
        link.addHyperlinkListener(event -> {
            filterReset.run();
            rebuild();
        });
        link.setVisible(false);
        return link;
    }

    @RequiredUIAccess
    private void editConfiguration(String name) {
        RunnerAndConfigurationSettings settings = RunManager.getInstance(myProject).findConfigurationByName(name);
        if (settings == null) {
            MessageBoxes.okError(ExecutionCoverageLocalize.coverageViewConfigurationWasNotFound(name)).showAsync(myProject);
            return;
        }
        RunConfigurationEditor.getInstance(myProject)
            .editConfiguration(myProject, settings, ExecutionLocalize.editRunConfigurationForItemDialogTitle(name));
    }

    private ActionGroup createToolbarActions() {
        ActionManager actionManager = ActionManager.getInstance();
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        if (myExtension.supportFlattenPackages()) {
            group.add(new SettingToggleAction(
                ExecutionCoverageLocalize.coverageFlattenPackages(),
                ExecutionCoverageLocalize.coverageFlattenPackages(),
                PlatformIconGroup.objectbrowserFlattenpackages(),
                () -> myStateBean.myFlattenPackages,
                state -> {
                    myStateBean.myFlattenPackages = state;
                    rebuild();
                }
            ));
        }
        group.add(new SettingToggleAction(
            UILocalize.autoscrollToSourceActionName(),
            UILocalize.autoscrollToSourceActionDescription(),
            PlatformIconGroup.generalAutoscrolltosource(),
            () -> myStateBean.myAutoScrollToSource,
            state -> myStateBean.myAutoScrollToSource = state
        ));
        group.add(new SettingToggleAction(
            UILocalize.autoscrollFromSourceActionName(),
            UILocalize.autoscrollFromSourceActionDescription(),
            PlatformIconGroup.generalAutoscrollfromsource(),
            () -> myStateBean.myAutoScrollFromSource,
            state -> {
                myStateBean.myAutoScrollFromSource = state;
                if (state) {
                    FileEditor[] editors = FileEditorManager.getInstance(myProject).getSelectedEditors();
                    selectFromEditor(editors.length == 0 ? null : editors[0]);
                }
            }
        ));
        group.add(createFilterActions());
        group.add(actionManager.getAction("GenerateCoverageReport"));
        group.add(actionManager.getAction("ImportCoverage"));
        group.add(new CloseTabToolbarAction() {
            @Override
            @RequiredUIAccess
            public void actionPerformed(AnActionEvent e) {
                CoverageDataManager.getInstance(myProject).chooseSuitesBundle(null);
            }
        });
        group.add(new ContextHelpAction(HELP_ID));
        return group.build();
    }

    private ActionGroup createFilterActions() {
        DefaultActionGroup group = new DefaultActionGroup(ExecutionCoverageLocalize.coverageViewFiltersGroup(), true);
        group.getTemplatePresentation().setIcon(PlatformIconGroup.generalFilter());
        group.add(new SettingToggleAction(
            ExecutionCoverageLocalize.coverageShowOnlyModifiedElements(myExtension.getElementsCapitalisedName()),
            LocalizeValue.empty(),
            null,
            () -> myStateBean.myShowOnlyModified,
            state -> {
                myStateBean.myShowOnlyModified = state;
                rebuild();
            }
        ) {
            @Override
            public void update(AnActionEvent e) {
                super.update(e);
                e.getPresentation().setVisible(hasVcs());
            }
        });
        group.add(new SettingToggleAction(
            ExecutionCoverageLocalize.coverageHideFullyCoveredElements(myExtension.getElementsCapitalisedName()),
            LocalizeValue.empty(),
            null,
            () -> myStateBean.myHideFullyCovered,
            state -> {
                myStateBean.myHideFullyCovered = state;
                rebuild();
            }
        ));
        return group;
    }

    private CoverageNodeFilter createNodeFilter() {
        return new CoverageNodeFilter(myExtension, myStateBean, this::isModified);
    }

    private boolean hasVcs() {
        return ProjectLevelVcsManager.getInstance(myProject).hasActiveVcss();
    }

    /**
     * Nothing is told about the changes without a version control, so every file is shown then.
     */
    private boolean isModified(VirtualFile file) {
        FileStatus status = FileStatusManager.getInstance(myProject).getStatus(file);
        return status == FileStatus.MODIFIED
            || status == FileStatus.ADDED
            || status == FileStatus.UNKNOWN
            || status == FileStatus.MERGE
            || status == FileStatus.MERGED_WITH_CONFLICTS
            || status == FileStatus.MERGED_WITH_BOTH_CONFLICTS
            || status == FileStatus.MERGED_WITH_PROPERTY_CONFLICTS
            || !hasVcs();
    }

    // endregion

    // region updates

    @RequiredUIAccess
    private void installListeners() {
        myTree.addContextMenuListener(this::showContextMenu);
        myTree.addKeyPressedListener(this::keyPressed);
        myTree.addSelectListener(event -> scrollToSourceLater());

        FileStatusManager.getInstance(myProject).addFileStatusListener(new FileStatusListener() {
            @Override
            public void fileStatusesChanged() {
                rebuildLater();
            }

            @Override
            public void fileStatusChanged(VirtualFile virtualFile) {
                rebuildLater();
            }
        }, this);

        myProject.getMessageBus().connect(this).subscribe(FileEditorManagerListener.class, new FileEditorManagerListener() {
            @Override
            public void selectionChanged(FileEditorManagerEvent event) {
                FileEditor editor = event.getNewEditor();
                if (editor != null && myStateBean.myAutoScrollFromSource) {
                    getUIAccess().giveIfNeed(() -> scrollLater(() -> selectFromEditor(editor)));
                }
            }
        });
    }

    private void rebuildLater() {
        getUIAccess().giveIfNeed(() -> {
            cancel(myUpdateFuture);
            myUpdateFuture = schedule(this::rebuild, UPDATE_DELAY_MILLIS);
        });
    }

    /**
     * Reads the elements and their coverage again. What is open and selected stays so, as far as it is still there.
     */
    @RequiredUIAccess
    public CompletableFuture<?> rebuild() {
        if (!myDisposed) {
            // a new one, as the elements may still be read with the old one
            myNodeFilter = createNodeFilter();
            // a root without elements is closed, and it stays so when it gets them
            return whenUpdated(
                isEmpty()
                    ? myTree.refreshAll().thenComposeAsync(ignored -> myTree.expandAll(OPENED_LEVELS), getUIAccess())
                    : myTree.refreshAll()
            );
        }
        return CompletableFuture.completedFuture(null);
    }

    private CompletableFuture<?> whenUpdated(CompletableFuture<?> future) {
        return future.whenCompleteAsync((ignored, error) -> {
            if (error != null) {
                LOG.warn("The coverage view is not updated", error);
            }
            if (!myDisposed) {
                myShowUnmodifiedLink.setVisible(myStateBean.myShowOnlyModified && hasVcs());
                myShowFullyCoveredLink.setVisible(myStateBean.myHideFullyCovered);
                myContentLayout.testPlaceholder();
            }
        }, getUIAccess());
    }

    /**
     * @return {@code true} if the elements are read, and there are none of them below the root
     */
    public boolean isEmpty() {
        TreeNode<AbstractTreeNode> invisibleRoot = myTree == null ? null : myTree.getRootNode();
        if (invisibleRoot == null) {
            return false;
        }
        List<TreeNode<AbstractTreeNode>> nodes = invisibleRoot.getLoadedChildren();
        return nodes.size() == 1 && nodes.getFirst().isLeaf();
    }

    private Future<?> schedule(@RequiredUIAccess Runnable runnable, int delayMillis) {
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

    // endregion

    // region selection

    @RequiredReadAction
    boolean canSelect(VirtualFile file) {
        return myExtension.canSelectInCoverageView(file);
    }

    /**
     * Selects the node of the file or of the psi element, or the closest one which holds it.
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> select(Object object) {
        return myExecutor.execute(myTree, () -> findPath(object))
            .thenComposeAsync(path -> {
                TreeNode<AbstractTreeNode> root = myDisposed ? null : myTree.getRootNode();
                return root == null || path.isEmpty()
                    ? CompletableFuture.<@Nullable TreeNode<AbstractTreeNode>>completedFuture(null)
                    : findNode(root, path, 0);
            }, getUIAccess())
            .thenApplyAsync(node -> {
                if (node == null || myDisposed) {
                    return Boolean.FALSE;
                }
                mySelectedFromSource = true;
                myTree.select(node);
                return Boolean.TRUE;
            }, getUIAccess())
            .exceptionally(error -> {
                LOG.warn("Selecting in the coverage view failed", error);
                return Boolean.FALSE;
            });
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

    /**
     * @return the nodes from the root to the element, empty if nothing below the root holds it
     */
    @RequiredReadAction
    private List<AbstractTreeNode> findPath(Object object) {
        PsiElement element = myExtension.getElementToSelect(object);
        VirtualFile file = myExtension.getVirtualFile(object);

        List<AbstractTreeNode> path = new ArrayList<>();
        AbstractTreeNode node = getRootNode();
        while (node != null) {
            path.add(node);
            node = findChild(node, element, file);
        }
        return path.size() == 1 ? List.of() : path;
    }

    @RequiredReadAction
    private @Nullable AbstractTreeNode findChild(AbstractTreeNode parent, @Nullable PsiElement element, @Nullable VirtualFile file) {
        AbstractTreeNode holder = null;
        for (AbstractTreeNode child : myNodeFilter.getChildren(parent)) {
            if (element != null && child.canRepresent(element)) {
                return child;
            }
            if (holder == null && file != null && child instanceof CoverageListNode listNode && listNode.contains(file)) {
                holder = child;
            }
        }
        return holder;
    }

    @RequiredUIAccess
    private void selectFromEditor(@Nullable FileEditor editor) {
        if (editor == null || myTree.hasFocus()) {
            return;
        }
        VirtualFile file = FileEditorManager.getInstance(myProject).getFile(editor);
        if (file == null) {
            return;
        }
        int offset = editor instanceof TextEditor textEditor ? textEditor.getEditor().getCaretModel().getOffset() : -1;
        PsiDocumentManager.getInstance(myProject).performWhenAllCommitted(
            () -> myExecutor.execute(myTree, () -> findElement(file, offset)).whenCompleteAsync((element, error) -> {
                if (element != null && !myDisposed) {
                    select(element);
                }
            }, getUIAccess())
        );
    }

    @RequiredReadAction
    private @Nullable Object findElement(VirtualFile file, int offset) {
        if (!file.isValid() || !canSelect(file)) {
            return null;
        }
        PsiFile psiFile = offset < 0 ? null : PsiManager.getInstance(myProject).findFile(file);
        PsiElement element = psiFile == null ? null : psiFile.findElementAt(offset);
        return element == null ? file : element;
    }

    @RequiredUIAccess
    private void scrollToSourceLater() {
        boolean selectedFromSource = mySelectedFromSource;
        mySelectedFromSource = false;
        if (selectedFromSource || !myStateBean.myAutoScrollToSource || !myTree.hasFocus()) {
            return;
        }
        scrollLater(() -> navigate(getSelectedNode(), false));
    }

    @RequiredUIAccess
    private void scrollLater(@RequiredUIAccess Runnable runnable) {
        cancel(myScrollFuture);
        myScrollFuture = schedule(runnable, SCROLL_DELAY_MILLIS);
    }

    private @Nullable AbstractTreeNode getSelectedNode() {
        TreeNode<AbstractTreeNode> node = myTree.getSelectedNode();
        return node == null ? null : node.getValue();
    }

    @RequiredUIAccess
    private boolean navigate(@Nullable AbstractTreeNode node, boolean requestFocus) {
        if (node == null || !node.calcNavigateOptions().canNavigate()) {
            return false;
        }
        NavigationRunner.navigate(myProject, node, requestFocus);
        return true;
    }

    // endregion

    @RequiredUIAccess
    private void keyPressed(KeyPressedEvent event) {
        if (event.getInputDetails().getKeyCode() == KeyCode.ENTER) {
            navigate(getSelectedNode(), true);
        }
    }

    @RequiredUIAccess
    private void showContextMenu(ContextMenuEvent event) {
        ActionManager actionManager = ActionManager.getInstance();
        ActionGroup group = ActionGroup.newImmutableBuilder().add(actionManager.getAction(IdeActions.ACTION_EDIT_SOURCE)).build();
        ActionPopupMenu menu = actionManager.createActionPopupMenu(POPUP_PLACE, group);
        menu.setTargetComponent(myTree);
        menu.show(event.getComponent(), event.getInputDetails().getX(), event.getInputDetails().getY());
    }

    @Override
    public void uiDataSnapshot(DataSink sink) {
        sink.set(Project.KEY, myProject);
        sink.set(Navigatable.KEY, getSelectedNode());
        sink.set(HelpManager.HELP_ID, HELP_ID);
    }

    @Override
    public void dispose() {
        myDisposed = true;
        cancel(myUpdateFuture);
        cancel(myScrollFuture);
        myDisposeHandler.accept(this);
    }

    /**
     * Only asked where the nodes may be read.
     */
    private AbstractTreeNode getRootNode() {
        AbstractTreeNode rootNode = myRootNode;
        if (rootNode == null) {
            rootNode = myExtension.createRootNode();
            myRootNode = rootNode;
        }
        return rootNode;
    }

    private class CoverageTreeStructure extends AbstractTreeStructure {
        @Override
        public Object getRootElement() {
            return UnifiedCoverageView.this.getRootNode();
        }

        @Override
        @RequiredReadAction
        public Object[] getChildElements(@Nullable Object element) {
            return element == null ? new Object[]{getRootElement()} : myNodeFilter.getChildren((AbstractTreeNode<?>) element).toArray();
        }

        @Override
        public @Nullable Object getParentElement(Object element) {
            return ((AbstractTreeNode<?>) element).getParent();
        }

        @Override
        public NodeDescriptor createDescriptor(Object element, NodeDescriptor parentDescriptor) {
            return (NodeDescriptor) element;
        }

        @Override
        public void commit() {
        }

        @Override
        public boolean hasSomethingToCommit() {
            return false;
        }
    }

    private class CoverageTreeModel extends TreeStructureWrappenModel<AbstractTreeNode> {
        private CoverageTreeModel() {
            super(new CoverageTreeStructure());
        }

        @Override
        public Comparator<TreeNode<AbstractTreeNode>> getNodeComparator() {
            return (first, second) -> AlphaComparator.INSTANCE.compare(first.getValue(), second.getValue());
        }

        @Override
        @RequiredUIAccess
        public boolean onDoubleClick(Tree<AbstractTreeNode> tree, TreeNode<AbstractTreeNode> node, @Nullable InputDetails inputDetails) {
            // an element with its own elements is opened, any other one is shown in the editor
            return !node.isLeaf() || !navigate(node.getValue(), true);
        }
    }

    private static class SettingToggleAction extends ToggleAction implements DumbAware {
        private final Supplier<Boolean> myGetter;
        private final Consumer<Boolean> mySetter;

        private SettingToggleAction(
            LocalizeValue text,
            LocalizeValue description,
            @Nullable Image icon,
            Supplier<Boolean> getter,
            @RequiredUIAccess Consumer<Boolean> setter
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
