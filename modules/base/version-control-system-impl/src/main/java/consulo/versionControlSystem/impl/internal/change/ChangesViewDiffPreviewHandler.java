// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.commit.EditedCommitDetails;
import consulo.versionControlSystem.impl.internal.change.ChangeViewDiffRequestProcessor.ChangeWrapper;
import consulo.versionControlSystem.impl.internal.change.ChangeViewDiffRequestProcessor.UnversionedFileWrapper;
import consulo.versionControlSystem.impl.internal.change.ChangeViewDiffRequestProcessor.Wrapper;
import consulo.versionControlSystem.impl.internal.change.ui.ChangeListTreeItem;
import consulo.versionControlSystem.impl.internal.change.ui.ChangeTreeItem;
import consulo.versionControlSystem.impl.internal.change.ui.ChangesTreeDiffPreviewHandler;
import consulo.versionControlSystem.impl.internal.change.ui.ChangesTreeGroupKind;
import consulo.versionControlSystem.impl.internal.change.ui.ChangesTreeItem;
import consulo.versionControlSystem.impl.internal.change.ui.ChangesTreeSnapshot;
import consulo.versionControlSystem.impl.internal.change.ui.EditedCommitChangeTreeItem;
import consulo.versionControlSystem.impl.internal.change.ui.EditedCommitTreeItem;
import consulo.versionControlSystem.impl.internal.change.ui.FileGroupTreeItem;
import consulo.versionControlSystem.impl.internal.change.ui.FileTreeItem;
import consulo.versionControlSystem.impl.internal.change.ui.UnifiedChangesTree;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ChangesViewDiffPreviewHandler extends ChangesTreeDiffPreviewHandler {
    public static final ChangesViewDiffPreviewHandler INSTANCE = new ChangesViewDiffPreviewHandler();

    private record Node(ChangesTreeItem item, List<ChangesTreeItem> parents) {
        private Object getUserObject() {
            return UnifiedChangesTree.getUserObject(item);
        }

        private boolean isUnderTag(Object tag) {
            for (ChangesTreeItem parent : parents) {
                if (tag.equals(UnifiedChangesTree.getUserObject(parent))) {
                    return true;
                }
            }
            return false;
        }

        private @Nullable ChangeListTreeItem findChangeListNode() {
            for (int i = parents.size() - 1; i >= 0; i--) {
                if (parents.get(i) instanceof ChangeListTreeItem changeListItem) {
                    return changeListItem;
                }
            }
            return null;
        }

        private @Nullable EditedCommitTreeItem findAmendNode() {
            for (int i = parents.size() - 1; i >= 0; i--) {
                if (parents.get(i) instanceof EditedCommitTreeItem editedCommitItem) {
                    return editedCommitItem;
                }
            }
            return null;
        }

        /**
         * The node that defines the group of this node for the "Go to Changed File" pop-up: the
         * changelist node or the unversioned files node it belongs to.
         */
        private @Nullable Node findDiffGroupNode() {
            for (int i = parents.size() - 1; i >= 0; i--) {
                ChangesTreeItem parent = parents.get(i);
                if (parent instanceof ChangeListTreeItem
                    || parent instanceof FileGroupTreeItem fileGroup && fileGroup.kind() == ChangesTreeGroupKind.UNVERSIONED) {
                    return new Node(parent, parents.subList(0, i));
                }
            }
            return null;
        }
    }

    private ChangesViewDiffPreviewHandler() {
    }

    @Override
    public boolean isShowAllChangesForEmptySelection() {
        return false;
    }

    @Override
    public Iterable<Wrapper> iterateSelectedChanges(UnifiedChangesTree tree) {
        List<Node> selectedNodes = selectedNodes(tree);
        return wrap(tree.getProject(), selectedNodes, unversionedFiles(selectedNodes));
    }

    @Override
    public Iterable<Wrapper> iterateChangesFromSameGroup(UnifiedChangesTree tree, Wrapper change) {
        Node node = findNodeWithObject(tree.getSnapshot(), change.getUserObject());
        Node groupNode = node != null ? node.findDiffGroupNode() : null;
        if (groupNode == null) {
            return iterateSelectedChanges(tree);
        }
        List<Node> model = allUnder(tree.getSnapshot(), groupNode);
        return wrap(tree.getProject(), model, unversionedFiles(model));
    }

    @Override
    public Iterable<Wrapper> iterateAllChanges(UnifiedChangesTree tree) {
        List<Node> allNodes = allNodes(tree.getSnapshot());
        List<Node> changesNodes = new ArrayList<>();
        for (Node node : allNodes) {
            if (node.item() instanceof ChangeTreeItem || node.item() instanceof EditedCommitChangeTreeItem) {
                changesNodes.add(node);
            }
        }
        return wrap(tree.getProject(), changesNodes, unversionedFiles(allNodes));
    }

    @Override
    @RequiredUIAccess
    public void selectChange(UnifiedChangesTree tree, Wrapper change) {
        Object tag = change.getTag() instanceof ChangesViewUserObjectTag userObjectTag ? userObjectTag.getUserObject() : null;
        List<ChangesTreeItem> treePath = tree.findNodePathInTree(change.getUserObject(), tag);
        if (treePath == null) {
            return;
        }
        tree.selectPath(treePath);
    }

    private static List<Wrapper> wrap(Project project, List<Node> changesNodes, List<FilePath> unversioned) {
        List<Wrapper> result = new ArrayList<>();
        for (Node node : changesNodes) {
            Wrapper wrapper = wrapNode(project, node);
            if (wrapper != null) {
                result.add(wrapper);
            }
        }
        for (FilePath path : unversioned) {
            result.add(new UnversionedFileWrapper(path));
        }
        return result;
    }

    private static @Nullable Wrapper wrapNode(Project project, Node node) {
        Object nodeObject = node.getUserObject();
        if (nodeObject instanceof Change change) {
            return new ChangeWrapper(change, wrapNodeToTag(node));
        }
        if (nodeObject instanceof VirtualFile file) {
            return node.isUnderTag(ChangesTreeGroupKind.MODIFIED_WITHOUT_EDITING) ? wrapHijacked(project, file) : null;
        }
        return null;
    }

    private static @Nullable Wrapper wrapHijacked(Project project, VirtualFile file) {
        Change change = UnifiedChangesTree.toHijackedChange(project, file);
        return change != null ? new ChangeWrapper(change, ChangesTreeGroupKind.MODIFIED_WITHOUT_EDITING) : null;
    }

    private static @Nullable Object wrapNodeToTag(Node node) {
        ChangeListTreeItem changeListNode = node.findChangeListNode();
        if (changeListNode != null) {
            return new ChangeListWrapper(changeListNode.changeList());
        }
        EditedCommitTreeItem amendNode = node.findAmendNode();
        return amendNode != null && amendNode.editedCommit() instanceof EditedCommitDetails details ? new AmendChangeWrapper(details) : null;
    }

    private static List<FilePath> unversionedFiles(List<Node> nodes) {
        List<FilePath> result = new ArrayList<>();
        for (Node node : nodes) {
            if (node.item() instanceof FileTreeItem fileItem && fileItem.kind() == ChangesTreeGroupKind.UNVERSIONED
                && node.getUserObject() instanceof FilePath path) {
                result.add(path);
            }
        }
        return result;
    }

    private static List<Node> selectedNodes(UnifiedChangesTree tree) {
        Set<ChangesTreeItem> selected = new HashSet<>(tree.getSelectedItems());
        List<Node> result = new ArrayList<>();
        if (selected.isEmpty()) {
            return result;
        }
        for (Node node : allNodes(tree.getSnapshot())) {
            if (selected.contains(node.item()) || containsAny(selected, node.parents())) {
                result.add(node);
            }
        }
        return result;
    }

    private static boolean containsAny(Set<ChangesTreeItem> items, List<ChangesTreeItem> parents) {
        for (ChangesTreeItem parent : parents) {
            if (items.contains(parent)) {
                return true;
            }
        }
        return false;
    }

    private static @Nullable Node findNodeWithObject(ChangesTreeSnapshot snapshot, Object userObject) {
        for (Node node : allNodes(snapshot)) {
            if (userObject.equals(node.getUserObject())) {
                return node;
            }
        }
        return null;
    }

    private static List<Node> allNodes(ChangesTreeSnapshot snapshot) {
        List<Node> result = new ArrayList<>();
        collectNodes(snapshot, null, List.of(), result);
        return result;
    }

    private static List<Node> allUnder(ChangesTreeSnapshot snapshot, Node node) {
        List<Node> result = new ArrayList<>();
        result.add(node);
        List<ChangesTreeItem> parents = new ArrayList<>(node.parents());
        parents.add(node.item());
        collectNodes(snapshot, node.item(), List.copyOf(parents), result);
        return result;
    }

    private static void collectNodes(ChangesTreeSnapshot snapshot,
                                     @Nullable ChangesTreeItem parent,
                                     List<ChangesTreeItem> parents,
                                     List<Node> result) {
        for (ChangesTreeItem item : snapshot.getChildren(parent)) {
            result.add(new Node(item, parents));
            if (snapshot.isGroup(item)) {
                List<ChangesTreeItem> childParents = new ArrayList<>(parents);
                childParents.add(item);
                collectNodes(snapshot, item, List.copyOf(childParents), result);
            }
        }
    }
}
