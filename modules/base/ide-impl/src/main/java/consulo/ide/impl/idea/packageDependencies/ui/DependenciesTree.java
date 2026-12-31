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
package consulo.ide.impl.idea.packageDependencies.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.disposer.Disposable;
import consulo.ide.impl.ui.tree.SnapshotTree;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import consulo.usage.localize.UsageLocalize;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * One of the two trees with files. The root is not shown.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
final class DependenciesTree extends SnapshotTree<PackageDependenciesNode> {
    private static final int MAX_NODES_TO_EXPAND = 10;
    private static final int MAX_CHILDREN_TO_EXPAND = 5;

    private record RowPresentation(String text, String filesCount, @Nullable Image icon, boolean marked, boolean valid) {
        private void render(TextItemPresentation presentation) {
            if (valid) {
                presentation.withIcon(icon);
            }
            else {
                presentation.append(LocalizeValue.join(UsageLocalize.nodeInvalid(), LocalizeValue.space()), TextAttribute.ERROR);
            }
            presentation.append(text, marked ? TextAttribute.ERROR : TextAttribute.REGULAR);
            presentation.append(filesCount, TextAttribute.GRAYED);
        }
    }

    private static final class Model implements TreeModel<PackageDependenciesNode> {
        private volatile @Nullable PackageDependenciesNode myRoot;

        @RequiredReadAction
        @Override
        public void buildChildren(
            Function<PackageDependenciesNode, TreeNode<PackageDependenciesNode>> nodeFactory,
            @Nullable PackageDependenciesNode parentValue
        ) {
            PackageDependenciesNode parent = parentValue == null ? myRoot : parentValue;
            for (PackageDependenciesNode child : listChildren(parent)) {
                RowPresentation presentation = new RowPresentation(
                    child.toString(),
                    child.getPresentableFilesCount(),
                    child.getIcon(),
                    child.hasMarked(),
                    child.isValid()
                );
                TreeNode<PackageDependenciesNode> node = nodeFactory.apply(child);
                node.setLeaf(child.getChildCount() == 0);
                node.setRenderer((value, itemPresentation) -> presentation.render(itemPresentation));
            }
        }
    }

    private final Model myModel;

    @RequiredUIAccess
    DependenciesTree(Project project, Disposable parentDisposable) {
        this(project, new Model(), parentDisposable);
    }

    @RequiredUIAccess
    private DependenciesTree(Project project, Model model, Disposable parentDisposable) {
        super(project, model, parentDisposable);
        myModel = model;
        getComponent().setSpeedSearchConverter(node -> node.getValue() == null ? "" : node.getValue().toString());
    }

    private static List<PackageDependenciesNode> listChildren(@Nullable PackageDependenciesNode parent) {
        List<PackageDependenciesNode> children = new ArrayList<>();
        if (parent != null) {
            for (int i = 0; i < parent.getChildCount(); i++) {
                children.add((PackageDependenciesNode) parent.getChildAt(i));
            }
        }
        return children;
    }

    @Override
    protected List<PackageDependenciesNode> getChildren(@Nullable PackageDependenciesNode parent) {
        return listChildren(parent == null ? myModel.myRoot : parent);
    }

    @Override
    protected List<PackageDependenciesNode> getPath(PackageDependenciesNode node) {
        List<PackageDependenciesNode> path = new ArrayList<>();
        for (PackageDependenciesNode current = node; current.getParent() != null; current = (PackageDependenciesNode) current.getParent()) {
            path.addFirst(current);
        }
        return path;
    }

    @Nullable PackageDependenciesNode getRoot() {
        return myModel.myRoot;
    }

    @RequiredUIAccess
    CompletableFuture<Void> setRoot(PackageDependenciesNode root) {
        return replaceNodes(() -> myModel.myRoot = root).thenComposeAsync(ignored -> expandFirstLevel(root), getUIAccess());
    }

    @RequiredUIAccess
    private CompletableFuture<Void> expandFirstLevel(PackageDependenciesNode root) {
        TreeNode<PackageDependenciesNode> rootNode = isDisposed() ? null : getComponent().getRootNode();
        if (rootNode == null || root != getRoot() || root.getChildCount() == 0 || root.getChildCount() >= MAX_NODES_TO_EXPAND) {
            return CompletableFuture.completedFuture(null);
        }
        // the children are there after the first one is found
        return rootNode.findChild(value -> true).thenAcceptAsync(ignored -> {
            for (TreeNode<PackageDependenciesNode> node : rootNode.getLoadedChildren()) {
                PackageDependenciesNode value = node.getValue();
                if (value != null && !isTooWide(value)) {
                    expand(node);
                }
            }
        }, getUIAccess());
    }

    private static boolean isTooWide(PackageDependenciesNode node) {
        int count = node.getChildCount();
        return count > MAX_CHILDREN_TO_EXPAND
            //another level of nesting
            || count == 1 && node.getChildAt(0).getChildCount() > MAX_CHILDREN_TO_EXPAND;
    }
}
