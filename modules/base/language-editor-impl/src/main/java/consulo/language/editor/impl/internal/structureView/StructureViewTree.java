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

import consulo.annotation.access.RequiredReadAction;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.util.TextRange;
import consulo.document.util.TextRangeUtil;
import consulo.fileEditor.structureView.StructureViewModel;
import consulo.project.ui.view.tree.smartTree.SmartTreeStructure;
import consulo.project.ui.view.tree.smartTree.TreeElementWrapper;
import consulo.language.psi.PsiElement;
import consulo.language.psi.StubBasedPsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.Tree;
import consulo.ui.TreeExecutor;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.InputDetails;
import consulo.ui.ex.tree.ApplicationTreeExecutorFactory;
import consulo.ui.ex.tree.TreeStructureWrappenModel;
import consulo.util.collection.HashingStrategy;
import consulo.util.collection.Maps;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The tree of the structure of a file, as the tool window and the popup show it. The nodes are read, filtered and searched on
 * the thread of the tree, under a read action.
 *
 * @author VISTALL
 * @since 2026-12-06
 */
public class StructureViewTree implements Disposable {
    private static final Logger LOG = Logger.getInstance(StructureViewTree.class);

    // how deep what opens by itself goes
    private static final int MAX_AUTO_EXPAND_DEPTH = 5;

    private final Project myProject;
    private final StructureViewModel myModel;
    private final boolean myShowRootNode;
    private final Predicate<AbstractTreeNode> myDoubleClickHandler;

    private final SmartTreeStructure myStructure;
    private final TreeExecutor myExecutor;
    private final Tree<AbstractTreeNode> myTree;

    // what opens by itself with its parent, found as the levels are read
    private final Map<AbstractTreeNode, Boolean> myAutoExpandNodes = Maps.newConcurrentWeakHashMap(HashingStrategy.identity());

    private volatile @Nullable Predicate<AbstractTreeNode> myFilter;
    // what the filter takes and what is above it, or null without a filter
    private volatile @Nullable Set<AbstractTreeNode> myVisibleNodes;

    private long mySelectRequest;
    private boolean myAutoExpand = true;
    private boolean myDisposed;

    /**
     * @param model              says what opens by itself
     * @param modelWrapper       the model with the actions which are turned on
     * @param doubleClickHandler answers whether it did something with the node, otherwise the node is opened
     */
    @RequiredUIAccess
    public StructureViewTree(
        Project project,
        StructureViewModel model,
        TreeModelWrapper modelWrapper,
        boolean showRootNode,
        Predicate<AbstractTreeNode> doubleClickHandler
    ) {
        myProject = project;
        myModel = model;
        myShowRootNode = showRootNode;
        myDoubleClickHandler = doubleClickHandler;

        myStructure = new SmartTreeStructure(project, modelWrapper) {
            @Override
            protected TreeElementWrapper createTree() {
                return StructureViewNodes.createWrapper(myProject, myModel.getRoot(), myModel);
            }

            @Override
            @RequiredReadAction
            public Object[] getChildElements(@Nullable Object element) {
                // the tree does not show what it is built on, so a root to show is the one child of nothing
                return element == null ? new Object[]{getRootElement()} : filterVisible(super.getChildElements(element));
            }
        };

        myExecutor = project.getApplication().getInstance(ApplicationTreeExecutorFactory.class).forBackgroundThreadWithReadAction(this);
        myTree = Tree.create(showRootNode ? null : getRoot(), new MyTreeModel(), myExecutor);
        myTree.setSpeedSearchConverter(node -> StringUtil.notNullize(StructureViewNodes.getSpeedSearchText(node.getValue())));
        myTree.addExpandListener(event -> expandFurther(event.getValue()));
        Disposer.register(this, myTree.destroyHook());
    }

    public Tree<AbstractTreeNode> getTree() {
        return myTree;
    }

    public boolean isDisposed() {
        return myDisposed;
    }

    /**
     * Nothing opens by itself anymore: the tree is in a state the user left it in.
     */
    public void disableAutoExpand() {
        myAutoExpand = false;
    }

