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
package consulo.welcomeScreen.impl.internal;

import consulo.application.localize.ApplicationLocalize;
import consulo.application.platform.PlatformTarget;
import consulo.application.platform.PlatformTargetManager;
import consulo.application.util.UserHomeFileUtil;
import consulo.ide.impl.idea.ide.PopupProjectGroupActionGroup;
import consulo.ide.impl.idea.ide.ReopenProjectAction;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.ProjectGroup;
import consulo.project.RecentProjectsManager;
import consulo.project.internal.RecentProjectsChecker;
import consulo.project.localize.ProjectLocalize;
import consulo.ui.Component;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.Label;
import consulo.ui.Length;
import consulo.ui.RenderItem;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ComponentEvent;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.style.ComponentColors;
import consulo.ui.style.StandardColors;
import consulo.welcomeScreen.RecentProjectsList;

import java.util.Objects;
import java.util.function.BiConsumer;

/**
 * A recent project as {@code [icon] name [branch]} over its path, with a menu handle on the right. Shared by every
 * welcome screen so a row looks the same wherever the list is shown.
 *
 * @author VISTALL
 * @since 2026-08-23
 */
public class RecentProjectItemRenderer implements ComponentItemRenderer<RecentProjectsList.Action> {
    private static final Space GAP = Space.LARGE;
    private static final Space GROUP_INDENT = Space.XX_LARGE;
    private static final Space VERTICAL_GAP = Space.SMALL;

    public static final Length ROW_HEIGHT = Length.ofFont(2.5f).plusPixel(8);

    private final RecentProjectsManager myRecentProjectsManager;
    private final RecentProjectsChecker myRecentProjectsChecker;
    private final PlatformTargetManager myPlatformTargetManager;
    private final BiConsumer<RecentProjectsList.Action, ComponentEvent<Component>> myActivateHandler;
    private final BiConsumer<RecentProjectsList.Action, ComponentEvent<Component>> myMenuHandler;

    public RecentProjectItemRenderer(
        RecentProjectsManager recentProjectsManager,
        RecentProjectsChecker recentProjectsChecker,
        PlatformTargetManager platformTargetManager,
        @RequiredUIAccess BiConsumer<RecentProjectsList.Action, ComponentEvent<Component>> activateHandler,
        @RequiredUIAccess BiConsumer<RecentProjectsList.Action, ComponentEvent<Component>> menuHandler
    ) {
        myRecentProjectsManager = recentProjectsManager;
        myRecentProjectsChecker = recentProjectsChecker;
        myPlatformTargetManager = platformTargetManager;
        myActivateHandler = activateHandler;
        myMenuHandler = menuHandler;
    }

    @Override
    @RequiredUIAccess
    public Component render(RenderItem<RecentProjectsList.Action> item) {
        item.allowMouseEvents();

        RecentProjectsList.Action value = Objects.requireNonNull(item.getValue());

        DockLayout row = DockLayout.create();
        row.addClickListener(event -> myActivateHandler.accept(value, event));
        row.addContextMenuListener(event -> myMenuHandler.accept(value, event));
        row.right(createMenuHandle(value));
        row.paddingBuilder().verticalSet(VERTICAL_GAP).rightSet(GAP).apply();

        if (value instanceof PopupProjectGroupActionGroup groupAction) {
            ProjectGroup group = groupAction.getGroup();

            Label name = Label.create(LocalizeValue.of(group.getName()));
            name.setImage(group.isExpanded() ? PlatformIconGroup.nodesFolderopened() : PlatformIconGroup.nodesFolder());
            row.center(name);
            row.paddingBuilder().leftSet(GAP).apply();
            return row;
        }

        ReopenProjectAction action = (ReopenProjectAction) value;

        Label icon = Label.create();
        icon.setImage(action.getExtensionIcon());
        icon.paddingBuilder().rightSet(GAP).apply();
        row.left(icon);

        row.center(VerticalLayout.create().add(createTitle(action)).add(createPath(action)));
        row.setAccessibleName(LocalizeValue.of(action.getProjectName() + " - " + action.getLocation().path()));

        row.paddingBuilder().leftSet(isInsideGroup(action) ? GROUP_INDENT : GAP).apply();

        return row;
    }

    @RequiredUIAccess
    private Component createMenuHandle(RecentProjectsList.Action value) {
        Label menu = Label.create();
        menu.setImage(PlatformIconGroup.actionsMorevertical());
        menu.setToolTipText(ProjectLocalize.recentProjectRemoveFromListTooltip());
        menu.addClickListener(event -> myMenuHandler.accept(value, event));
        return menu;
    }

    @RequiredUIAccess
    private Component createTitle(ReopenProjectAction action) {
        HorizontalLayout title = HorizontalLayout.create();
        title.add(Label.create(action.isOpened()
            ? ProjectLocalize.recentProject0OpenedActionText(LocalizeValue.of(action.getProjectName()))
            : LocalizeValue.of(action.getProjectName())));

        String branch = myRecentProjectsChecker.getBranch(action.getProjectPath());
        if (branch != null && !branch.isEmpty()) {
            Label branchLabel = Label.create(LocalizeValue.of(branch));
            branchLabel.setImage(PlatformIconGroup.vcsBranch());
            branchLabel.setForegroundColor(ComponentColors.DISABLED_TEXT);
            branchLabel.paddingBuilder().leftSet(GAP).apply();
            title.add(branchLabel);
        }

        String platformTargetId = action.getLocation().platformTargetId();
        if (platformTargetId != null) {
            title.add(createPlatformTarget(platformTargetId));
        }

        return title;
    }

    /**
     * The agent a remote project lives on - whether it is connected right now, and its name.
     */
    @RequiredUIAccess
    private Component createPlatformTarget(String platformTargetId) {
        PlatformTarget target = myPlatformTargetManager.findTarget(platformTargetId);
        boolean connected = target != null && target.getPlatform() != null;

        Label label = Label.create(target == null
            ? ApplicationLocalize.platformTargetMissing(platformTargetId)
            : target.getDisplayName());
        label.setImage(connected ? PlatformIconGroup.generalInspectionsok() : PlatformIconGroup.generalError());
        label.setForegroundColor(ComponentColors.DISABLED_TEXT);
        label.paddingBuilder().leftSet(GAP).apply();
        return label;
    }

    @RequiredUIAccess
    private Component createPath(ReopenProjectAction action) {
        String projectPath = action.getProjectPath();

        // a remote path is relative to the user home of its machine
        String displayPath = action.getLocation().isRemote()
            ? action.getDisplayPath()
            : UserHomeFileUtil.getLocationRelativeToUserHome(projectPath, false);
        Label path = Label.create(LocalizeValue.of(displayPath));
        path.setForegroundColor(myRecentProjectsChecker.isValid(projectPath) ? ComponentColors.DISABLED_TEXT : StandardColors.RED);
        return path;
    }


    private boolean isInsideGroup(ReopenProjectAction action) {
        for (ProjectGroup group : myRecentProjectsManager.getGroups()) {
            if (group.getProjects().contains(action.getProjectPath())) {
                return true;
            }
        }
        return false;
    }
}
