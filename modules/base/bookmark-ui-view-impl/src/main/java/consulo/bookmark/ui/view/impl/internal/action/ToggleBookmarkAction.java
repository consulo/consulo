/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.bookmark.ui.view.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionParentRef;
import consulo.annotation.component.ActionRef;
import consulo.annotation.component.ActionRefAnchor;
import consulo.bookmark.BookmarkManager;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.codeEditor.Editor;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.LegacyDumbAwareAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;

// on the default touch bar while Cmd is held, as in intellij.platform.bookmarks.xml
@ActionImpl(
    id = "ToggleBookmark",
    parents = @ActionParentRef(value = @ActionRef(id = "TouchBarDefault_cmd"), anchor = ActionRefAnchor.LAST)
)
public class ToggleBookmarkAction extends LegacyDumbAwareAction {
    @Inject
    public ToggleBookmarkAction() {
        super(BookmarkLocalize.actionBookmarkToggleText(), BookmarkLocalize.actionBookmarkToggleDescription());
    }

    protected ToggleBookmarkAction(LocalizeValue text, LocalizeValue description) {
        super(text, description);
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        BookmarkInContextInfo info = new BookmarkInContextInfo(e.getDataContext(), project).invoke();
        if (info.getFile() == null) {
            return;
        }

        if (info.getBookmarkAtPlace() != null) {
            BookmarkManager.getInstance(project).removeBookmark(info.getBookmarkAtPlace());
        }
        else {
            BookmarkManager.getInstance(project).addTextBookmark(info.getFile(), info.getLine(), "");
        }
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabled(e.hasData(Project.KEY) && (e.hasData(Editor.KEY) || e.hasData(VirtualFile.KEY)));
    }
}
