/*
 * Copyright 2000-2017 JetBrains s.r.o.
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
package consulo.versionControlSystem.impl.internal;

import consulo.annotation.component.ActionImpl;
import consulo.codeEditor.Caret;
import consulo.codeEditor.Editor;
import consulo.diff.internal.DiffImplUtil;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.versionControlSystem.change.ChangeList;
import consulo.versionControlSystem.change.ChangeListManager;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.ui.ChangeListChooser;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerI;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerManagerI;
import consulo.versionControlSystem.lineStatus.LocalRange;
import consulo.versionControlSystem.lineStatus.PartialLocalLineStatusTracker;
import consulo.versionControlSystem.lineStatus.VcsRange;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;

@ActionImpl(id = "Vcs.MoveChangedLinesToChangelist")
public class MoveChangesLineStatusAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public MoveChangesLineStatusAction() {
        super(ActionLocalize.actionVcsMovechangedlinestochangelistText(), ActionLocalize.actionVcsMovechangedlinestochangelistDescription());
    }

    @Override
    public void update(AnActionEvent e) {
        Project project = e.getData(Project.KEY);
        Editor editor = e.getData(Editor.KEY);
        if (project == null || editor == null) {
            e.getPresentation().setEnabledAndVisible(false);
            return;
        }
        LineStatusTrackerI tracker = LineStatusTrackerManagerI.getInstance(project).getLineStatusTracker(editor.getDocument());
        if (tracker == null || !tracker.isValid() || !isEnabled(tracker, editor)) {
            e.getPresentation().setEnabledAndVisible(false);
            return;
        }

        e.getPresentation().setVisible(true);
        e.getPresentation().setEnabled(isSomeChangeSelected(editor, tracker));
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getData(Project.KEY);
        if (project == null) {
            return;
        }
        Editor editor = e.getData(Editor.KEY);
        if (editor == null) {
            return;
        }
        LineStatusTrackerI tracker = LineStatusTrackerManagerI.getInstance(project).getLineStatusTracker(editor.getDocument());
        if (tracker == null) {
            return;
        }

        doAction(tracker, editor);
    }

    private static boolean isSomeChangeSelected(Editor editor, LineStatusTrackerI tracker) {
        List<Caret> carets = editor.getCaretModel().getAllCarets();
        if (carets.size() != 1 || carets.get(0).hasSelection()) {
            List<VcsRange> ranges = tracker.getRangesForLines(DiffImplUtil.getSelectedLines(editor));
            return ranges != null && !ranges.isEmpty();
        }
        return tracker.getRangeForLine(carets.get(0).getLogicalPosition().line) != null;
    }

    protected boolean isEnabled(LineStatusTrackerI tracker, Editor editor) {
        return tracker instanceof PartialLocalLineStatusTracker;
    }

    @RequiredUIAccess
    protected void doAction(LineStatusTrackerI tracker, Editor editor) {
        moveToAnotherChangelist((PartialLocalLineStatusTracker) tracker, editor);
    }

    @RequiredUIAccess
    public static void moveToAnotherChangelist(PartialLocalLineStatusTracker tracker, Editor editor) {
        moveToAnotherChangelist(tracker, DiffImplUtil.getSelectedLines(editor));
    }

    @RequiredUIAccess
    public static void moveToAnotherChangelist(PartialLocalLineStatusTracker tracker, BitSet selectedLines) {
        Project project = tracker.getProject();
        if (project == null) {
            return;
        }

        List<VcsRange> ranges = tracker.getRangesForLines(selectedLines);
        if (ranges == null || ranges.isEmpty()) {
            return;
        }

        UIAccess uiAccess = UIAccess.current();
        askTargetChangelist(project, toLocalRanges(ranges), tracker).thenAcceptAsync(targetList -> {
            if (targetList == null) {
                return;
            }

            tracker.moveToChangelist(selectedLines, targetList);
        }, uiAccess);
    }

    @RequiredUIAccess
    public static CompletableFuture<?> moveToAnotherChangelist(PartialLocalLineStatusTracker tracker, LocalRange range) {
        Project project = tracker.getProject();
        if (project == null) {
            return CompletableFuture.completedFuture(null);
        }

        UIAccess uiAccess = UIAccess.current();
        return askTargetChangelist(project, Collections.singletonList(range), tracker).thenAcceptAsync(targetList -> {
            if (targetList == null) {
                return;
            }

            tracker.moveToChangelist(range, targetList);
        }, uiAccess);
    }

    @RequiredUIAccess
    public static CompletableFuture<@Nullable LocalChangeList> askTargetChangelist(
        Project project,
        List<LocalRange> selectedRanges,
        PartialLocalLineStatusTracker tracker
    ) {
        ChangeListManager changeListManager = ChangeListManager.getInstance(project);
        List<LocalChangeList> allChangelists = changeListManager.getChangeLists();

        Set<String> affectedListIds = new HashSet<>();
        for (LocalRange range : selectedRanges) {
            affectedListIds.add(range.getChangelistId());
        }
        Set<LocalChangeList> affectedLists = new LinkedHashSet<>();
        for (LocalChangeList list : allChangelists) {
            if (affectedListIds.contains(list.getId())) {
                affectedLists.add(list);
            }
        }

        Set<String> sameFileChangeListsIds = new HashSet<>(tracker.getAffectedChangeListsIds());
        Set<LocalChangeList> sameFileChangeLists = new LinkedHashSet<>();
        for (LocalChangeList list : allChangelists) {
            if (sameFileChangeListsIds.contains(list.getId())) {
                sameFileChangeLists.add(list);
            }
        }

        List<LocalChangeList> nonAffectedLists = new ArrayList<>(allChangelists);
        if (affectedLists.size() == 1) {
            nonAffectedLists.removeAll(affectedLists);
        }

        List<LocalChangeList> suggestedLists = nonAffectedLists.isEmpty()
            ? Collections.singletonList(changeListManager.getDefaultChangeList())
            : nonAffectedLists;

        Set<LocalChangeList> preferredList = new LinkedHashSet<>(sameFileChangeLists);
        preferredList.removeAll(affectedLists);
        if (preferredList.isEmpty()) {
            preferredList.addAll(allChangelists);
            preferredList.removeAll(affectedLists);
        }
        if (preferredList.isEmpty()) {
            preferredList.addAll(nonAffectedLists);
        }
        ChangeList defaultSelection = guessPreferredList(preferredList);

        return new ChangeListChooser(
            project,
            suggestedLists,
            defaultSelection,
            ActionLocalize.actionVcsMovechangedlinestochangelistText().removeEllipsis(),
            null
        ).showAsync();
    }

    private static @Nullable ChangeList guessPreferredList(Collection<LocalChangeList> lists) {
        for (LocalChangeList list : lists) {
            if (list.isDefault()) {
                return list;
            }
        }

        for (LocalChangeList list : lists) {
            if (list.getChanges().isEmpty()) {
                return list;
            }
        }

        return lists.isEmpty() ? null : lists.iterator().next();
    }

    private static List<LocalRange> toLocalRanges(List<VcsRange> ranges) {
        List<LocalRange> result = new ArrayList<>(ranges.size());
        for (VcsRange range : ranges) {
            if (range instanceof LocalRange localRange) {
                result.add(localRange);
            }
        }
        return result;
    }
}
