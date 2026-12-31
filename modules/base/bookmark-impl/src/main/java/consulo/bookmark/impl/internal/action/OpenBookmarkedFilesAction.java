// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionRef;
import consulo.bookmark.Bookmark;
import consulo.bookmark.impl.internal.ui.tree.GroupNode;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.localize.LocalizeValue;
import consulo.navigation.NavigationRunner;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;

import java.util.List;

@ActionImpl(id = "OpenBookmarkGroup", shortcutFrom = @ActionRef(id = "EditSource"))
public class OpenBookmarkedFilesAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public OpenBookmarkedFilesAction() {
        super(BookmarkLocalize.actionOpenBookmarkGroupText(), LocalizeValue.empty(), PlatformIconGroup.actionsMenu_open());
    }

    @Override
    public void update(AnActionEvent e) {
        List<AbstractTreeNode<?>> nodes = BookmarkActionUtil.getNodes(e.getDataContext());
        e.getPresentation().setEnabledAndVisible(!nodes.isEmpty() && nodes.stream().allMatch(GroupNode.class::isInstance));
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        for (AbstractTreeNode<?> node : BookmarkActionUtil.getNodes(e.getDataContext())) {
            if (node instanceof GroupNode groupNode) {
                for (Bookmark bookmark : groupNode.getValue().getBookmarks()) {
                    NavigationRunner.navigate(project, bookmark, true);
                }
            }
        }
    }
}
