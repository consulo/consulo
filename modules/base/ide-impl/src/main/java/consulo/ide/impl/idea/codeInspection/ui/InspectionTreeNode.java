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
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.ui.image.Image;
import consulo.virtualFileSystem.status.FileStatus;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * A node of the results of an inspection. The nodes are built all together, and are not changed once the tree shows them.
 * <p>
 * Two nodes are equal if they stand for the same thing, so a tree which is built again keeps what was open and selected.
 *
 * @author max
 */
public abstract class InspectionTreeNode {
    private final List<InspectionTreeNode> myChildren = new ArrayList<>();
    // what the node was made of, the user object of some nodes is replaced later
    private final @Nullable Object myOrigin;
    private volatile @Nullable Object myUserObject;
    private @Nullable InspectionTreeNode myParent;
    private volatile boolean myResolved = false;

    protected InspectionTreeNode(@Nullable Object userObject) {
        myOrigin = userObject;
        myUserObject = userObject;
    }

    public @Nullable Object getUserObject() {
        return myUserObject;
    }

    protected void setUserObject(@Nullable Object userObject) {
        myUserObject = userObject;
    }

    public @Nullable InspectionTreeNode getParent() {
        return myParent;
    }

    public List<InspectionTreeNode> getChildren() {
        return Collections.unmodifiableList(myChildren);
    }

    public int getChildCount() {
        return myChildren.size();
    }

    public InspectionTreeNode getChildAt(int index) {
        return myChildren.get(index);
    }

    public boolean isLeaf() {
        return myChildren.isEmpty();
    }

    /**
     * Adds the node, which leaves the parent it had.
     */
    public void add(InspectionTreeNode child) {
        InspectionTreeNode oldParent = child.myParent;
        if (oldParent != null) {
            oldParent.removeChild(child);
        }
        child.myParent = this;
        myChildren.add(child);
    }

    private void removeChild(InspectionTreeNode child) {
        // the last one is the most likely, and equal nodes are not the same
        for (int i = myChildren.size() - 1; i >= 0; i--) {
            if (myChildren.get(i) == child) {
                myChildren.remove(i);
                return;
            }
        }
    }

    public void removeAllChildren() {
        for (InspectionTreeNode child : myChildren) {
            child.myParent = null;
        }
        myChildren.clear();
    }

    @RequiredReadAction
    void sortChildrenDeep(Comparator<? super InspectionTreeNode> comparator) {
        myChildren.sort(comparator);
        for (InspectionTreeNode child : myChildren) {
            child.sortChildrenDeep(comparator);
        }
    }

    /**
     * @return the nodes from the root to this one
     */
    public List<InspectionTreeNode> getPath() {
        List<InspectionTreeNode> path = new ArrayList<>();
        for (InspectionTreeNode node = this; node != null; node = node.getParent()) {
            path.add(node);
        }
        Collections.reverse(path);
        return path;
    }

    /**
     * Visits this node and everything below it, a parent goes before its children.
     */
    public void traverse(Consumer<? super InspectionTreeNode> consumer) {
        consumer.accept(this);
        for (InspectionTreeNode child : myChildren) {
            child.traverse(consumer);
        }
    }

    public abstract @Nullable Image getIcon();

    public int getProblemCount() {
        int sum = 0;
        for (InspectionTreeNode child : myChildren) {
            sum += child.getProblemCount();
        }
        return sum;
    }

    /**
     * @return how many problems of every level are here, the worst level goes first
     */
    @RequiredReadAction
    public Map<HighlightDisplayLevel, Integer> getProblemLevels() {
        Map<HighlightDisplayLevel, Integer> levels = new TreeMap<>(
            Comparator.comparing(HighlightDisplayLevel::getSeverity).reversed().thenComparing(HighlightDisplayLevel::toString)
        );
        collectProblemLevels(levels);
        return levels;
    }

    @RequiredReadAction
    protected void collectProblemLevels(Map<HighlightDisplayLevel, Integer> levels) {
        for (InspectionTreeNode child : myChildren) {
            child.collectProblemLevels(levels);
        }
    }

    /**
     * @return the element all the problems here belong to, null if there are several
     */
    @RequiredReadAction
    public @Nullable RefEntity getContainingFileLocalEntity() {
        RefEntity current = null;
        for (InspectionTreeNode child : myChildren) {
            RefEntity entity = child.getContainingFileLocalEntity();
            if (entity == null || current != null && current != entity) {
                return null;
            }
            current = entity;
        }
        return current;
    }

    @RequiredReadAction
    public boolean isValid() {
        return true;
    }

    public boolean isResolved() {
        return myResolved;
    }

    public boolean appearsBold() {
        return false;
    }

    public FileStatus getNodeStatus() {
        return FileStatus.NOT_CHANGED;
    }

    public void ignoreElement() {
        myResolved = true;
        for (InspectionTreeNode child : myChildren) {
            child.ignoreElement();
        }
    }

    public void amnesty() {
        myResolved = false;
        for (InspectionTreeNode child : myChildren) {
            child.amnesty();
        }
    }

    @Override
    public boolean equals(Object o) {
        return this == o || o instanceof InspectionTreeNode that && getClass() == that.getClass() && Objects.equals(myOrigin, that.myOrigin);
    }

    @Override
    public int hashCode() {
        return Objects.hash(getClass(), myOrigin);
    }

    @Override
    public String toString() {
        Object userObject = myUserObject;
        return userObject == null ? "" : userObject.toString();
    }
}
