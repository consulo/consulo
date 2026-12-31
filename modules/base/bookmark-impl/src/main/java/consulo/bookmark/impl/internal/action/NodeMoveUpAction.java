// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionRef;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.platform.base.icon.PlatformIconGroup;

@ActionImpl(id = "BookmarksView.MoveUp", shortcutFrom = @ActionRef(id = "PreviousOccurence"))
public class NodeMoveUpAction extends NodeMoveAction {
    public NodeMoveUpAction() {
        super(BookmarkLocalize.actionBookmarkMoveUpText(), PlatformIconGroup.actionsMoveup(), false);
    }
}
