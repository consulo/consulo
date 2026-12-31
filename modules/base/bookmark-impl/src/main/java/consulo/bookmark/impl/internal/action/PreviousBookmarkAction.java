// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.platform.base.icon.PlatformIconGroup;

@ActionImpl(id = "GotoPreviousBookmark")
public class PreviousBookmarkAction extends IterateBookmarksAction {
    public PreviousBookmarkAction() {
        super(
            BookmarkLocalize.actionBookmarkGotoPreviousText(),
            BookmarkLocalize.actionBookmarkGotoPreviousDescription(),
            PlatformIconGroup.actionsPreviousoccurence(),
            false
        );
    }
}
