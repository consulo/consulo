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
import consulo.disposer.Disposable;
import consulo.ide.impl.idea.codeInspection.ex.GlobalInspectionContextImpl;
import consulo.ide.impl.ui.tree.SnapshotTree;
import consulo.language.editor.inspection.CommonProblemDescriptor;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.project.Project;
import consulo.ui.TreeNode;
import consulo.ui.annotation.RequiredUIAccess;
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
public class InspectionTree extends SnapshotTree<InspectionTreeNode> {
    private final GlobalInspectionContextImpl myContext;
    private final InspectionTreeModel myModel;
    private boolean myRootExpanded;

    @RequiredUIAccess
    InspectionTree(Project project, GlobalInspectionContextImpl context, Disposable parentDisposable) {
        this(project, context, new InspectionTreeModel(context), parentDisposable);
    }

    @RequiredUIAccess
    private InspectionTree(Project project, GlobalInspectionContextImpl context, InspectionTreeModel model, Disposable parentDisposable) {
        super(project, model, parentDisposable);
        myContext = context;
        myModel = model;
        myModel.setRoot(new InspectionRootNode(project));

        getComponent().setSpeedSearchConverter(
            node -> node.getValue() == null ? "" : InspectionResultsViewComparator.getDisplayTextToSort(node.getValue().toString())
        );
    }

    @Override
    protected List<InspectionTreeNode> getChildren(@Nullable InspectionTreeNode parent) {
        return parent == null ? List.of(getRoot()) : parent.getChildren();
    }

    @Override
    protected List<InspectionTreeNode> getPath(InspectionTreeNode node) {
        return node.getPath();
    }

    public GlobalInspectionContextImpl getContext() {
        return myContext;
    }

    public InspectionTreeNode getRoot() {
        return Objects.requireNonNull(myModel.getRoot());
    }

    /**
     * Shows other nodes. What was open stays so, and if the selected node is gone, the nearest one is selected.
     */
    @RequiredUIAccess
    CompletableFuture<Void> setRoot(InspectionTreeNode root) {
        return replaceNodes(() -> myModel.setRoot(root)).thenComposeAsync(ignored -> {
            TreeNode<InspectionTreeNode> rootNode = isDisposed() ? null : getComponent().getRootNode();
            if (myRootExpanded || rootNode == null || getRoot().isLeaf()) {
                return CompletableFuture.completedFuture(null);
            }
            myRootExpanded = true;
            return rootNode.findChild(value -> true).thenAcceptAsync(this::expand, getUIAccess());
        }, getUIAccess());
    }

    /**
     * @return the tool every selected node belongs to, null if there are several
     */
    public @Nullable InspectionToolWrapper getSelectedToolWrapper() {
        InspectionToolWrapper toolWrapper = null;
        for (InspectionTreeNode selectedNode : getSelectedNodes()) {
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
        for (InspectionTreeNode node : getSelectedNodes()) {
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
        for (InspectionTreeNode node : getSelectedNodes()) {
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
        for (InspectionTreeNode node : getSelectedNodes()) {
            // it is counted with the parent
            if (Collections.disjoint(getSelectedNodes(), getParents(node))) {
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
        for (InspectionTreeNode node : getSelectedNodes()) {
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
