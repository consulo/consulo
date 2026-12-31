// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui.tree;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.FileBookmark;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.ex.tree.PresentationData;
import consulo.virtualFileSystem.VirtualFile;

import java.util.Collection;

public class FolderNode extends BookmarkNode<FileBookmark> {
    public FolderNode(Project project, FileBookmark bookmark) {
        super(project, bookmark);
    }

    @Override
    public VirtualFile getVirtualFile() {
        return getValue().getFile();
    }

    @Override
    @RequiredReadAction
    public Collection<AbstractTreeNode> getChildren() {
        return computeDirectoryChildren();
    }

    @Override
    @RequiredReadAction
    protected void update(PresentationData presentation) {
        ScratchPresentation scratch = computeScratchPresentation(myProject, getVirtualFile());
        if (scratch == null) {
            super.update(presentation);
        }
        else {
            presentation.setIcon(wrapIcon(scratch.icon() != null ? scratch.icon() : findFileIcon()));
            addTextTo(presentation, scratch.name(), null, 0);
        }
    }
}
