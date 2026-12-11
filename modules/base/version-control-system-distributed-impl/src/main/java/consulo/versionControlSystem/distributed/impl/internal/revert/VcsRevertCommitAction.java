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
package consulo.versionControlSystem.distributed.impl.internal.revert;

import consulo.annotation.component.ActionImpl;
import consulo.application.progress.ProgressBuilderFactory;
import consulo.application.progress.ProgressIndicator;
import consulo.document.FileDocumentManager;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.Presentation;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.versionControlSystem.distributed.VcsCommitReverter;
import consulo.versionControlSystem.distributed.localize.DistributedVcsLocalize;
import consulo.versionControlSystem.log.TimedVcsCommit;
import consulo.versionControlSystem.log.VcsLogCommitSelection;
import consulo.versionControlSystem.log.VcsShortCommitDetails;
import consulo.versionControlSystem.log.util.VcsLogUtil;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Reverts the commits selected in the log with the {@link VcsCommitReverter} of their roots.
 *
 * @author VISTALL
 * @since 2026-12-11
 */
@ActionImpl(id = "Vcs.RevertCommit")
public class VcsRevertCommitAction extends DumbAwareAction implements AnActionWithAsyncUpdate {
    private final ProgressBuilderFactory myProgressBuilderFactory;

    @Inject
    public VcsRevertCommitAction(ProgressBuilderFactory progressBuilderFactory) {
        super(DistributedVcsLocalize.actionRevertCommit(1));
        myProgressBuilderFactory = progressBuilderFactory;
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent e) {
        return Coroutine.first(CodeExecution.run(ignored -> update(e)));
    }

    private static void update(AnActionEvent e) {
        Presentation presentation = e.getPresentation();
        Project project = e.getData(Project.KEY);
        VcsLogCommitSelection selection = e.getData(VcsLogCommitSelection.KEY);
        if (project == null || selection == null) {
            presentation.setEnabledAndVisible(false);
            return;
        }

        List<VcsShortCommitDetails> commits = VcsLogUtil.collectFirstPack(selection.getCachedMetadata(), VcsLogUtil.MAX_SELECTED_COMMITS);

        presentation.setText(DistributedVcsLocalize.actionRevertCommit(commits.size()));

        if (commits.isEmpty()) {
            presentation.setEnabledAndVisible(false);
            return;
        }

        // commits from mixed roots, or from roots no reverter supports
        if (findReverter(project, commits) == null) {
            presentation.setEnabledAndVisible(false);
            return;
        }

        // reverting merge commit is not allowed
        if (hasMergeCommit(commits)) {
            presentation.setVisible(true);
            presentation.setEnabled(false);
            presentation.setDescription(DistributedVcsLocalize.actionRevertCommitDescriptionCantRevertMergeCommit());
            return;
        }

        presentation.setEnabledAndVisible(true);
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getData(Project.KEY);
        VcsLogCommitSelection selection = e.getData(VcsLogCommitSelection.KEY);
        if (project == null || selection == null) {
            return;
        }

        selection.requestFullDetails(commits -> {
            VcsCommitReverter reverter = findReverter(project, commits);
            if (reverter == null) {
                return;
            }
            if (hasMergeCommit(commits)) {
                return;
            }

            FileDocumentManager.getInstance().saveAllDocuments();

            myProgressBuilderFactory.newProgressBuilder(project, DistributedVcsLocalize.progressTitleRevertingNCommits(commits.size()))
                .cancelable()
                .execute(project.getUIAccess(), () -> Coroutine.first(CodeExecution.run(c -> reverter.revert(commits, ProgressIndicator.from(c)))));
        });
    }

    private static @Nullable VcsCommitReverter findReverter(Project project, List<? extends VcsShortCommitDetails> commits) {
        Set<VirtualFile> roots = commits.stream().map(VcsShortCommitDetails::getRoot).collect(Collectors.toSet());
        return project.getExtensionPoint(VcsCommitReverter.class).findFirstSafe(reverter -> reverter.canHandleForRoots(roots));
    }

    private static boolean hasMergeCommit(List<? extends TimedVcsCommit> commits) {
        return commits.stream().anyMatch(commit -> commit.getParents().size() > 1);
    }
}