    /**
     * The project may be moved to another ui while the tree lives, so the one it has now is always asked for.
     */
    private UIAccess getUIAccess() {
        return myProject.getUIAccess();
    }

    private AbstractTreeNode getRoot() {
        return (AbstractTreeNode) myStructure.getRootElement();
    }

    /**
     * Runs the task where the nodes may be read.
     */
    public <T> CompletableFuture<T> execute(Supplier<T> task) {
        return myExecutor.execute(myTree, task);
    }

    // region updates

    /**
     * Reads the structure again. What is open and selected stays so, as far as it is still there.
     */
    @RequiredUIAccess
    public CompletableFuture<?> rebuild() {
        return refresh(() -> {
            myStructure.rebuildTree();
            updateVisibleNodes();
            return Boolean.TRUE;
        });
    }

    /**
     * Shows only the nodes the filter takes, and what is above them.
     *
     * @param filter called where the nodes may be read; null shows everything
     */
    @RequiredUIAccess
    public CompletableFuture<?> setFilter(@Nullable Predicate<AbstractTreeNode> filter) {
        myFilter = filter;
        return refresh(() -> {
            updateVisibleNodes();
            return Boolean.TRUE;
        });
    }

    @RequiredUIAccess
    private CompletableFuture<?> refresh(Supplier<?> update) {
        if (myDisposed) {
            return CompletableFuture.completedFuture(null);
        }
        return execute(update)
            .thenComposeAsync(ignored -> myDisposed ? CompletableFuture.completedFuture(null) : myTree.refreshAll(), getUIAccess());
    }

    @RequiredReadAction
    private void updateVisibleNodes() {
        Predicate<AbstractTreeNode> filter = myFilter;
        if (filter == null) {
            myVisibleNodes = null;
            return;
        }
        Set<AbstractTreeNode> visibleNodes = new HashSet<>();
        collectVisible(getRoot(), filter, visibleNodes);
        myVisibleNodes = visibleNodes;
    }

    @RequiredReadAction
    private static boolean collectVisible(AbstractTreeNode node, Predicate<AbstractTreeNode> filter, Set<AbstractTreeNode> visibleNodes) {
        boolean visible = filter.test(node);
        for (AbstractTreeNode child : getChildren(node)) {
            visible |= collectVisible(child, filter, visibleNodes);
        }
        if (visible) {
            visibleNodes.add(node);
        }
        return visible;
    }

    private Object[] filterVisible(Object[] nodes) {
        Set<AbstractTreeNode> visibleNodes = myVisibleNodes;
        if (visibleNodes == null) {
            return nodes;
        }
        List<Object> visible = new ArrayList<>(nodes.length);
        for (Object node : nodes) {
            if (node instanceof AbstractTreeNode treeNode && visibleNodes.contains(treeNode)) {
                visible.add(node);
            }
        }
        return visible.toArray();
    }

    @RequiredReadAction
    @SuppressWarnings("unchecked")
    public static Iterable<AbstractTreeNode> getChildren(AbstractTreeNode node) {
        return (Iterable<AbstractTreeNode>) node.getChildren();
    }

    // endregion

    // region expanding

    /**
     * @param levels how many levels are open, counting the root whether it is shown or not
     */
    public CompletableFuture<?> expandLevels(int levels) {
        int depth = levels - (myShowRootNode ? 0 : 1);
        return myDisposed || depth <= 0 ? CompletableFuture.completedFuture(null) : myTree.expandAll(depth);
    }

    /**
     * Opens what the model wants open below a node which was just opened.
     */
    @RequiredUIAccess
    private void expandFurther(TreeNode<AbstractTreeNode> node) {
        if (!myAutoExpand) {
            return;
        }
        for (TreeNode<AbstractTreeNode> child : node.getLoadedChildren()) {
            if (!child.isLeaf() && child.getValue() != null && myAutoExpandNodes.remove(child.getValue()) != null) {
                myTree.expand(child);
            }
        }
    }

