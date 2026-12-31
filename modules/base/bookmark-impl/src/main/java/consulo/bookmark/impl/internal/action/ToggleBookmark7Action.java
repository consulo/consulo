// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.BookmarkType;

@ActionImpl(id = "ToggleBookmark7")
public class ToggleBookmark7Action extends ToggleBookmarkTypeAction {
    public ToggleBookmark7Action() {
        super(BookmarkType.DIGIT_7);
    }
}
