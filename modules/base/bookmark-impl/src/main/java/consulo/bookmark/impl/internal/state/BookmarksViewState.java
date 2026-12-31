// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.state;

import com.dslplatform.json.CompiledJson;

@CompiledJson
public class BookmarksViewState {
    public int proportionPopup = 30;
    public int proportionView = 50;

    public boolean groupLineBookmarks = true;
    public boolean rewriteBookmarkType;
    public boolean askBeforeDeletingLists = true;
    public boolean autoscrollFromSource;
    public boolean autoscrollToSource;
    public boolean showPreview;
}
