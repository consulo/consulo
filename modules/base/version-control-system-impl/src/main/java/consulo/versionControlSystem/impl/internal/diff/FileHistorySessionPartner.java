/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.versionControlSystem.impl.internal.diff;

import consulo.application.util.BufferedListConsumer;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ui.notification.NotificationType;
import consulo.project.ui.wm.ToolWindowId;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.content.ContentFactory;
import consulo.ui.ex.content.ContentManager;
import consulo.ui.ex.content.ContentUtilEx;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.util.dataholder.Key;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.VcsException;
import consulo.versionControlSystem.history.*;
import consulo.versionControlSystem.impl.internal.history.FileHistoryPanelImpl;
import consulo.versionControlSystem.impl.internal.history.LimitHistoryCheck;
import consulo.versionControlSystem.internal.FileHistoryRefresherI;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.ui.VcsBalloonProblemNotifier;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * Shows the revisions in a tab of the version control tool window while they are loaded.
 */
public class FileHistorySessionPartner implements VcsAppendableHistorySessionPartner {
    private static final Key<FileHistoryPanelImpl> PANEL_KEY = Key.create("FileHistorySessionPartner.panel");

    private final AbstractVcs myVcs;
    private final VcsHistoryProvider myVcsHistoryProvider;
    private final FilePath myPath;
    private final @Nullable VcsRevisionNumber myStartingRevisionNumber;
    private final LimitHistoryCheck myLimitHistoryCheck;
    private final FileHistoryRefresherI myRefresherI;
    private final BufferedListConsumer<VcsFileRevision> myBuffer;

    // only for the ui thread
    private @Nullable FileHistoryPanelImpl myFileHistoryPanel;
    private volatile @Nullable VcsAbstractHistorySession mySession;

    public FileHistorySessionPartner(
        VcsHistoryProvider vcsHistoryProvider,
        FilePath path,
        @Nullable VcsRevisionNumber startingRevisionNumber,
        AbstractVcs vcs,
        FileHistoryRefresherI refresherI
    ) {
        myVcsHistoryProvider = vcsHistoryProvider;
        myPath = path;
        myStartingRevisionNumber = startingRevisionNumber;
        myLimitHistoryCheck = new LimitHistoryCheck(vcs.getProject(), path.getPath());
        myVcs = vcs;
        myRefresherI = refresherI;
        Consumer<List<VcsFileRevision>> sessionRefresher = vcsFileRevisions -> {
            VcsAbstractHistorySession session = mySession;
            if (session != null) {
                // TODO: Logic should be revised to just append some revisions to history panel instead of creating and showing new history session
                session.getRevisionList().addAll(vcsFileRevisions);
                VcsHistorySession copy = session.copyWithCachedRevision();
                giveToUI(() -> showSession(copy));
            }
        };
        myBuffer = new BufferedListConsumer<>(5, sessionRefresher, 1000) {
            @Override
            protected void invokeConsumer(Runnable consumerRunnable) {
                // Do not invoke in arbitrary background thread as due to parallel execution this could lead to cases when invokeLater() (from
                // sessionRefresher) is scheduled at first for history session with (as an example) 10 revisions (new buffered list) and then with
                // 5 revisions (previous buffered list). And so incorrect UI is shown to the user.
                consumerRunnable.run();
            }
        };
    }

    @RequiredUIAccess
    public static @Nullable FileHistoryRefresherI findExistingHistoryRefresher(
        Project project,
        FilePath path,
        @Nullable VcsRevisionNumber startingRevisionNumber
    ) {
        for (Content content : getToolWindow(project).getContentManager().getContents()) {
            FileHistoryPanelImpl panel = content.getUserData(PANEL_KEY);
            if (panel != null && FileHistoryPanelImpl.sameHistories(panel, path, startingRevisionNumber)) {
                return panel.getRefresher();
            }
        }
        return null;
    }

    /**
     * What is given is run in the same order.
     */
    private void giveToUI(@RequiredUIAccess Runnable runnable) {
        Project project = myVcs.getProject();
        project.getUIAccess().give(() -> {
            if (!project.isDisposed()) {
                runnable.run();
            }
        });
    }

