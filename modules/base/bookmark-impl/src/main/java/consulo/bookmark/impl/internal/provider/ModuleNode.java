// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.provider;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.impl.internal.ui.tree.BookmarkNode;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.ex.tree.PresentationData;

import java.util.Collection;
import java.util.List;

class ModuleNode extends BookmarkNode<ModuleBookmark> {
    ModuleNode(Project project, ModuleBookmark bookmark) {
        super(project, bookmark);
    }

    @Override
    @RequiredReadAction
    public Collection<AbstractTreeNode> getChildren() {
        return List.of();
    }

    @Override
    protected void update(PresentationData presentation) {
        presentation.setIcon(wrapIcon(getValue().isGroup() ? PlatformIconGroup.nodesModulegroup() : PlatformIconGroup.nodesModule()));
        presentation.setTooltip(getBookmarkDescription());
        presentation.setPresentableText(getValue().getName()); // configure speed search
        presentation.addText(getValue().getName(), SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES);
    }
}
