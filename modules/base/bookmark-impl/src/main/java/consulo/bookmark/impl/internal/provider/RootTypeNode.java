// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.provider;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.impl.internal.ui.tree.BookmarkNode;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.ex.tree.PresentationData;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.Collection;

class RootTypeNode extends BookmarkNode<RootTypeBookmark> {
    RootTypeNode(Project project, RootTypeBookmark bookmark) {
        super(project, bookmark);
    }

    @Override
    public boolean contains(VirtualFile file) {
        return getValue().getType().containsFile(file);
    }

    @Override
    public @Nullable VirtualFile getVirtualFile() {
        return getValue().getFile();
    }

    @Override
    @RequiredReadAction
    public Collection<AbstractTreeNode> getChildren() {
        return computeDirectoryChildren();
    }

    @Override
    protected void update(PresentationData presentation) {
        presentation.setIcon(wrapIcon(PlatformIconGroup.nodesFolder()));
        addTextTo(
            presentation,
            StringUtil.notNullize(getValue().getType().getDisplayName()),
            BookmarkLocalize.bookmarkScratchesAndConsoles().get(),
            0
        );
    }
}
