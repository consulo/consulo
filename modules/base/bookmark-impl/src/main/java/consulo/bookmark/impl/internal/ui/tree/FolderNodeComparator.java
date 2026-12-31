// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui.tree;

import consulo.project.Project;
import consulo.project.ui.view.ProjectView;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.view.tree.GroupByTypeComparator;
import consulo.project.ui.view.tree.ProjectViewNode;
import consulo.ui.ex.tree.NodeDescriptor;

import java.util.Comparator;

/**
 * Sorts what is below a folder as the project view does, the other nodes stay in their order.
 */
class FolderNodeComparator implements Comparator<NodeDescriptor> {
    private static final String PROJECT_PANE_ID = "ProjectPane";

    private final Project myProject;

    FolderNodeComparator(Project project) {
        myProject = project;
    }

    @Override
    public int compare(NodeDescriptor descriptor1, NodeDescriptor descriptor2) {
        if (!isBelowFolder(descriptor1) || !isBelowFolder(descriptor2)) {
            return 0;
        }
        // there is no project view without a user interface
        ProjectView projectView = myProject.getInstanceIfCreated(ProjectView.class);
        return new GroupByTypeComparator(projectView, PROJECT_PANE_ID).compare(descriptor1, descriptor2);
    }

    private static boolean isBelowFolder(NodeDescriptor<?> descriptor) {
        return descriptor instanceof ProjectViewNode<?> node
            && node.getParent() instanceof AbstractTreeNode<?> parent
            && BookmarkNode.parentFolderNode(parent) != null;
    }
}