    @Override
    public void acceptRevision(VcsFileRevision revision) {
        myLimitHistoryCheck.checkNumber();
        myBuffer.consumeOne(revision);
    }

    @Override
    public void reportCreatedEmptySession(VcsAbstractHistorySession session) {
        VcsAbstractHistorySession oldSession = mySession;
        if (oldSession != null && session != null && oldSession.getRevisionList().equals(session.getRevisionList())) {
            return;
        }
        mySession = session;
        if (session != null) {
            session.shouldBeRefreshed();  // to init current revision!
            VcsHistorySession copy = session.copyWithCachedRevision();
            giveToUI(() -> showSession(copy));
        }
    }

    @RequiredUIAccess
    private void showSession(VcsHistorySession session) {
        FileHistoryPanelImpl panel = myFileHistoryPanel;
        if (panel == null) {
            panel = new FileHistoryPanelImpl(
                myVcs,
                myPath,
                myStartingRevisionNumber,
                session,
                myVcsHistoryProvider,
                myRefresherI,
                false
            );
            myFileHistoryPanel = panel;
            addContent(panel);
        }
        else if (!session.getRevisionList().isEmpty()) {
            panel.setHistorySession(session);
        }
    }

    private static ToolWindow getToolWindow(Project project) {
        ToolWindow toolWindow = ToolWindowManager.getInstance(project).getToolWindow(ToolWindowId.VCS);
        assert toolWindow != null : "VCS ToolWindow should be available at this point.";
        return toolWindow;
    }

    @Override
    public void reportException(VcsException exception) {
        VcsBalloonProblemNotifier.showOverVersionControlView(
            myVcs.getProject(),
            VcsLocalize.messageTitleCouldNotLoadFileHistory().get() + ": " + exception.getMessage(),
            NotificationType.ERROR
        );
    }

    @Override
    @RequiredUIAccess
    public void beforeRefresh() {
        myLimitHistoryCheck.reset();
        FileHistoryPanelImpl panel = myFileHistoryPanel;
        if (panel != null && myRefresherI.isFirstTime()) {
            selectContent(panel);
        }
    }

    @RequiredUIAccess
    private void addContent(FileHistoryPanelImpl panel) {
        LocalizeValue groupName = VcsLocalize.fileHistoryTabName();
        Content content = ContentFactory.getInstance()
            .createUIContent(panel.getUIComponent(), ContentUtilEx.getFullName(groupName.get(), getTabName()), true);
        content.putUserData(PANEL_KEY, panel);
        content.setDisposer(panel);
        content.setUIPreferredFocusedComponent(panel::getPreferredFocusedComponent);
        content.setCloseable(true);
        getToolWindow(myVcs.getProject()).getContentManager().addContent(content);
        selectContent(panel);
    }

    @RequiredUIAccess
    private void selectContent(FileHistoryPanelImpl panel) {
        ToolWindow toolWindow = getToolWindow(myVcs.getProject());
        ContentManager manager = toolWindow.getContentManager();
        for (Content content : manager.getContents()) {
            if (content.getUserData(PANEL_KEY) == panel) {
                manager.setSelectedContent(content, true);
            }
        }
        toolWindow.activate(null);
    }

    private String getTabName() {
        VcsRevisionNumber number = myStartingRevisionNumber;
        if (number == null) {
            return myPath.getName();
        }
        String revision = number instanceof ShortVcsRevisionNumber shortNumber ? shortNumber.toShortString() : number.asString();
        return myPath.getName() + " (" + revision + ")";
    }

    @Override
    public void finished() {
        myBuffer.flush();
        giveToUI(() -> {
            FileHistoryPanelImpl panel = myFileHistoryPanel;
            if (panel != null) {
                panel.finishRefresh();
            }
        });
    }

    @Override
    public void forceRefresh() {
        giveToUI(() -> {
            FileHistoryPanelImpl panel = myFileHistoryPanel;
            if (panel != null) {
                panel.scheduleRefresh(false);
            }
        });
    }
}
