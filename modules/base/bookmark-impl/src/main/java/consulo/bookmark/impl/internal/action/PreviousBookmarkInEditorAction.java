// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.codeEditor.action.EditorAction;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;

@ActionImpl(id = "GotoPreviousBookmarkInEditor")
public class PreviousBookmarkInEditorAction extends EditorAction {
    public PreviousBookmarkInEditorAction() {
        super(BookmarkLocalize.actionBookmarkGotoPreviousInEditorText(), LocalizeValue.empty(), PlatformIconGroup.actionsPreviousoccurence(), new NextBookmarkInEditor(false));
    }
}
