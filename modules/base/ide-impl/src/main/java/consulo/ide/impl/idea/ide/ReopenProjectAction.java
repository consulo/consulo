/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.ide.impl.idea.ide;

import consulo.application.Application;
import consulo.application.platform.PlatformTarget;
import consulo.application.platform.PlatformTargetManager;
import consulo.application.util.UserHomeFileUtil;
import consulo.localize.LocalizeValue;
import consulo.module.content.layer.ModuleExtensionProvider;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.project.ProjectOpenContext;
import consulo.project.ProjectType;
import consulo.project.RecentProjectsManager;
import consulo.project.localize.ProjectLocalize;
import consulo.project.ui.internal.WindowManagerEx;
import consulo.project.ui.wm.IdeFrame;
import consulo.project.ui.wm.IdeFrameState;
import consulo.project.ui.wm.WelcomeFrameManager;
import consulo.project.ui.wm.WindowManager;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.LegacyDumbAwareAction;
import consulo.ui.ex.action.Presentation;
import consulo.ui.ex.awt.Messages;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.awt.internal.IdeEventQueueProxy;
import consulo.ui.image.Image;
import consulo.util.io.FileUtil;
import consulo.util.lang.BitUtil;
import consulo.welcomeScreen.RecentProjectsList;
import org.jspecify.annotations.Nullable;

import java.awt.event.InputEvent;
import java.io.File;
import java.util.List;

/**
 * @author yole
 */
public class ReopenProjectAction extends LegacyDumbAwareAction implements RecentProjectsList.Action {
    private final String myProjectPath;
    private final String myProjectName;
    private List<String> myExtensions;
    private final @Nullable IdeFrameState myFrameState;
    private final boolean myOpened;
    private boolean myIsRemoved;

    private final LocalizeValue myProjectText;

    public ReopenProjectAction(String projectPath,
                               String projectName,
                               String displayName,
                               List<String> extensions,
                               @Nullable IdeFrameState frameState,
                               boolean opened) {
        myProjectPath = projectPath;
        myProjectName = projectName;
        myExtensions = extensions;
        myFrameState = frameState;
        myOpened = opened;

        Presentation presentation = getTemplatePresentation();
        String text = projectPath.equals(displayName) ? getDisplayPath() : displayName;

        myProjectText = LocalizeValue.of(text);

        presentation.setDisabledMnemonic(true);
        presentation.setText(myProjectText);
        presentation.setDescription(LocalizeValue.of(getLocation().path()));
        presentation.setIcon(getExtensionIcon());
    }

    @Override
    public void update(AnActionEvent e) {
        Presentation presentation = e.getPresentation();
        if (myOpened) {
            presentation.setEnabled(UIAccess.supportsMultipleUI());
            presentation.setText(ProjectLocalize.recentProject0OpenedActionText(myProjectText));
        }
        else {
            presentation.setEnabled(true);

            String branch = RecentProjectsManager.getInstance().getBranch(myProjectPath);
            if (branch != null && !branch.isEmpty()) {
                presentation.setText(LocalizeValue.join(myProjectText, LocalizeValue.of(" [" + branch + "]")));
            }
            else {
                presentation.setText(myProjectText);
            }
        }
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        //Force move focus to IdeFrame
        IdeEventQueueProxy.getInstance().closeAllPopups();

        Project project = e.getData(Project.KEY);

        int modifiers = e.getModifiers();
        boolean forceOpenInNewFrame = BitUtil.isSet(modifiers, InputEvent.CTRL_MASK)
            || BitUtil.isSet(modifiers, InputEvent.SHIFT_MASK)
            || ActionPlaces.WELCOME_SCREEN.equals(e.getPlace()) && (project == null || project.getType() != ProjectType.WELCOME);

        Project opened = findOpenedProject();
        if (opened != null) {
            reattach(opened);
            return;
        }

        if (!getLocation().isRemote() && !new File(myProjectPath).exists()) {
            int result = Messages.showDialog(project,
                "The path " + FileUtil.toSystemDependentName(myProjectPath) + " does not exist.\n" +
                    "If it is on a removable or network drive, please make sure that the drive is connected.",
                "Reopen Project",
                new String[]{"OK", "&Remove From List"},
                0,
                UIUtil.getErrorIcon()
            );
            if (result == 1) {
                myIsRemoved = true;
                RecentProjectsManager.getInstance().removePath(myProjectPath);
            }
            return;
        }

        ProjectOpenContext context = new ProjectOpenContext();
        if (myFrameState != null) {
            context.putUserData(IdeFrameState.KEY, myFrameState);
        } else {
            IdeFrame ideFrame = WindowManager.getInstance().getIdeFrame(project);
            if (ideFrame != null) {
                IdeFrameState frameState = ideFrame.getFrameState();
                context.putUserData(IdeFrameState.KEY, frameState);
            }
        }

        RecentProjectsManagerImpl.openRecentAsync(myProjectPath, project, forceOpenInNewFrame, UIAccess.current(), context);
    }

    private @Nullable Project findOpenedProject() {
        if (!UIAccess.supportsMultipleUI()) {
            return null;
        }

        for (Project project : ProjectManager.getInstance().getOpenProjects()) {
            if (myProjectPath.equals(RecentProjectsManagerImpl.getProjectPath(project))) {
                return project;
            }
        }

        return null;
    }

    @RequiredUIAccess
    private static void reattach(Project project) {
        WelcomeFrameManager.getInstance().closeFrame();

        WindowManagerEx.getInstanceEx().reattachFrame(project, UIAccess.current());
    }

    public boolean isOpened() {
        return myOpened;
    }

    public boolean isRemoved() {
        return myIsRemoved;
    }

    public Image getExtensionIcon() {
        List<String> extensions = getExtensions();
        Image moduleMainIcon = Image.empty(Image.DEFAULT_ICON_SIZE);
        if (!extensions.isEmpty()) {
            for (String extensionId : extensions) {
                ModuleExtensionProvider provider = ModuleExtensionProvider.findProvider(extensionId);
                if (provider != null) {
                    moduleMainIcon = provider.getIcon();
                    break;
                }
            }
        }
        return moduleMainIcon;
    }

    public List<String> getExtensions() {
        return myExtensions;
    }

    public String getProjectPath() {
        return myProjectPath;
    }

    /**
     * Where the project lives - a remote project names its platform target.
     */
    public RecentProjectLocation getLocation() {
        return RecentProjectLocation.parse(myProjectPath);
    }

    /**
     * The path as the user knows it - relative to the user home of its machine, a remote one as it is while its platform
     * is not connected.
     */
    public String getDisplayPath() {
        RecentProjectLocation location = getLocation();
        if (location.isRemote()) {
            PlatformTarget target = Application.get().getInstance(PlatformTargetManager.class).findTarget(location.platformTargetId());
            Platform platform = target == null ? null : target.getPlatform();
            String path = platform == null ? location.path() : UserHomeFileUtil.getLocationRelativeToUserHome(location.path(), false, platform);
            return RecentProjectLocation.toPresentablePath(path);
        }
        return UserHomeFileUtil.getLocationRelativeToUserHome(myProjectPath);
    }

    public String getProjectName() {
        return myProjectName;
    }

    @Override
    public String getKey() {
        return getProjectPath();
    }
}
