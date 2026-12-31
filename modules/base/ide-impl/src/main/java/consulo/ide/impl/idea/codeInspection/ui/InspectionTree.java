/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

package consulo.ide.impl.idea.codeInspection.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ide.impl.idea.codeInspection.ex.GlobalInspectionContextImpl;
import consulo.language.editor.inspection.CommonProblemDescriptor;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.project.Project;
import consulo.ui.Tree;
import consulo.ui.TreeExecutor;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.tree.ApplicationTreeExecutorFactory;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * The tree of the results. The selection can be asked from any thread.
 *
 * @author max
 */
public class InspectionTree {
    /**
     * Where a node was, to find the nearest one when it is gone.
     *
     * @param indices the place of every node of the path in its parent
     */
    private record SelectedPath(List<InspectionTreeNode> path, int[] indices) {
        private static SelectedPath of(InspectionTreeNode node) {
            List<InspectionTreeNode> path = node.getPath();
            int[] indices = new int[path.size()];
            for (int i = 1; i < indices.length; i++) {
                indices[i] = path.get(i - 1).getChildren().indexOf(path.get(i));
            }
            return new SelectedPath(path, indices);
        }

        private InspectionTreeNode findIn(InspectionTreeNode root) {
            InspectionTreeNode result = root;
            for (int i = 1; i < path.size() && !result.isLeaf(); i++) {
                List<InspectionTreeNode> children = result.getChildren();
                int index = children.indexOf(path.get(i));
                if (index < 0) {
                    // Exactly same element not found. Trying to select somewhat near.
                    return children.get(Math.clamp(indices[i], 0, children.size() - 1));
                }
                result = children.get(index);
            }
            return result;
        }
    }

    private final Project myProject;
    private final GlobalInspectionContextImpl myContext;
    private final TreeExecutor myExecutor;
    private final InspectionTreeModel myModel;
    private final Tree<InspectionTreeNode> myTree;

    private volatile List<InspectionTreeNode> mySelectedNodes = List.of();
    private boolean myRootExpanded;
    private boolean mySelectedByCode;
    private volatile boolean myDisposed;

    @RequiredUIAccess
    InspectionTree(Project project, GlobalInspectionContextImpl context, Disposable parentDisposable) {
        myProject = project;
        myContext = context;
        myModel = new InspectionTreeModel(context);
        myModel.setRoot(new InspectionRootNode(project));
        myExecutor = Application.get().getInstance(ApplicationTreeExecutorFactory.class).forBackgroundThreadWithReadAction(parentDisposable);

        myTree = Tree.create(null, myModel, myExecutor);
        Disposer.register(parentDisposable, myTree.destroyHook());
        Disposer.register(parentDisposable, () -> myDisposed = true);
        myTree.setAllowMultipleSelect(true);
        myTree.setSpeedSearchConverter(
            node -> node.getValue() == null ? "" : InspectionResultsViewComparator.getDisplayTextToSort(node.getValue().toString())
        );
        myTree.addSelectListener(event -> updateSelection());
        myTree.addExpandListener(event -> {
            // Smart expand
            InspectionTreeNode value = event.getValue().getValue();
            if (value != null && value.getChildCount() == 1) {
                event.getValue().findChild(child -> true).thenAcceptAsync(this::expand, getUIAccess());
            }
        });
    }

    public Tree<InspectionTreeNode> getComponent() {
        return myTree;
    }

    TreeExecutor getExecutor() {
        return myExecutor;
    }

    public GlobalInspectionContextImpl getContext() {
        return myContext;
    }

    public InspectionTreeNode getRoot() {
        return Objects.requireNonNull(myModel.getRoot());
    }

    private UIAccess getUIAccess() {
        return myProject.getUIAccess();
    }

    @RequiredUIAccess
    private void updateSelection() {
        List<InspectionTreeNode> nodes = new ArrayList<>();
        for (TreeNode<InspectionTreeNode> node : myTree.getSelectedNodes()) {
            InspectionTreeNode value = node.getValue();
            if (value != null) {
                nodes.add(value);
            }
        }
        mySelectedNodes = List.copyOf(nodes);
    }

    /**
     * Shows other nodes. What was open stays so, and if the selected node is gone, the nearest one is selected.
     */
    @RequiredUIAccess
    CompletableFuture<?> setRoot(InspectionTreeNode root) {
        List<InspectionTreeNode> selected = mySelectedNodes;
        SelectedPath path = selected.isEmpty() ? null : SelectedPath.of(selected.getLast());
        myModel.setRoot(root);
        return refresh().thenComposeAsync(ignored -> {
            if (myDisposed || path == null || myModel.getRoot() != root || myTree.getSelectedNode() != null) {
                return CompletableFuture.completedFuture(null);
            }
            return select(path.findIn(root));
        }, getUIAccess());
    }

    /**
     * Reads again what the nodes show.
     */
    @RequiredUIAccess
    CompletableFuture<?> refresh() {
        return myTree.refreshAll().thenComposeAsync(ignored -> {
            if (myDisposed) {
                return CompletableFuture.completedFuture(null);
            }
            updateSelection();
            TreeNode<InspectionTreeNode> root = myTree.getRootNode();
            if (myRootExpanded || root == null || getRoot().isLeaf()) {
                return CompletableFuture.completedFuture(null);
            }
            myRootExpanded = true;
            return root.findChild(value -> true).thenAcceptAsync(this::expand, getUIAccess());
        }, getUIAccess());
    }

    @RequiredUIAccess
    private void expand(@Nullable TreeNode<InspectionTreeNode> node) {
        if (node != null && !node.isLeaf() && !myDisposed) {
            myTree.expand(node);
        }
    }

