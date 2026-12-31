// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.BookmarkType;

@ActionImpl(id = "ToggleBookmarkK")
public class ToggleBookmarkKAction extends ToggleBookmarkTypeAction {
    public ToggleBookmarkKAction() {
        super(BookmarkType.LETTER_K);
    }
}
