// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.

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
package consulo.bookmark.impl.internal.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksListProvider;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.FileBookmark;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.event.BookmarksListener;
import consulo.bookmark.impl.internal.BookmarkOccurrence;
import consulo.bookmark.impl.internal.BookmarksListProviderService;
import consulo.bookmark.impl.internal.BookmarksViewStateComponent;
import consulo.bookmark.impl.internal.action.BookmarksDeleteProvider;
import consulo.bookmark.impl.internal.action.GotoBookmarkTypeAction;
import consulo.bookmark.impl.internal.state.BookmarksViewState;
import consulo.bookmark.impl.internal.ui.tree.BookmarkNode;
import consulo.bookmark.impl.internal.ui.tree.BookmarksTreeStructure;
import consulo.bookmark.impl.internal.ui.tree.FileNode;
import consulo.bookmark.impl.internal.ui.tree.FolderNode;
import consulo.bookmark.impl.internal.ui.tree.GroupNode;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.component.messagebus.MessageBusConnection;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.language.editor.PlatformDataKeys;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiUtilCore;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRunner;
import consulo.navigation.OpenFileDescriptor;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.view.tree.ProjectViewNode;
import consulo.ui.Component;
import consulo.ui.HasFocus;
import consulo.ui.Tree;
import consulo.ui.TreeExecutor;
import consulo.ui.TreeNode;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.ex.DeleteProvider;
import consulo.ui.ex.OccurenceNavigator;
import consulo.ui.ex.TreeExpander;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.ActionPopupMenu;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.CustomShortcutSet;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.tree.ApplicationTreeExecutorFactory;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.usage.UsageInfo;
import consulo.usage.UsagePreviewPanel;
import consulo.usage.UsagePreviewPanelFactory;
import consulo.usage.UsageViewPresentation;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.event.BulkFileListener;
import consulo.virtualFileSystem.event.VFileContentChangeEvent;
import consulo.virtualFileSystem.event.VFileEvent;
import consulo.virtualFileSystem.status.FileStatusListener;
import consulo.virtualFileSystem.status.FileStatusManager;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class BookmarksView implements Disposable, UiDataProvider, OccurenceNavigator {
    public static final Key<BookmarksView> BOOKMARKS_VIEW = Key.create("BOOKMARKS_VIEW");

    private static final int SELECTION_DELAY = 50;

    private final Project myProject;
    private final boolean myPopup;
    private final BookmarksViewState myState;

    private final TreeExecutor myExecutor;
    private final Tree<AbstractTreeNode> myTree;
    private final TreeExpander myTreeExpander;
    private final DockLayout myRootLayout;

    private final List<Runnable> myEditSourceListeners = new ArrayList<>();
    private final AtomicBoolean myRefreshScheduled = new AtomicBoolean();
    private final Set<BookmarkGroup> myOpenedGroups = new HashSet<>();

    private boolean myVertical;
    private @Nullable UsagePreviewPanel myPreview;
    private @Nullable Future<?> mySelectionFuture;
    private int myPreviewRequest;
    private volatile boolean myDisposed;
    private boolean myLayoutCreated;

    @RequiredUIAccess
    public BookmarksView(Project project, boolean isPopup) {
        myProject = project;
        myPopup = isPopup;
        myState = BookmarksViewStateComponent.getState(project);

        myExecutor = Application.get().getInstance(ApplicationTreeExecutorFactory.class).forBackgroundThreadWithReadAction(this);
        myTree = Tree.create(null, new BookmarksTreeStructure(this), myExecutor);
        Disposer.register(this, myTree.destroyHook());
        myTreeExpander = TreeExpander.of(myTree);
        myTree.setAllowMultipleSelect(true);
        myTree.setSpeedSearchConverter(node -> node.getValue() == null ? "" : node.getValue().getPresentation().getPresentableText().get());
        myTree.addSelectListener(event -> scheduleSelectionChanged());
        myTree.addContextMenuListener(this::showContextMenu);
        if (!isPopup) {
            myTree.setTransferHandler(new DragAndDropHandler(this));
        }
        registerActions();

        myRootLayout = DockLayout.create();
        myRootLayout.putUserData(UiDataProvider.KEY, this);
        updatePreviewPanel();

        subscribe();
        refresh();
    }

    public Project getProject() {
        return myProject;
    }

    public boolean isPopup() {
        return myPopup;
    }

    public DockLayout getUIComponent() {
        return myRootLayout;
    }

    public Tree<AbstractTreeNode> getTree() {
        return myTree;
    }

    public TreeExpander getTreeExpander() {
        return myTreeExpander;
    }

    private void subscribe() {
        MessageBusConnection connection = myProject.getMessageBus().connect(this);
        connection.subscribe(BookmarksListener.class, new BookmarksListener() {
            @Override
            public void groupsSorted() {
                scheduleRefresh();
            }

            @Override
            public void groupAdded(BookmarkGroup group) {
                scheduleRefresh();
            }

            @Override
            public void groupRemoved(BookmarkGroup group) {
                scheduleRefresh();
            }

            @Override
            public void groupRenamed(BookmarkGroup group) {
                scheduleRefresh();
            }

            @Override
            public void bookmarksSorted(BookmarkGroup group) {
                scheduleRefresh();
            }

            @Override
            public void bookmarkAdded(BookmarkGroup group, Bookmark bookmark) {
                scheduleRefresh();
            }

            @Override
            public void bookmarkRemoved(BookmarkGroup group, Bookmark bookmark) {
                scheduleRefresh();
            }

            @Override
            public void bookmarkChanged(BookmarkGroup group, Bookmark bookmark) {
                scheduleRefresh();
            }

            @Override
            public void bookmarkTypeChanged(Bookmark bookmark) {
                scheduleRefresh();
            }

            @Override
            public void defaultGroupChanged(@Nullable BookmarkGroup oldGroup, @Nullable BookmarkGroup newGroup) {
                scheduleRefresh();
            }

            @Override
            public void structureChanged(@Nullable Object node) {
                scheduleRefresh();
            }
        });
        Application.get().getMessageBus().connect(this).subscribe(BulkFileListener.class, new BulkFileListener() {
            @Override
            public void after(List<? extends VFileEvent> events) {
                for (VFileEvent event : events) {
                    if (!(event instanceof VFileContentChangeEvent) && isBelowBookmark(event.getPath())) {
                        scheduleRefresh();
                        return;
                    }
                }
            }
        });
        FileStatusManager.getInstance(myProject).addFileStatusListener(new FileStatusListener() {
            @Override
            public void fileStatusesChanged() {
                scheduleRefresh();
            }

            @Override
            public void fileStatusChanged(VirtualFile file) {
                if (isBelowBookmark(file.getPath())) {
                    scheduleRefresh();
                }
            }
        }, this);
    }

    private boolean isBelowBookmark(String path) {
        for (Bookmark bookmark : BookmarksManager.getInstance(myProject).getBookmarks()) {
            if (bookmark instanceof FileBookmark fileBookmark && path.startsWith(fileBookmark.getFile().getPath())) {
                return true;
            }
        }
        return false;
    }

    public void scheduleRefresh() {
        if (!myDisposed && !myProject.isDisposed() && myRefreshScheduled.compareAndSet(false, true)) {
            myProject.getUIAccess().give(() -> {
                myRefreshScheduled.set(false);
                refresh();
            });
        }
    }

    @RequiredUIAccess
    private CompletableFuture<?> refresh() {
        if (myDisposed) {
            return CompletableFuture.completedFuture(null);
        }
        return myTree.refreshAll().thenComposeAsync(ignored -> openNewGroups(), myProject.getUIAccess());
    }

    /**
     * Opens the groups which are shown for the first time, and selects the first bookmark when nothing is selected.
     */
    @RequiredUIAccess
    private CompletableFuture<?> openNewGroups() {
        TreeNode<AbstractTreeNode> root = myDisposed ? null : myTree.getRootNode();
        if (root == null) {
            return CompletableFuture.completedFuture(null);
        }
        // a tree which was not on the screen before the refresh may have no children yet
        return root.findChild(value -> true).thenComposeAsync(first -> {
            if (myDisposed) {
                return CompletableFuture.completedFuture(null);
            }
            CompletableFuture<?> result = CompletableFuture.completedFuture(null);
            for (TreeNode<AbstractTreeNode> node : root.getLoadedChildren()) {
                if (node.getValue() instanceof GroupNode groupNode && !node.isLeaf() && myOpenedGroups.add(groupNode.getValue())) {
                    result = result.thenComposeAsync(ignored -> openGroup(node), myProject.getUIAccess());
                }
            }
            if (first != null && myTree.getSelectedNode() == null) {
                result = result.thenComposeAsync(ignored -> selectFirstLeaf(first), myProject.getUIAccess());
            }
            return result;
        }, myProject.getUIAccess());
    }

    /**
     * Opens the group and the files with bookmarks of lines, a folder stays closed.
     */
    @RequiredUIAccess
    private CompletableFuture<?> openGroup(TreeNode<AbstractTreeNode> group) {
        return myTree.expand(group, 1).thenComposeAsync(ignored -> {
            if (myDisposed) {
                return CompletableFuture.completedFuture(null);
            }
            CompletableFuture<?> result = CompletableFuture.completedFuture(null);
            for (TreeNode<AbstractTreeNode> node : group.getLoadedChildren()) {
                if (node.getValue() instanceof FileNode && !node.isLeaf()) {
                    result = result.thenComposeAsync(it -> myTree.expand(node, 1), myProject.getUIAccess());
                }
            }
            return result;
        }, myProject.getUIAccess());
    }

    @RequiredUIAccess
    private CompletableFuture<?> selectFirstLeaf(TreeNode<AbstractTreeNode> node) {
        if (node.isLeaf() || node.getValue() instanceof FolderNode) {
            if (!myDisposed && myTree.getSelectedNode() == null) {
                myTree.select(node);
            }
            return CompletableFuture.completedFuture(null);
        }
        return node.findChild(value -> true).thenComposeAsync(
            child -> child == null ? CompletableFuture.completedFuture(null) : selectFirstLeaf(child),
            myProject.getUIAccess()
        );
    }

    // region selection

    public @Nullable AbstractTreeNode<?> getSelectedNode() {
        List<AbstractTreeNode<?>> nodes = getSelectedNodes();
        return nodes.size() == 1 ? nodes.getFirst() : null;
    }

    public List<AbstractTreeNode<?>> getSelectedNodes() {
        List<AbstractTreeNode<?>> nodes = new ArrayList<>();
        for (TreeNode<AbstractTreeNode> node : myTree.getSelectedNodes()) {
            if (node.getValue() != null) {
                nodes.add(node.getValue());
            }
        }
        return nodes;
    }

    /**
     * @return the node next to the selected one, with the same parent
     */
    public @Nullable AbstractTreeNode<?> getSibling(AbstractTreeNode<?> node, boolean next) {
        List<TreeNode<AbstractTreeNode>> path = myTree.getSelectedPath();
        TreeNode<AbstractTreeNode> parent = path.size() < 2 ? myTree.getRootNode() : path.get(path.size() - 2);
        if (parent == null) {
            return null;
        }
        List<TreeNode<AbstractTreeNode>> siblings = parent.getLoadedChildren();
        for (int i = 0; i < siblings.size(); i++) {
            if (siblings.get(i).getValue() == node) {
                int index = next ? i + 1 : i - 1;
                return index >= 0 && index < siblings.size() ? siblings.get(index).getValue() : null;
            }
        }
        return null;
    }

    /**
     * Shows the bookmark which has the file.
     */
    @RequiredUIAccess
    public void select(VirtualFile file) {
        TreeNode<AbstractTreeNode> root = myTree.getRootNode();
        if (root != null) {
            List<BookmarkGroup> groups = BookmarksManager.getInstance(myProject).getGroups();
            findFile(root, groups, 0, file).thenAcceptAsync(this::selectFound, myProject.getUIAccess());
        }
    }

    private static CompletableFuture<@Nullable TreeNode<AbstractTreeNode>> findFile(
        TreeNode<AbstractTreeNode> root,
        List<BookmarkGroup> groups,
        int index,
        VirtualFile file
    ) {
        if (index == groups.size()) {
            return CompletableFuture.completedFuture(null);
        }
        return root.findChild(value -> value instanceof GroupNode groupNode && groupNode.getValue() == groups.get(index))
            .thenCompose(group -> group == null ? CompletableFuture.completedFuture(null) : findFile(group, file))
            .thenCompose(found -> found == null ? findFile(root, groups, index + 1, file) : CompletableFuture.completedFuture(found));
    }

    private static CompletableFuture<@Nullable TreeNode<AbstractTreeNode>> findFile(TreeNode<AbstractTreeNode> parent, VirtualFile file) {
        return parent.findChild(value -> value instanceof ProjectViewNode<?> node && node.canRepresent(file)).thenCompose(found -> {
            if (found != null) {
                return CompletableFuture.completedFuture(found);
            }
            return parent.findChild(value -> value instanceof ProjectViewNode<?> node && node.contains(file))
                .thenCompose(node -> node == null ? CompletableFuture.completedFuture(null) : findFile(node, file));
        });
    }

    @RequiredUIAccess
    public void select(BookmarkGroup group) {
        TreeNode<AbstractTreeNode> root = myTree.getRootNode();
        if (root != null) {
            findGroup(root, group).thenAcceptAsync(this::selectFound, myProject.getUIAccess());
        }
    }

    @RequiredUIAccess
    public CompletableFuture<?> select(BookmarkGroup group, Bookmark bookmark) {
        TreeNode<AbstractTreeNode> root = myTree.getRootNode();
        if (root == null) {
            return CompletableFuture.completedFuture(null);
        }
        return findGroup(root, group)
            // the only group is not shown in the popup
            .thenCompose(groupNode -> findBookmark(groupNode == null ? root : groupNode, bookmark))
            .thenAcceptAsync(this::selectFound, myProject.getUIAccess());
    }

    private static CompletableFuture<@Nullable TreeNode<AbstractTreeNode>> findGroup(TreeNode<AbstractTreeNode> root, BookmarkGroup group) {
        return root.findChild(value -> value instanceof GroupNode node && node.getValue() == group);
    }

    private static CompletableFuture<@Nullable TreeNode<AbstractTreeNode>> findBookmark(
        TreeNode<AbstractTreeNode> group,
        Bookmark bookmark
    ) {
        return group.findChild(value -> value instanceof BookmarkNode<?> node && node.getValue().equals(bookmark)).thenCompose(found -> {
            if (found != null || !(bookmark instanceof LineBookmark lineBookmark)) {
                return CompletableFuture.completedFuture(found);
            }
            return group.findChild(value -> value instanceof FileNode node && node.getVirtualFile().equals(lineBookmark.getFile()))
                .thenCompose(file -> file == null
                    ? CompletableFuture.completedFuture(null)
                    : file.findChild(value -> value instanceof BookmarkNode<?> node && node.getValue().equals(bookmark)));
        });
    }

    @RequiredUIAccess
    private void selectFound(@Nullable TreeNode<AbstractTreeNode> node) {
        if (node != null && !myDisposed) {
            myTree.select(node);
        }
    }

    @RequiredUIAccess
    private void scheduleSelectionChanged() {
        if (mySelectionFuture != null) {
            mySelectionFuture.cancel(false);
        }
        mySelectionFuture = myProject.getUIAccess().getScheduler().schedule(() -> {
            if (!myDisposed && !myProject.isDisposed()) {
                selectionChanged(myTree.hasFocus());
            }
        }, SELECTION_DELAY, TimeUnit.MILLISECONDS);
    }

    @RequiredUIAccess
    private void selectionChanged(boolean autoScroll) {
        if (myPreview != null) {
            updatePreview();
        }
        else if (autoScroll && !myPopup && myState.autoscrollToSource) {
            navigateToSource(false);
        }
    }

    @RequiredUIAccess
    private void navigateToSource(boolean requestFocus) {
        AbstractTreeNode<?> node = getSelectedNode();
        if (node != null && !(node instanceof GroupNode)) {
            NavigationRunner.navigate(myProject, node, requestFocus);
        }
    }

    // endregion

    // region preview

    @RequiredUIAccess
    void setVertical(boolean vertical) {
        if (myVertical != vertical) {
            myVertical = vertical;
            updatePreviewPanel();
        }
    }

    /**
     * There is no room for the preview next to the tree in a tool window at the left or the right side.
     */
    public boolean isPreviewAvailable() {
        return !myPopup && !myVertical;
    }

    @RequiredUIAccess
    public void setShowPreview(boolean showPreview) {
        myState.showPreview = showPreview;
        updatePreviewPanel();
    }

    @RequiredUIAccess
    private void updatePreviewPanel() {
        boolean isPreview = myPopup || isPreviewAvailable() && myState.showPreview;
        if (myLayoutCreated && isPreview == (myPreview != null)) {
            return;
        }
        if (myPreview != null) {
            Disposer.dispose(myPreview);
            myPreview = null;
        }
        myLayoutCreated = true;
        myRootLayout.removeAll();
        ScrollableLayout treeLayout = ScrollableLayout.create(myTree);
        if (!isPreview) {
            myRootLayout.center(treeLayout);
            return;
        }
        UsagePreviewPanel preview = UsagePreviewPanelFactory.getInstance().createPreviewPanel(myProject, new UsageViewPresentation(), true);
        Disposer.register(this, preview);
        myPreview = preview;
        TwoComponentSplitLayout splitLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        splitLayout.setProportion(myPopup ? myState.proportionPopup : myState.proportionView);
        splitLayout.setFirstComponent(treeLayout);
        splitLayout.setSecondComponent(preview.getUIComponent());
        myRootLayout.center(splitLayout);
        updatePreview();
    }

    @RequiredUIAccess
    private void updatePreview() {
        int request = ++myPreviewRequest;
        AbstractTreeNode<?> node = getSelectedNode();
        myExecutor.execute(myTree, () -> createUsages(node)).whenCompleteAsync((usages, error) -> {
            UsagePreviewPanel preview = myPreview;
            if (request == myPreviewRequest && preview != null && !myDisposed) {
                preview.updateLayout(usages == null || usages.isEmpty() ? null : usages);
            }
        }, myProject.getUIAccess());
    }

    @RequiredReadAction
    private List<UsageInfo> createUsages(@Nullable AbstractTreeNode<?> node) {
        OpenFileDescriptor descriptor = node == null ? null : toOpenFileDescriptor(node);
        VirtualFile file = descriptor == null ? null : descriptor.getFile();
        if (file == null || !file.isValid() || file.isDirectory()) {
            return List.of();
        }
        PsiFile psiFile = PsiManager.getInstance(myProject).findFile(file);
        Document document = FileDocumentManager.getInstance().getDocument(file);
        if (psiFile == null || document == null) {
            return List.of();
        }
        int line = Math.max(0, descriptor.getLine());
        if (line >= document.getLineCount()) {
            return List.of();
        }
        return List.of(new UsageInfo(psiFile, document.getLineStartOffset(line), document.getLineEndOffset(line)));
    }

    @RequiredReadAction
    private @Nullable OpenFileDescriptor toOpenFileDescriptor(AbstractTreeNode<?> node) {
        if (!node.calcNavigateOptions().canNavigateToSource()) {
            return null;
        }
        for (BookmarksListProvider provider : BookmarksListProviderService.getProviders(myProject)) {
            OpenFileDescriptor descriptor = provider.getDescriptor(node);
            if (descriptor != null) {
                return descriptor;
            }
        }
        return null;
    }

    // endregion

    // region actions

    @RequiredUIAccess
    private void registerActions() {
        DumbAwareAction.create(e -> editSource(getSelectedNode())).registerCustomShortcutSet(CommonShortcuts.ENTER, myTree, this);
    }

    /**
     * Lets the mnemonics of the bookmarks go to them.
     */
    @RequiredUIAccess
    void registerBookmarkTypeActions() {
        for (BookmarkType type : BookmarksManager.getInstance(myProject).getAssignedTypes()) {
            new GotoBookmarkTypeAction(type) {
                @Override
                @RequiredUIAccess
                public void actionPerformed(AnActionEvent e) {
                    super.actionPerformed(e);
                    myEditSourceListeners.forEach(Runnable::run);
                }
            }.registerCustomShortcutSet(CustomShortcutSet.fromString(String.valueOf(type.getMnemonic())), myTree, this);
        }
    }

    void addEditSourceListener(@RequiredUIAccess Runnable listener) {
        myEditSourceListeners.add(listener);
    }

    /**
     * @return false if the node has nowhere to go, it is opened or closed then
     */
    @RequiredUIAccess
    public boolean editSource(@Nullable AbstractTreeNode<?> node) {
        if (node == null || node instanceof GroupNode || !(node instanceof ProjectViewNode<?>) && !node.getChildren().isEmpty()) {
            return false;
        }
        NavigationRunner.navigate(myProject, node, true);
        myEditSourceListeners.forEach(Runnable::run);
        return true;
    }

    @RequiredUIAccess
    private void showContextMenu(ContextMenuEvent event) {
        ActionPopupMenu menu = ActionManager.getInstance().createActionPopupMenu(ActionPlaces.BOOKMARKS_VIEW_POPUP, new ContextMenuActionGroup(this));
        menu.setTargetComponent(myTree);
        menu.show(event.getComponent(), event.getInputDetails().getX(), event.getInputDetails().getY());
    }

    /**
     * @param change a change of the state which changes what is shown
     */
    @RequiredUIAccess
    public void changeState(Runnable change) {
        change.run();
        scheduleRefresh();
        scheduleSelectionChanged();
    }

    @RequiredUIAccess
    public void focus() {
        if (myTree instanceof HasFocus hasFocus) {
            hasFocus.focus();
        }
    }

    @Override
    public void uiDataSnapshot(DataSink sink) {
        List<AbstractTreeNode<?>> selection = getSelectedNodes();
        sink.set(BOOKMARKS_VIEW, this);
        sink.set(Project.KEY, myProject);
        sink.set(Component.KEY, myTree);
        sink.set(PlatformDataKeys.TREE_EXPANDER, myTreeExpander);
        sink.set(OccurenceNavigator.KEY, this);
        sink.set(PlatformDataKeys.SELECTED_ITEMS, selection.toArray());
        sink.set(DeleteProvider.KEY, new BookmarksDeleteProvider());
        if (selection.isEmpty()) {
            return;
        }

        sink.set(Navigatable.KEY_OF_ARRAY, selection.toArray(Navigatable[]::new));
        List<VirtualFile> files = new ArrayList<>();
        for (AbstractTreeNode<?> node : selection) {
            VirtualFile file = node instanceof ProjectViewNode<?> viewNode ? viewNode.getVirtualFile() : null;
            if (file != null) {
                files.add(file);
            }
        }
        if (!files.isEmpty()) {
            sink.set(VirtualFile.KEY, files.getFirst());
            sink.set(VirtualFile.KEY_OF_ARRAY, files.toArray(VirtualFile[]::new));
        }
        if (selection.size() == 1) {
            sink.set(Navigatable.KEY, selection.getFirst());
            sink.lazy(PsiElement.KEY, () -> files.isEmpty() ? null : PsiUtilCore.findFileSystemItem(myProject, files.getFirst()));
        }
    }

    // endregion

    // region occurrences

    private @Nullable BookmarkOccurrence getSelectedOccurrence() {
        return getSelectedNode() instanceof BookmarkNode<?> node && node.getBookmarkGroup() != null
            ? new BookmarkOccurrence(node.getBookmarkGroup(), node.getValue())
            : null;
    }

    private @Nullable BookmarkOccurrence getPreviousOccurrence() {
        BookmarkOccurrence occurrence = getSelectedOccurrence();
        return occurrence == null ? BookmarkOccurrence.lastLineBookmark(myProject) : occurrence.previousLineBookmark();
    }

    private @Nullable BookmarkOccurrence getNextOccurrence() {
        BookmarkOccurrence occurrence = getSelectedOccurrence();
        return occurrence == null ? BookmarkOccurrence.firstLineBookmark(myProject) : occurrence.nextLineBookmark();
    }

    @Override
    public String getNextOccurenceActionName() {
        return BookmarkLocalize.bookmarkGoToNextOccurenceActionText().get();
    }

    @Override
    public String getPreviousOccurenceActionName() {
        return BookmarkLocalize.bookmarkGoToPreviousOccurenceActionText().get();
    }

    @Override
    public boolean hasNextOccurence() {
        return getNextOccurrence() != null;
    }

    @Override
    public boolean hasPreviousOccurence() {
        return getPreviousOccurrence() != null;
    }

    @Override
    @RequiredUIAccess
    public @Nullable OccurenceInfo goNextOccurence() {
        return go(getNextOccurrence());
    }

    @Override
    @RequiredUIAccess
    public @Nullable OccurenceInfo goPreviousOccurence() {
        return go(getPreviousOccurrence());
    }

    @RequiredUIAccess
    private @Nullable OccurenceInfo go(@Nullable BookmarkOccurrence occurrence) {
        if (occurrence != null) {
            select(occurrence.getGroup(), occurrence.getBookmark())
                .thenRunAsync(() -> NavigationRunner.navigate(myProject, occurrence.getBookmark(), true), myProject.getUIAccess());
        }
        return null;
    }

    // endregion

    @Override
    public void dispose() {
        myDisposed = true;
        if (mySelectionFuture != null) {
            mySelectionFuture.cancel(false);
        }
    }
}