    /**
     * Opens the parents of the node and selects it.
     */
    @RequiredUIAccess
    CompletableFuture<?> select(InspectionTreeNode node) {
        TreeNode<InspectionTreeNode> root = myTree.getRootNode();
        if (root == null) {
            return CompletableFuture.completedFuture(null);
        }
        return findNode(root, node.getPath(), 0).thenAcceptAsync(treeNode -> {
            if (treeNode != null && !myDisposed && myTree.getSelectedNode() != treeNode) {
                mySelectedByCode = true;
                myTree.select(treeNode);
            }
        }, getUIAccess());
    }

    /**
     * To be asked once for every change of the selection.
     *
     * @return whether it was changed by the view and not by the user
     */
    boolean takeSelectedByCode() {
        boolean selectedByCode = mySelectedByCode;
        mySelectedByCode = false;
        return selectedByCode;
    }

    private static CompletableFuture<@Nullable TreeNode<InspectionTreeNode>> findNode(
        TreeNode<InspectionTreeNode> parent,
        List<InspectionTreeNode> path,
        int index
    ) {
        InspectionTreeNode value = path.get(index);
        return parent.findChild(value::equals).thenCompose(
            node -> node == null || index == path.size() - 1 ? CompletableFuture.completedFuture(node) : findNode(node, path, index + 1)
        );
    }

    public List<InspectionTreeNode> getSelectedNodes() {
        return mySelectedNodes;
    }

    /**
     * @return the tool every selected node belongs to, null if there are several
     */
    public @Nullable InspectionToolWrapper getSelectedToolWrapper() {
        InspectionToolWrapper toolWrapper = null;
        for (InspectionTreeNode selectedNode : mySelectedNodes) {
            for (InspectionTreeNode node = selectedNode; node != null; node = node.getParent()) {
                if (node instanceof InspectionNode inspectionNode) {
                    InspectionToolWrapper wrapper = inspectionNode.getToolWrapper();
                    if (toolWrapper == null) {
                        toolWrapper = wrapper;
                    }
                    else if (toolWrapper != wrapper) {
                        return null;
                    }
                    break;
                }
            }
        }
        return toolWrapper;
    }

    @RequiredReadAction
    public RefEntity[] getSelectedElements() {
        if (getSelectedToolWrapper() == null) {
            return RefEntity.EMPTY_ELEMENTS_ARRAY;
        }

        Set<RefEntity> elements = new LinkedHashSet<>();
        for (InspectionTreeNode node : mySelectedNodes) {
            addElementsInNode(node, elements);
        }
        List<RefEntity> result = new ArrayList<>(elements);
        Collections.reverse(result);
        return result.toArray(RefEntity.EMPTY_ELEMENTS_ARRAY);
    }

    @RequiredReadAction
    private static void addElementsInNode(InspectionTreeNode node, Set<RefEntity> out) {
        if (!node.isValid()) {
            return;
        }
        RefEntity element = getElement(node);
        if (element != null) {
            out.add(element);
        }
        for (InspectionTreeNode child : node.getChildren()) {
            addElementsInNode(child, out);
        }
    }

    private static @Nullable RefEntity getElement(InspectionTreeNode node) {
        if (node instanceof RefElementNode refElementNode) {
            return refElementNode.getElement();
        }
        return node instanceof ProblemDescriptionNode problemDescriptionNode ? problemDescriptionNode.getElement() : null;
    }

    /**
     * @return the element which contains everything what is selected
     */
    @Nullable RefEntity getCommonSelectedElement() {
        List<InspectionTreeNode> common = null;
        for (InspectionTreeNode node : mySelectedNodes) {
            List<InspectionTreeNode> path = node.getPath();
            if (common == null) {
                common = path;
                continue;
            }
            int size = 0;
            while (size < Math.min(common.size(), path.size()) && common.get(size) == path.get(size)) {
                size++;
            }
            common = common.subList(0, size);
        }
        return common != null && !common.isEmpty() && common.getLast() instanceof RefElementNode node ? node.getElement() : null;
    }

    @RequiredReadAction
    int getSelectedProblemCount() {
        int count = 0;
        for (InspectionTreeNode node : mySelectedNodes) {
            // it is counted with the parent
            if (Collections.disjoint(mySelectedNodes, getParents(node))) {
                for (int levelCount : node.getProblemLevels().values()) {
                    count += levelCount;
                }
            }
        }
        return count;
    }

    private static List<InspectionTreeNode> getParents(InspectionTreeNode node) {
        List<InspectionTreeNode> path = node.getPath();
        return path.subList(0, path.size() - 1);
    }

    @RequiredReadAction
    public CommonProblemDescriptor[] getSelectedDescriptors() {
        Set<CommonProblemDescriptor> descriptors = new LinkedHashSet<>();
        for (InspectionTreeNode node : mySelectedNodes) {
            traverseDescriptors(node, descriptors);
        }
        return descriptors.isEmpty() ? ProblemDescriptor.EMPTY_ARRAY : descriptors.toArray(new CommonProblemDescriptor[0]);
    }

    @RequiredReadAction
    private static void traverseDescriptors(InspectionTreeNode node, Set<CommonProblemDescriptor> descriptors) {
        if (node instanceof ProblemDescriptionNode problemDescriptionNode) {
            CommonProblemDescriptor descriptor = problemDescriptionNode.getDescriptor();
            if (descriptor != null) {
                descriptors.add(descriptor);
            }
        }
        for (int i = node.getChildCount() - 1; i >= 0; i--) {
            traverseDescriptors(node.getChildAt(i), descriptors);
        }
    }
}