    // endregion

    // region selection

    public @Nullable AbstractTreeNode getSelectedNode() {
        TreeNode<AbstractTreeNode> node = myTree.getSelectedNode();
        return node == null ? null : node.getValue();
    }

    public List<AbstractTreeNode> getSelectedNodes() {
        List<AbstractTreeNode> nodes = new ArrayList<>();
        for (TreeNode<AbstractTreeNode> node : myTree.getSelectedNodes()) {
            if (node.getValue() != null) {
                nodes.add(node.getValue());
            }
        }
        return nodes;
    }

    /**
     * Selects the node of the element, or the deepest one around it.
     *
     * @param element  computed where the nodes may be read
     * @param closest  when there is only a node around the element, select the one in it which is closest to the element
     * @param onSelect called right before the node is selected
     * @return whether a node was selected
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> select(Supplier<@Nullable Object> element, boolean closest, Runnable onSelect) {
        return selectPath(() -> {
            Object value = element.get();
            return value == null ? List.of() : findPath(value, closest);
        }, onSelect);
    }

    /**
     * @param path from the root to the node, computed where the nodes may be read
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> selectPath(Supplier<List<AbstractTreeNode>> path, Runnable onSelect) {
        if (myDisposed) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }

        long request = ++mySelectRequest;
        return execute(path)
            .thenComposeAsync(nodes -> {
                TreeNode<AbstractTreeNode> root = myDisposed ? null : myTree.getRootNode();
                int first = myShowRootNode ? 0 : 1;
                return root == null || nodes.size() <= first
                    ? CompletableFuture.<@Nullable TreeNode<AbstractTreeNode>>completedFuture(null)
                    : findNode(root, nodes, first);
            }, getUIAccess())
            .thenApplyAsync(node -> {
                // a newer request says what is selected
                if (node == null || myDisposed || request != mySelectRequest) {
                    return Boolean.FALSE;
                }
                onSelect.run();
                myTree.select(node);
                return Boolean.TRUE;
            }, getUIAccess())
            .exceptionally(error -> {
                LOG.warn("Selecting in the structure failed", error);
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

    @RequiredReadAction
    private List<AbstractTreeNode> findPath(Object element, boolean closest) {
        AbstractTreeNode root = getRoot();
        List<AbstractTreeNode> deepest = new ArrayList<>();
        List<AbstractTreeNode> found = findPath(root, element, new ArrayDeque<>(), deepest, true);
        if (found == null && deepest.isEmpty()) {
            // Some structure views merge unrelated psi elements into a structure node (MarkdownStructureViewModel).
            // So turn off the isAncestor() optimization and retry once.
            found = findPath(root, element, new ArrayDeque<>(), deepest, false);
        }
        if (found != null) {
            return found;
        }

        if (closest && !deepest.isEmpty() && element instanceof PsiElement psiElement) {
            AbstractTreeNode closestChild = findClosestChild(deepest.get(deepest.size() - 1), psiElement);
            if (closestChild != null) {
                deepest.add(closestChild);
            }
        }
        return deepest;
    }

    @RequiredReadAction
    private static @Nullable List<AbstractTreeNode> findPath(
        AbstractTreeNode node,
        Object element,
        Deque<AbstractTreeNode> parents,
        List<AbstractTreeNode> deepest,
        boolean skipUnrelated
    ) {
        parents.addLast(node);
        try {
            Object value = StructureViewNodes.unwrapValue(node);
            if (Comparing.equal(value, element) || node.canRepresent(element)) {
                return List.copyOf(parents);
            }
            if (value instanceof PsiElement valueElement && element instanceof PsiElement psiElement) {
                if (PsiTreeUtil.isAncestor(valueElement, psiElement, true)) {
                    if (parents.size() > deepest.size()) {
                        deepest.clear();
                        deepest.addAll(parents);
                    }
                }
                else if (skipUnrelated) {
                    return null;
                }
            }

            for (AbstractTreeNode child : getChildren(node)) {
                List<AbstractTreeNode> found = findPath(child, element, parents, deepest, skipUnrelated);
                if (found != null) {
                    return found;
                }
            }
            return null;
        }
        finally {
            parents.removeLast();
        }
    }

    @RequiredReadAction
    private static @Nullable AbstractTreeNode findClosestChild(AbstractTreeNode parent, PsiElement element) {
        TextRange range = element.getTextRange();
        if (range == null || range.isEmpty()) {
            return null;
        }

        int minDistance = 0;
        AbstractTreeNode closest = null;
        for (AbstractTreeNode child : getChildren(parent)) {
            Object value = StructureViewNodes.unwrapValue(child);
            if (value instanceof StubBasedPsiElement<?> stubBased && stubBased.getStub() != null) {
                continue;
            }
            TextRange childRange = value instanceof PsiElement psiElement ? psiElement.getTextRange() : null;
            if (childRange == null) {
                continue;
            }
            int distance = TextRangeUtil.getDistance(range, childRange);
            if (closest == null || distance < minDistance) {
                minDistance = distance;
                closest = child;
            }
        }
        return closest;
    }

    /**
     * @return the paths to the nodes the condition takes, from the root
     */
    @RequiredReadAction
    public List<List<AbstractTreeNode>> collectPaths(Predicate<AbstractTreeNode> condition) {
        List<List<AbstractTreeNode>> paths = new ArrayList<>();
        collectPaths(getRoot(), condition, new ArrayDeque<>(), paths);
        return paths;
    }

