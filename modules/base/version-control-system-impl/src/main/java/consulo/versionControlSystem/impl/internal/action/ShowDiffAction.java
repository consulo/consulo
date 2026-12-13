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
package consulo.versionControlSystem.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.diff.DiffDataKeys;
import consulo.diff.DiffManager;
import consulo.diff.DiffPreview;
import consulo.diff.DiffUserDataKeys;
import consulo.diff.chain.DiffRequestChain;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.*;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.Lists;
import consulo.util.dataholder.Key;
import consulo.versionControlSystem.VcsDataKeys;
import consulo.versionControlSystem.change.*;
import consulo.versionControlSystem.change.diff.ChangeDiffRequestProducer;
import consulo.versionControlSystem.impl.internal.change.FakeRevision;
import consulo.versionControlSystem.impl.internal.diff.ChangeDiffRequestChain;
import consulo.versionControlSystem.internal.ChangeListManagerEx;
import consulo.versionControlSystem.internal.ShowDiffContext;
import consulo.versionControlSystem.localize.VcsLocalize;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

@ActionImpl(id = "ChangesView.Diff")
public class ShowDiffAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public ShowDiffAction() {
        super(
            VcsLocalize.actionChangesViewDiffText(),
            VcsLocalize.actionChangesViewDiffDescription(),
            PlatformIconGroup.actionsDiff()
        );
    }

    @Override
    @RequiredUIAccess
    public void update(AnActionEvent e) {
        DiffPreview diffPreview = e.getData(DiffDataKeys.EDITOR_TAB_DIFF_PREVIEW);
        if (e.getData(Project.KEY) != null && diffPreview != null) {
            e.getPresentation().setDescription(LocalizeValue.join(
                " ",
                getTemplatePresentation().getDescription(),
                VcsLocalize.actionDiffShowDiffPreviewDescription()
            ));
            diffPreview.updateDiffAction(e);
            return;
        }

        Change[] changes = e.getData(VcsDataKeys.CHANGES);
        Project project = e.getData(Project.KEY);
        if (ActionPlaces.MAIN_MENU.equals(e.getPlace())) {
            e.getPresentation().setEnabled(project != null && changes != null && changes.length > 0);
        }
        else {
            e.getPresentation().setEnabled(project != null && canShowDiff(project, changes));
        }
    }

    public static boolean canShowDiff(@Nullable Project project, @Nullable Change[] changes) {
        return changes != null && canShowDiff(project, Arrays.asList(changes));
    }

    public static boolean canShowDiff(@Nullable Project project, @Nullable List<Change> changes) {
        if (changes == null || changes.size() == 0) {
            return false;
        }
        for (Change change : changes) {
            if (ChangeDiffRequestProducer.canCreate(project, change)) {
                return true;
            }
        }
        return false;
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        DiffPreview diffPreview = e.getData(DiffDataKeys.EDITOR_TAB_DIFF_PREVIEW);
        if (e.getData(Project.KEY) != null && diffPreview != null) {
            diffPreview.performDiffAction();
            return;
        }

        Project project = e.getData(Project.KEY);
        Change[] changes = e.getData(VcsDataKeys.CHANGES);
        if (project == null || !canShowDiff(project, changes)) {
            return;
        }

        showDiff(project, changes, e.getData(VcsDataKeys.CHANGES_IN_LIST_KEY));
    }

    @RequiredUIAccess
    public static void showDiff(Project project, Change[] changes, @Nullable List<Change> changesInList) {
        showDiff(project, changes, changesInList, new ShowDiffContext());
    }

    @RequiredUIAccess
    public static void showDiff(Project project, Change[] changes, @Nullable List<Change> changesInList, ShowDiffContext context) {
        if (ChangeListManager.getInstance(project).isFreezedWithNotification(null)) {
            return;
        }

        boolean needsConversion = checkIfThereAreFakeRevisions(project, changes);

        // this trick is essential since we are under some conditions to refresh changes;
        // but we can only rely on callback after refresh
        @RequiredUIAccess
        Runnable performer = () -> {
            Change[] convertedChanges;
            if (needsConversion) {
                convertedChanges = loadFakeRevisions(project, changes);
            }
            else {
                convertedChanges = changes;
            }

            if (convertedChanges == null || convertedChanges.length == 0) {
                return;
            }

            Change selectedChane = null;
            List<Change> result = null;

            if (convertedChanges.length == 1) {
                selectedChane = convertedChanges[0];
                if (changesInList != null && changesInList.contains(selectedChane)) {
                    result = changesInList;
                }
                else {
                    ChangeList changeList =
                        ((ChangeListManagerEx) ChangeListManager.getInstance(project)).getIdentityChangeList(selectedChane);
                    if (changeList != null) {
                        result = new ArrayList<>(changeList.getChanges());
                    }
                }
            }
            if (result == null) {
                result = ContainerUtil.newArrayList(convertedChanges);
            }

            //ContainerUtil.sort(result, ChangesComparator.getInstance(false));
            int index = 0;
            if (selectedChane != null) {
                int identityIndex = Lists.indexOfIdentity(result, selectedChane);
                index = Math.max(0, identityIndex >= 0 ? identityIndex : result.indexOf(selectedChane));
            }

            showDiffForChange(project, result, index, context);
        };

        if (needsConversion) {
            ChangeListManager.getInstance(project).invokeAfterUpdate(
                performer,
                InvokeAfterUpdateMode.BACKGROUND_CANCELLABLE,
                VcsLocalize.actionChangesViewDiffText().get(),
                project.getApplication().getCurrentModalityState()
            );
        }
        else {
            performer.run();
        }
    }

    private static boolean checkIfThereAreFakeRevisions(Project project, Change[] changes) {
        boolean needsConversion = false;
        for (Change change : changes) {
            if (change.getBeforeRevision() instanceof FakeRevision beforeRevision) {
                VcsDirtyScopeManager.getInstance(project).fileDirty(beforeRevision.getFile());
                needsConversion = true;
            }
            if (change.getAfterRevision() instanceof FakeRevision afterRevision) {
                VcsDirtyScopeManager.getInstance(project).fileDirty(afterRevision.getFile());
                needsConversion = true;
            }
        }
        return needsConversion;
    }

    private static Change[] loadFakeRevisions(Project project, Change[] changes) {
        List<Change> matchingChanges = new ArrayList<>();
        for (Change change : changes) {
            matchingChanges.addAll(ChangeListManager.getInstance(project).getChangesIn(ChangesUtil.getFilePath(change)));
        }
        return matchingChanges.toArray(new Change[matchingChanges.size()]);
    }

    //
    // Impl
    //

    @RequiredUIAccess
    public static void showDiffForChange(@Nullable Project project, Iterable<Change> changes) {
        showDiffForChange(project, changes, 0);
    }

    @RequiredUIAccess
    public static void showDiffForChange(@Nullable Project project, Iterable<Change> changes, int index) {
        showDiffForChange(project, changes, index, new ShowDiffContext());
    }

    @RequiredUIAccess
    public static void showDiffForChange(
        @Nullable Project project,
        Iterable<Change> changes,
        Predicate<Change> condition,
        ShowDiffContext context
    ) {
        int index = 0;
        List<ChangeDiffRequestProducer> presentables = new ArrayList<>();
        for (Change change : changes) {
            if (condition.test(change)) {
                index = presentables.size();
            }
            ChangeDiffRequestProducer presentable = ChangeDiffRequestProducer.create(project, change, context.getChangeContext(change));
            if (presentable != null) {
                presentables.add(presentable);
            }
        }

        showDiffForChange(project, presentables, index, context);
    }

    @RequiredUIAccess
    public static void showDiffForChange(@Nullable Project project, Iterable<Change> changes, int index, ShowDiffContext context) {
        int i = 0;
        int newIndex = 0;
        List<ChangeDiffRequestProducer> presentables = new ArrayList<>();
        for (Change change : changes) {
            if (i == index) {
                newIndex = presentables.size();
            }
            ChangeDiffRequestProducer presentable = ChangeDiffRequestProducer.create(project, change, context.getChangeContext(change));
            if (presentable != null) {
                presentables.add(presentable);
            }
            i++;
        }

        showDiffForChange(project, presentables, newIndex, context);
    }

    @RequiredUIAccess
    private static void showDiffForChange(
        @Nullable Project project,
        List<ChangeDiffRequestProducer> presentables,
        int index,
        ShowDiffContext context
    ) {
        if (presentables.isEmpty()) {
            return;
        }
        if (index < 0 || index >= presentables.size()) {
            index = 0;
        }

        DiffRequestChain chain = new ChangeDiffRequestChain(presentables, context);
        chain.setIndex(index);

        for (Map.Entry<Key<Object>, Object> entry : context.getChainContext().entrySet()) {
            chain.putUserData(entry.getKey(), entry.getValue());
        }
        chain.putUserData(DiffUserDataKeys.CONTEXT_ACTIONS, context.getActions());

        DiffManager.getInstance().showDiff(project, chain, context.getDialogHints());
    }
}
