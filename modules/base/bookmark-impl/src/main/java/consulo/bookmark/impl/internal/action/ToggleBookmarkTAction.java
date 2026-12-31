// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.BookmarkType;

@ActionImpl(id = "ToggleBookmarkT")
public class ToggleBookmarkTAction extends ToggleBookmarkTypeAction {
    public ToggleBookmarkTAction() {
        super(BookmarkType.LETTER_T);
    }
}