    @RequiredReadAction
    private static void collectPaths(
        AbstractTreeNode node,
        Predicate<AbstractTreeNode> condition,
        Deque<AbstractTreeNode> parents,
        List<List<AbstractTreeNode>> paths
    ) {
        parents.addLast(node);
        // the root may not be there to be selected
        if (parents.size() > 1 && condition.test(node)) {
            paths.add(List.copyOf(parents));
        }
        for (AbstractTreeNode child : getChildren(node)) {
            collectPaths(child, condition, parents, paths);
        }
        parents.removeLast();
    }

    // endregion

    @Override
    public void dispose() {
        myDisposed = true;
    }

    private class MyTreeModel extends TreeStructureWrappenModel<AbstractTreeNode> {
        private final StructureViewModel.@Nullable ExpandInfoProvider myExpandInfoProvider =
            StructureViewTree.this.myModel instanceof StructureViewModel.ExpandInfoProvider provider ? provider : null;

        private MyTreeModel() {
            super(StructureViewTree.this.myStructure);
        }

        @Override
        @RequiredReadAction
        public void buildChildren(
            Function<AbstractTreeNode, TreeNode<AbstractTreeNode>> nodeFactory,
            @Nullable AbstractTreeNode parentValue
        ) {
            List<AbstractTreeNode> children = new ArrayList<>();
            super.buildChildren(child -> {
                children.add(child);
                return nodeFactory.apply(child);
            }, parentValue);

            if (depthOf(parentValue) + 1 >= MAX_AUTO_EXPAND_DEPTH) {
                return;
            }
            boolean single = children.size() == 1 && myExpandInfoProvider != null && myExpandInfoProvider.isSmartExpand();
            for (AbstractTreeNode child : children) {
                if (single || StructureViewNodes.isAutoExpandNode(child, myExpandInfoProvider)) {
                    myAutoExpandNodes.put(child, Boolean.TRUE);
                }
            }
        }

        private static int depthOf(@Nullable AbstractTreeNode node) {
            int depth = 0;
            for (AbstractTreeNode each = node; each != null; each = (AbstractTreeNode) each.getParent()) {
                depth++;
            }
            return depth;
        }

        @Override
        @RequiredUIAccess
        public boolean onDoubleClick(Tree<AbstractTreeNode> tree, TreeNode<AbstractTreeNode> node, @Nullable InputDetails inputDetails) {
            AbstractTreeNode value = node.getValue();
            return value == null || !myDoubleClickHandler.test(value);
        }
    }
}
