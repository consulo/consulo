// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.dumb.DumbAware;
import consulo.bookmark.icon.BookmarkIconGroup;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ProjectType;
import consulo.project.ui.wm.ToolWindowFactory;
import consulo.project.ui.wm.ToolWindowId;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.project.ui.wm.ToolWindowManagerListener;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.content.ContentFactory;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.ex.toolWindow.ToolWindowAnchor;
import consulo.ui.image.Image;

import java.util.Objects;

@ExtensionImpl
public class BookmarksViewFactory implements ToolWindowFactory, DumbAware {
    @Override
    public boolean shouldBeAvailable(Project project) {
        return project.getType() != ProjectType.WELCOME;
    }

    @Override
    public String getId() {
        return ToolWindowId.BOOKMARKS;
    }

    @Override
    @RequiredUIAccess
    public void createToolWindowContent(Project project, ToolWindow toolWindow) {
        BookmarksView view = new BookmarksView(project, false);
        view.setVertical(!toolWindow.getAnchor().isHorizontal());

        Content content = ContentFactory.getInstance().createUIContent(view.getUIComponent(), null, false);
        content.setDisposer(view);
        content.setCloseable(false);
        content.putUserData(BookmarksView.BOOKMARKS_VIEW, view);
        content.setUIPreferredFocusableComponent(view.getTree());
        toolWindow.getContentManager().addContent(content);
        toolWindow.getContentManager().addUiDataProvider(view);

        project.getMessageBus().connect(view).subscribe(ToolWindowManagerListener.class, new ToolWindowManagerListener() {
            @Override
            @RequiredUIAccess
            public void stateChanged(ToolWindowManager toolWindowManager) {
                // the window has no place before it is registered, and after it is unregistered
                if (toolWindowManager.getToolWindow(ToolWindowId.BOOKMARKS) != null) {
                    view.setVertical(!toolWindow.getAnchor().isHorizontal());
                }
            }
        });

        ActionManager actionManager = ActionManager.getInstance();
        toolWindow.setTitleActions(Objects.requireNonNull(actionManager.getAction("Bookmarks.ToolWindow.TitleActions")));
        toolWindow.setAdditionalGearActions((ActionGroup) actionManager.getAction("Bookmarks.ToolWindow.GearActions"));
    }

    @Override
    public boolean isSecondary() {
        return true;
    }

    @Override
    public ToolWindowAnchor getAnchor() {
        return ToolWindowAnchor.LEFT;
    }

    @Override
    public Image getIcon() {
        return BookmarkIconGroup.toolwindowBookmarks();
    }

    @Override
    public LocalizeValue getDisplayName() {
        return BookmarkLocalize.toolwindowBookmarksDisplayName();
    }
}
