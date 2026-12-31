/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionRef;
import consulo.application.dumb.DumbAware;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.ui.ex.action.DefaultActionGroup;

@ActionImpl(
    id = "Bookmarks.Toggle",
    children = {
        @ActionRef(type = ToggleBookmark1Action.class),
        @ActionRef(type = ToggleBookmark2Action.class),
        @ActionRef(type = ToggleBookmark3Action.class),
        @ActionRef(type = ToggleBookmark4Action.class),
        @ActionRef(type = ToggleBookmark5Action.class),
        @ActionRef(type = ToggleBookmark6Action.class),
        @ActionRef(type = ToggleBookmark7Action.class),
        @ActionRef(type = ToggleBookmark8Action.class),
        @ActionRef(type = ToggleBookmark9Action.class),
        @ActionRef(type = ToggleBookmark0Action.class),
        @ActionRef(type = ToggleBookmarkAAction.class),
        @ActionRef(type = ToggleBookmarkBAction.class),
        @ActionRef(type = ToggleBookmarkCAction.class),
        @ActionRef(type = ToggleBookmarkDAction.class),
        @ActionRef(type = ToggleBookmarkEAction.class),
        @ActionRef(type = ToggleBookmarkFAction.class),
        @ActionRef(type = ToggleBookmarkGAction.class),
        @ActionRef(type = ToggleBookmarkHAction.class),
        @ActionRef(type = ToggleBookmarkIAction.class),
        @ActionRef(type = ToggleBookmarkJAction.class),
        @ActionRef(type = ToggleBookmarkKAction.class),
        @ActionRef(type = ToggleBookmarkLAction.class),
        @ActionRef(type = ToggleBookmarkMAction.class),
        @ActionRef(type = ToggleBookmarkNAction.class),
        @ActionRef(type = ToggleBookmarkOAction.class),
        @ActionRef(type = ToggleBookmarkPAction.class),
        @ActionRef(type = ToggleBookmarkQAction.class),
        @ActionRef(type = ToggleBookmarkRAction.class),
        @ActionRef(type = ToggleBookmarkSAction.class),
        @ActionRef(type = ToggleBookmarkTAction.class),
        @ActionRef(type = ToggleBookmarkUAction.class),
        @ActionRef(type = ToggleBookmarkVAction.class),
        @ActionRef(type = ToggleBookmarkWAction.class),
        @ActionRef(type = ToggleBookmarkXAction.class),
        @ActionRef(type = ToggleBookmarkYAction.class),
        @ActionRef(type = ToggleBookmarkZAction.class)
    }
)
public class BookmarksToggleGroup extends DefaultActionGroup implements DumbAware {
    public BookmarksToggleGroup() {
        super(BookmarkLocalize.groupBookmarksToggleText(), true);
    }
}
