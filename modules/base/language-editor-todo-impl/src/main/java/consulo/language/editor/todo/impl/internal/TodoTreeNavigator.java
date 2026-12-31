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
package consulo.language.editor.todo.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.todo.impl.internal.node.BaseToDoNode;
import consulo.language.editor.todo.impl.internal.node.SummaryNode;
import consulo.language.editor.todo.impl.internal.node.TodoItemNode;
import consulo.language.psi.search.TodoItem;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.view.tree.ProjectViewNode;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the items over the elements of the tree, whether they are loaded in it or not. A path goes from the element below the root,
 * which is not shown, to the item.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
final class TodoTreeNavigator {
    private final TodoTreeStructure myStructure;

    TodoTreeNavigator(TodoTreeStructure structure) {
        myStructure = structure;
    }

    private AbstractTreeNode getRoot() {
        return (AbstractTreeNode) myStructure.getRootElement();
    }

    /**
     * @return the path of the first item below the element, or of the element itself if it is an item
     */
    @RequiredReadAction
    List<AbstractTreeNode> findFirst(List<AbstractTreeNode> path) {
        return descend(path, true);
    }

    /**
     * @param path empty to begin with the first item
     * @return the item which follows, empty if there is none
     */
    @RequiredReadAction
    List<AbstractTreeNode> findNext(List<AbstractTreeNode> path) {
        // the items of a selected group are the ones which follow it
        if (path.isEmpty() || !(path.getLast() instanceof TodoItemNode)) {
            List<AbstractTreeNode> first = descend(path, true);
            if (!first.isEmpty()) {
                return first;
            }
        }
        return findAside(path, true);
    }

    @RequiredReadAction
    List<AbstractTreeNode> findPrevious(List<AbstractTreeNode> path) {
        return findAside(path, false);
    }

    /**
     * Tries the siblings of the last element, then those of its parent, and so on.
     */
    @RequiredReadAction
    private List<AbstractTreeNode> findAside(List<AbstractTreeNode> path, boolean forward) {
        for (int level = path.size() - 1; level >= 0; level--) {
            List<AbstractTreeNode> parentPath = path.subList(0, level);
            List<AbstractTreeNode> siblings = getChildren(parentPath);
            int index = siblings.indexOf(path.get(level));
            if (index < 0) {
                return List.of();
            }
            for (int i = forward ? index + 1 : index - 1; i >= 0 && i < siblings.size(); i += forward ? 1 : -1) {
                List<AbstractTreeNode> item = descend(append(parentPath, siblings.get(i)), forward);
                if (!item.isEmpty()) {
                    return item;
                }
            }
        }
        return List.of();
    }

    @RequiredReadAction
    private List<AbstractTreeNode> descend(List<AbstractTreeNode> path, boolean toFirst) {
        if (!path.isEmpty() && path.getLast() instanceof TodoItemNode) {
            return path;
        }
        List<AbstractTreeNode> children = getChildren(path);
        for (AbstractTreeNode child : toFirst ? children : children.reversed()) {
            List<AbstractTreeNode> item = descend(append(path, child), toFirst);
            if (!item.isEmpty()) {
                return item;
            }
        }
        return List.of();
    }

    /**
     * Looks only into the elements which may hold the file, so another grouping does not read all the files.
     *
     * @param file the file of the item, or of the directory to find
     * @param item null to find the file
     */
    @RequiredReadAction
    List<AbstractTreeNode> findPath(VirtualFile file, @Nullable TodoItem item) {
        return findPath(List.of(), file, item);
    }

    @RequiredReadAction
    private List<AbstractTreeNode> findPath(List<AbstractTreeNode> parentPath, VirtualFile file, @Nullable TodoItem item) {
        for (AbstractTreeNode child : getChildren(parentPath)) {
            List<AbstractTreeNode> path = append(parentPath, child);
            if (child instanceof TodoItemNode itemNode) {
                if (item != null && itemNode.canRepresent(item)) {
                    return path;
                }
            }
            else if (item == null && child instanceof ProjectViewNode<?> node && file.equals(node.getVirtualFile())) {
                return path;
            }
            else if (mayHold(child, file)) {
                List<AbstractTreeNode> found = findPath(path, file, item);
                if (!found.isEmpty()) {
                    return found;
                }
            }
        }
        return List.of();
    }

    private static boolean mayHold(AbstractTreeNode node, VirtualFile file) {
        return switch (node) {
            case SummaryNode summary -> true;
            case BaseToDoNode<?> todoNode -> todoNode.contains(file);
            case ProjectViewNode<?> viewNode -> viewNode.contains(file);
            default -> false;
        };
    }

    @RequiredReadAction
    private List<AbstractTreeNode> getChildren(List<AbstractTreeNode> path) {
        return myStructure.getChildren(path.isEmpty() ? getRoot() : path.getLast());
    }

    private static List<AbstractTreeNode> append(List<AbstractTreeNode> path, AbstractTreeNode node) {
        List<AbstractTreeNode> result = new ArrayList<>(path);
        result.add(node);
        return result;
    }
}
