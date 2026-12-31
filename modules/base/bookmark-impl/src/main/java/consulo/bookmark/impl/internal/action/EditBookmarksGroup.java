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
import consulo.annotation.component.ActionParentRef;
import consulo.annotation.component.ActionRef;
import consulo.annotation.component.ActionRefAnchor;
import consulo.application.dumb.DumbAware;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.ui.ex.action.AnSeparator;
import consulo.ui.ex.action.DefaultActionGroup;

@ActionImpl(
    id = "EditBookmarksGroup",
    children = {
        @ActionRef(type = BookmarkContextMenu.class),
        @ActionRef(type = AnSeparator.class),
        @ActionRef(type = PreviousBookmarkAction.class),
        @ActionRef(type = NextBookmarkAction.class),
        @ActionRef(type = AnSeparator.class),
        @ActionRef(type = ShowLineBookmarksAction.class),
        @ActionRef(type = ShowTypeBookmarksAction.class),
        @ActionRef(type = AnSeparator.class)
    },
    parents = @ActionParentRef(
        value = @ActionRef(id = "EditMenu"),
        anchor = ActionRefAnchor.AFTER,
        relatedToAction = @ActionRef(id = "Macros")
    )
)
public class EditBookmarksGroup extends DefaultActionGroup implements DumbAware {
    public EditBookmarksGroup() {
        super(BookmarkLocalize.toolwindowBookmarksDisplayName(), true);
    }
}
