// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.provider;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.impl.internal.ui.tree.BookmarkNode;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.ex.tree.PresentationData;
import consulo.ui.image.ImageEffects;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileManager;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;

public class UrlNode extends BookmarkNode<InvalidBookmark> {
    private final @Nullable VirtualFile myCachedVirtualFile;

    @RequiredReadAction
    UrlNode(Project project, InvalidBookmark bookmark) {
        super(project, bookmark);
        myCachedVirtualFile = VirtualFileManager.getInstance().findFileByUrl(bookmark.getUrl());
    }

    @Override
    public @Nullable VirtualFile getVirtualFile() {
        return myCachedVirtualFile;
    }

    @Override
    @RequiredReadAction
    public Collection<AbstractTreeNode> getChildren() {
        return List.of();
    }

    @Override
    protected void update(PresentationData presentation) {
        presentation.setIcon(ImageEffects.grayed(wrapIcon(null)));
        int line = getValue().getLine() + 1;
        String url = getValue().getUrl();
        int index = url.lastIndexOf('/');
        String name = index < 0 ? url : url.substring(index + 1);
        String location = index <= 0 ? null : url.substring(0, index);
        String description = getBookmarkDescription();
        if (description == null) {
            presentation.setPresentableText(name); // configure speed search
            presentation.addText(name, SimpleTextAttributes.GRAYED_ATTRIBUTES);
        }
        else {
            presentation.setPresentableText(description + " " + name); // configure speed search
            presentation.addText(description, SimpleTextAttributes.GRAYED_ATTRIBUTES);
            presentation.addText("  " + name, SimpleTextAttributes.GRAYED_ATTRIBUTES);
        }
        if (line > 0) {
            presentation.addText(" :" + line, SimpleTextAttributes.GRAYED_ATTRIBUTES);
        }
        if (location != null) {
            presentation.addText(description == null ? "  " + location : "  (" + location + ")", SimpleTextAttributes.GRAYED_ATTRIBUTES);
        }
    }
}
