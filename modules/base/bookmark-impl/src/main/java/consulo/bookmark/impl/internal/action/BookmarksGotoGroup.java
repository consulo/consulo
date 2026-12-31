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
    id = "Bookmarks.Goto",
    children = {
        @ActionRef(type = GotoBookmark1Action.class),
        @ActionRef(type = GotoBookmark2Action.class),
        @ActionRef(type = GotoBookmark3Action.class),
        @ActionRef(type = GotoBookmark4Action.class),
        @ActionRef(type = GotoBookmark5Action.class),
        @ActionRef(type = GotoBookmark6Action.class),
        @ActionRef(type = GotoBookmark7Action.class),
        @ActionRef(type = GotoBookmark8Action.class),
        @ActionRef(type = GotoBookmark9Action.class),
        @ActionRef(type = GotoBookmark0Action.class),
        @ActionRef(type = GotoBookmarkAAction.class),
        @ActionRef(type = GotoBookmarkBAction.class),
        @ActionRef(type = GotoBookmarkCAction.class),
        @ActionRef(type = GotoBookmarkDAction.class),
        @ActionRef(type = GotoBookmarkEAction.class),
        @ActionRef(type = GotoBookmarkFAction.class),
        @ActionRef(type = GotoBookmarkGAction.class),
        @ActionRef(type = GotoBookmarkHAction.class),
        @ActionRef(type = GotoBookmarkIAction.class),
        @ActionRef(type = GotoBookmarkJAction.class),
        @ActionRef(type = GotoBookmarkKAction.class),
        @ActionRef(type = GotoBookmarkLAction.class),
        @ActionRef(type = GotoBookmarkMAction.class),
        @ActionRef(type = GotoBookmarkNAction.class),
        @ActionRef(type = GotoBookmarkOAction.class),
        @ActionRef(type = GotoBookmarkPAction.class),
        @ActionRef(type = GotoBookmarkQAction.class),
        @ActionRef(type = GotoBookmarkRAction.class),
        @ActionRef(type = GotoBookmarkSAction.class),
        @ActionRef(type = GotoBookmarkTAction.class),
        @ActionRef(type = GotoBookmarkUAction.class),
        @ActionRef(type = GotoBookmarkVAction.class),
        @ActionRef(type = GotoBookmarkWAction.class),
        @ActionRef(type = GotoBookmarkXAction.class),
        @ActionRef(type = GotoBookmarkYAction.class),
        @ActionRef(type = GotoBookmarkZAction.class)
    }
)
public class BookmarksGotoGroup extends DefaultActionGroup implements DumbAware {
    public BookmarksGotoGroup() {
        super(BookmarkLocalize.groupBookmarksGotoText(), true);
    }
}
