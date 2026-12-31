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
package consulo.ide.impl.ui.tree;

import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.project.Project;
import consulo.ui.Tree;
import consulo.ui.TreeExecutor;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.tree.ApplicationTreeExecutorFactory;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * A tree of nodes which are built all together, and are replaced all together when something changes.
 * <p>
 * The nodes are compared by {@code equals}, so what was open and selected stays so after the replacement.
 * The selection can be asked from any thread.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
public abstract class SnapshotTree<N> {
    /**
     * Where a node was, to find the nearest one when it is gone.
     *
     * @param indices the place of every node of the path in its parent
     */
    private record SelectedPath<N>(List<N> path, List<Integer> indices) {
    }

    protected final Project myProject;
    private final TreeExecutor myExecutor;
    private final Tree<N> myTree;

    private volatile List<N> mySelectedNodes = List.of();
    private boolean mySelectedByCode;
    private int myReplaceCount;
    private volatile boolean myDisposed;

    /**
     * @param model shows what {@link #getChildren} answers, it is asked in background with a read lock
     */
    @RequiredUIAccess
    protected SnapshotTree(Project project, TreeModel<N> model, Disposable parentDisposable) {
        myProject = project;
        myExecutor = Application.get().getInstance(ApplicationTreeExecutorFactory.class).forBackgroundThreadWithReadAction(parentDisposable);

        myTree = Tree.create(null, model, myExecutor);
        Disposer.register(parentDisposable, myTree.destroyHook());
        Disposer.register(parentDisposable, () -> myDisposed = true);
        myTree.setAllowMultipleSelect(true);
        myTree.addSelectListener(event -> updateSelection());
        myTree.addExpandListener(event -> {
            // Smart expand
            N value = event.getValue().getValue();
            if (value != null && getChildren(value).size() == 1) {
                event.getValue().findChild(child -> true).thenAcceptAsync(this::expand, getUIAccess());
            }
        });
    }

    /**
     * @param parent null for the nodes of the top level
     */
    protected abstract List<N> getChildren(@Nullable N parent);

    /**
     * @return the nodes from the top level to this one
     */
    protected abstract List<N> getPath(N node);

    public Tree<N> getComponent() {
        return myTree;
    }

    public TreeExecutor getExecutor() {
        return myExecutor;
    }

    public List<N> getSelectedNodes() {
        return mySelectedNodes;
    }

    /**
     * @return null if there is no selected node, or there are several
     */
    public @Nullable N getSelectedNode() {
        List<N> nodes = mySelectedNodes;
        return nodes.size() == 1 ? nodes.getFirst() : null;
    }

    protected boolean isDisposed() {
        return myDisposed;
    }

    protected UIAccess getUIAccess() {
        return myProject.getUIAccess();
    }

    @RequiredUIAccess
    private void updateSelection() {
        List<N> nodes = new ArrayList<>();
        for (TreeNode<N> node : myTree.getSelectedNodes()) {
            N value = node.getValue();
            if (value != null) {
                nodes.add(value);
            }
        }
        mySelectedNodes = List.copyOf(nodes);
    }

    /**
     * Shows other nodes. If the selected node is gone, the nearest one is selected.
     *
     * @param replacement gives the other nodes to the model
     */
    @RequiredUIAccess
    protected CompletableFuture<Void> replaceNodes(@RequiredUIAccess Runnable replacement) {
        List<N> selected = mySelectedNodes;
        SelectedPath<N> path = selected.isEmpty() ? null : createSelectedPath(selected.getLast());
        int replaceCount = ++myReplaceCount;
        replacement.run();
        return refresh().thenComposeAsync(ignored -> {
            if (myDisposed || path == null || replaceCount != myReplaceCount || myTree.getSelectedNode() != null) {
                return CompletableFuture.completedFuture(null);
            }
            N node = findNearest(path);
            return node == null ? CompletableFuture.completedFuture(null) : select(node);
        }, getUIAccess());
    }

    private SelectedPath<N> createSelectedPath(N node) {
        List<N> path = getPath(node);
        List<Integer> indices = new ArrayList<>();
        N parent = null;
        for (N child : path) {
            indices.add(getChildren(parent).indexOf(child));
            parent = child;
        }
        return new SelectedPath<>(path, indices);
    }

    private @Nullable N findNearest(SelectedPath<N> path) {
        N result = null;
        for (int i = 0; i < path.path().size(); i++) {
            List<N> children = getChildren(result);
            if (children.isEmpty()) {
                return result;
            }
            int index = children.indexOf(path.path().get(i));
            if (index < 0) {
                // Exactly same element not found. Trying to select somewhat near.
                return children.get(Math.clamp(path.indices().get(i), 0, children.size() - 1));
            }
            result = children.get(index);
        }
        return result;
    }

    /**
     * Reads again what the nodes show.
     */
    @RequiredUIAccess
    public CompletableFuture<Void> refresh() {
        return myTree.refreshAll().thenAcceptAsync(ignored -> {
            if (!myDisposed) {
                updateSelection();
            }
        }, getUIAccess());
    }

    @RequiredUIAccess
    protected void expand(@Nullable TreeNode<N> node) {
        if (node != null && !node.isLeaf() && !myDisposed) {
            myTree.expand(node);
        }
    }

    /**
     * Opens the parents of the node and selects it.
     */
    @RequiredUIAccess
    public CompletableFuture<Void> select(N node) {
        TreeNode<N> root = myTree.getRootNode();
        if (root == null) {
            return CompletableFuture.completedFuture(null);
        }
        return findNode(root, getPath(node), 0).thenAcceptAsync(treeNode -> {
            if (treeNode != null && !myDisposed && myTree.getSelectedNode() != treeNode) {
                mySelectedByCode = true;
                myTree.select(treeNode);
            }
        }, getUIAccess());
    }

    private static <N> CompletableFuture<@Nullable TreeNode<N>> findNode(TreeNode<N> parent, List<N> path, int index) {
        N value = path.get(index);
        return parent.findChild(value::equals).thenCompose(
            node -> node == null || index == path.size() - 1 ? CompletableFuture.completedFuture(node) : findNode(node, path, index + 1)
        );
    }

    /**
     * To be asked once for every change of the selection.
     *
     * @return whether it was changed by the view and not by the user
     */
    public boolean takeSelectedByCode() {
        boolean selectedByCode = mySelectedByCode;
        mySelectedByCode = false;
        return selectedByCode;
    }
}
