// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui.tree;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.FileBookmark;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class FileNode extends BookmarkNode<FileBookmark> {
    private final List<AbstractTreeNode<?>> myNodes = new ArrayList<>();
    private boolean myGrouped;

    public FileNode(Project project, FileBookmark bookmark) {
        super(project, bookmark);
    }

    /**
     * @return this node when it is asked for the first time, so that it is shown once
     */
    public synchronized @Nullable FileNode grouped() {
        if (myGrouped) {
            return null;
        }
        myGrouped = true;
        return this;
    }

    public synchronized @Nullable FileNode grouped(AbstractTreeNode<?> node) {
        node.setParent(this);
        myNodes.add(node);
        return grouped();
    }

    public synchronized void ungroup() {
        myGrouped = false;
        myNodes.clear();
    }

    @Override
    @RequiredReadAction
    public synchronized Collection<AbstractTreeNode> getChildren() {
        return List.copyOf(myNodes);
    }

    @Override
    public VirtualFile getVirtualFile() {
        return getValue().getFile();
    }
}
