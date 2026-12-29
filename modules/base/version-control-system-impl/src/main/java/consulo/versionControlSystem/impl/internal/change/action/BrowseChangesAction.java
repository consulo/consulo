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
package consulo.versionControlSystem.impl.internal.change.action;

import consulo.annotation.component.ActionImpl;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageButtonRole;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.LegacyDumbAwareAction;
import consulo.util.lang.ThreeState;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.AbstractVcsHelper;
import consulo.versionControlSystem.CommittedChangesProvider;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.ProjectLevelVcsManager;
import consulo.versionControlSystem.action.VcsContextFactory;
import consulo.versionControlSystem.impl.internal.change.commited.CommittedChangesFilterDialogDescriptor;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.versionBrowser.ChangeBrowserSettings;
import consulo.versionControlSystem.versionBrowser.ChangesBrowserSettingsEditor;
import consulo.virtualFileSystem.VirtualFile;

import java.util.concurrent.CompletableFuture;

/**
 * @author yole
 */
@ActionImpl(id = "ChangesView.Browse")
public class BrowseChangesAction extends LegacyDumbAwareAction {
    private static final int RECENT_CHANGES_COUNT = 50;

    public BrowseChangesAction() {
        super(ActionLocalize.actionChangesviewBrowseText(), ActionLocalize.actionChangesviewBrowseDescription());
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        VirtualFile vFile = e.getRequiredData(VirtualFile.KEY);
        AbstractVcs vcs = ProjectLevelVcsManager.getInstance(project).getVcsFor(vFile);
        assert vcs != null;
        CommittedChangesProvider provider = vcs.getCommittedChangesProvider();
        assert provider != null;
        //noinspection unchecked
        ChangesBrowserSettingsEditor<ChangeBrowserSettings> editor = provider.createFilterUI(true);
        UIAccess uiAccess = UIAccess.current();
        CommittedChangesFilterDialogDescriptor.showAsync(project, editor, provider.createDefaultSettings())
            // the question is asked when the dialog is gone, not above it
            .whenCompleteAsync(
                (settings, error) -> {
                    if (error == null) {
                        askAndShowChanges(project, vcs, vFile, settings, uiAccess);
                    }
                },
                uiAccess
            );
    }

    @RequiredUIAccess
    private static void askAndShowChanges(
        Project project,
        AbstractVcs vcs,
        VirtualFile file,
        ChangeBrowserSettings settings,
        UIAccess uiAccess
    ) {
        if (settings.isAnyFilterSpecified()) {
            showChanges(project, vcs, file, settings, 0);
            return;
        }

        askHowManyToShow(project).whenCompleteAsync(
            (recentOnly, error) -> {
                if (error == null && recentOnly != ThreeState.UNSURE) {
                    showChanges(project, vcs, file, settings, recentOnly == ThreeState.YES ? RECENT_CHANGES_COUNT : 0);
                }
            },
            uiAccess
        );
    }

    /**
     * @return yes for the recent changes only, no for all of them
     */
    @RequiredUIAccess
    private static CompletableFuture<ThreeState> askHowManyToShow(Project project) {
        return MessageBoxBuilder.<ThreeState>create()
            .asQuestion()
            .title(VcsLocalize.browseChangesTitle())
            .text(VcsLocalize.browseChangesNoFilterPrompt())
            .button(MessageButtonRole.YES, VcsLocalize.browseChangesShowRecentButton(), ThreeState.YES)
            .asDefaultButton()
            .button(MessageButtonRole.NO, VcsLocalize.browseChangesShowAllButton(), ThreeState.NO)
            .button(MessageButtonRole.CANCEL, ThreeState.UNSURE)
            .asExitButton()
            .showAsync(project);
    }

    @RequiredUIAccess
    private static void showChanges(Project project, AbstractVcs vcs, VirtualFile file, ChangeBrowserSettings settings, int maxCount) {
        AbstractVcsHelper.getInstance(project).openCommittedChangesTab(vcs, file, settings, maxCount, LocalizeValue.empty());
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabled(isActionEnabled(e));
    }

    private static boolean isActionEnabled(AnActionEvent e) {
        Project project = e.getData(Project.KEY);
        VirtualFile vFile = e.getData(VirtualFile.KEY);
        if (project == null || vFile == null) {
            return false;
        }
        AbstractVcs vcs = ProjectLevelVcsManager.getInstance(project).getVcsFor(vFile);
        if (vcs == null || vcs.getCommittedChangesProvider() == null || !vcs.allowsRemoteCalls(vFile)) {
            return false;
        }
        FilePath filePath = VcsContextFactory.SERVICE.getInstance().createFilePathOn(vFile);
        return AbstractVcs.fileInVcsByFileStatus(project, filePath);
    }
}
