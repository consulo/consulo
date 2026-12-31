// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui.tree;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.LineBookmark;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.ex.tree.PresentationData;
import consulo.virtualFileSystem.VirtualFile;

import java.util.Collection;
import java.util.List;

public class LineNode extends BookmarkNode<LineBookmark> {
    public LineNode(Project project, LineBookmark bookmark) {
        super(project, bookmark);
    }

    @Override
    public VirtualFile getVirtualFile() {
        return getValue().getFile();
    }

    @Override
    @RequiredReadAction
    public Collection<AbstractTreeNode> getChildren() {
        return List.of();
    }

    @Override
    @RequiredReadAction
    protected void update(PresentationData presentation) {
        int line = getValue().getLine() + 1;
        presentation.setIcon(wrapIcon(null));
        if (getParent() instanceof FileNode) {
            presentation.addText(line + ": ", SimpleTextAttributes.GRAYED_ATTRIBUTES);
            String description = getBookmarkDescription();
            if (description != null) {
                presentation.setPresentableText(description); // configure speed search
                presentation.addText(description, SimpleTextAttributes.REGULAR_ATTRIBUTES);
            }
        }
        else {
            addTextTo(presentation, getValue().getFile(), line);
        }
    }
}
