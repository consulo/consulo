// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.impl.internal.BookmarksViewStateComponent;
import consulo.bookmark.impl.internal.state.BookmarksViewState;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareToggleAction;

@ActionImpl(id = "BookmarksView.AutoscrollToSource")
public class AutoscrollToSourceToggleAction extends DumbAwareToggleAction {
    public AutoscrollToSourceToggleAction() {
        super(BookmarkLocalize.actionAutoscrollToSourceText(), LocalizeValue.empty(), PlatformIconGroup.generalAutoscrolltosource());
    }

    @Override
    public void update(AnActionEvent e) {
        super.update(e);
        BookmarksView view = BookmarkActionUtil.getView(e);
        e.getPresentation().setEnabledAndVisible(view != null);
    }

    @Override
    public boolean isSelected(AnActionEvent e) {
        Project project = e.getData(Project.KEY);
        return project != null && BookmarksViewStateComponent.getState(project).autoscrollToSource;
    }

    @Override
    @RequiredUIAccess
    public void setSelected(AnActionEvent e, boolean state) {
        BookmarksView view = e.getRequiredData(BookmarksView.BOOKMARKS_VIEW);
        BookmarksViewState viewState = BookmarksViewStateComponent.getState(view.getProject());
        view.changeState(() -> viewState.autoscrollToSource = state);
    }
}
