// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.BookmarkType;

@ActionImpl(id = "ToggleBookmark8")
public class ToggleBookmark8Action extends ToggleBookmarkTypeAction {
    public ToggleBookmark8Action() {
        super(BookmarkType.DIGIT_8);
    }
}
