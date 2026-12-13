// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.diff.lst;

import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.progress.ProgressIndicator;
import consulo.codeEditor.DocumentMarkupModel;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.markup.*;
import consulo.diff.fragment.LineFragment;
import consulo.diff.impl.internal.comparison.ComparisonManagerImpl;
import consulo.diff.impl.internal.util.DiffDrawUtil;
import consulo.diff.impl.internal.util.DiffGutterRenderer;
import consulo.diff.impl.internal.util.TwosideTextDiffProvider;
import consulo.diff.impl.internal.viewer.DiffViewerBase;
import consulo.diff.internal.DiffImplUtil;
import consulo.diff.localize.DiffLocalize;
import consulo.diff.util.LineOffsets;
import consulo.diff.util.LineOffsetsUtil;
import consulo.diff.util.Range;
import consulo.diff.util.Side;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.ui.Button;
import consulo.ui.ButtonStyle;
import consulo.ui.Component;
import consulo.ui.ModalityState;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.event.details.InputDetails;
import consulo.ui.ex.action.*;
import consulo.ui.ex.action.util.ActionUtil;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.image.Image;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ThreeState;
import consulo.versionControlSystem.change.ChangeListManager;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.LineStatusTrackerManager;
import consulo.versionControlSystem.impl.internal.LineStatusTrackerManagerListener;
import consulo.versionControlSystem.impl.internal.LocalLineStatusTrackerImpl;
import consulo.versionControlSystem.impl.internal.MoveChangesLineStatusAction;
import consulo.versionControlSystem.impl.internal.SimpleLocalLineStatusTracker;
import consulo.versionControlSystem.lineStatus.*;
import consulo.versionControlSystem.localize.VcsLocalize;
import org.jspecify.annotations.Nullable;

import java.util.*;

public final class LocalTrackerDiffUtil {
    private LocalTrackerDiffUtil() {
    }

    public static Runnable computeDifferences(
        @Nullable LineStatusTrackerI tracker,
        Document document1,
        Document document2,
        String activeChangelistId,
        boolean allowExcludeChangesFromCommit,
        TwosideTextDiffProvider textDiffProvider,
        ProgressIndicator indicator,
        LocalTrackerDiffHandler handler
    ) {
        if (tracker instanceof SimpleLocalLineStatusTracker) {
            // partial changes are disabled for file (ex: it is marked as "unmodified")
            return handler.fallback();
        }

        if (!(tracker instanceof PartialLocalLineStatusTracker partialTracker) || document2 != tracker.getDocument()) {
            return handler.error(); // DiffRequest is out of date
        }

        indicator.checkCanceled();
        TrackerData data = ReadAction.compute(() -> partialTracker.readLock(() -> {
            if (partialTracker.isReleased()) {
                return TrackerData.Released.INSTANCE;
            }

            List<String> affectedChangelistIds = partialTracker.getAffectedChangeListsIds();

            List<VcsRange> ranges = partialTracker.getRanges();
            if (ranges == null) {
                Project project = partialTracker.getProject();
                boolean hasPendingUpdate = project != null
                    && LineStatusTrackerManager.getInstanceImpl(project).hasPendingUpdate(partialTracker.getDocument());
                return new TrackerData.Invalid(affectedChangelistIds, hasPendingUpdate);
            }
            else {
                CharSequence localText = document2.getImmutableCharSequence();
                CharSequence vcsText = document1.getImmutableCharSequence();
                CharSequence trackerVcsText = partialTracker.getVcsDocument().getImmutableCharSequence();

                TrackerDiffData diffData = new TrackerDiffData(toLocalRanges(ranges), localText, vcsText, trackerVcsText);
                return new TrackerData.Valid(affectedChangelistIds, diffData);
            }
        }));

        if (data instanceof TrackerData.Released) {
            return handler.error(); // DiffRequest is out of date
        }
        else if (data instanceof TrackerData.Invalid invalid) {
            List<String> affectedChangelist = invalid.affectedChangelist();
            if (affectedChangelist.size() == 1 && affectedChangelist.get(0).equals(activeChangelistId)) {
                if (invalid.isLoading()) {
                    // tracker is waiting for initialization
                    // there are only one changelist, so it's safe to fallback to default logic
                    return handler.fallbackWithProgress();
                }
                else {
                    return handler.fallback(); // ex: file is unchanged
                }
            }
            else {
                return handler.retryLater();
            }
        }
        else {
            TrackerData.Valid valid = (TrackerData.Valid) data;
            return handleValidData(valid, handler, textDiffProvider, indicator, activeChangelistId, allowExcludeChangesFromCommit);
        }
    }

    private static Runnable handleValidData(
        TrackerData.Valid data,
        LocalTrackerDiffHandler handler,
        TwosideTextDiffProvider textDiffProvider,
        ProgressIndicator indicator,
        String activeChangelistId,
        boolean allowExcludeChangesFromCommit
    ) {
        TrackerDiffData diffData = data.diffData();
        List<LocalRange> ranges = diffData.ranges();
        boolean isContentsEqual = ranges.isEmpty();
        CharSequence[] texts = new CharSequence[]{diffData.vcsText(), diffData.localText()};

        if (!StringUtil.equals(diffData.vcsText(), diffData.trackerVcsText())) {
            return handler.error(); // DiffRequest is out of date
        }

        if (textDiffProvider.isHighlightingDisabled()) {
            return handler.done(isContentsEqual, texts, Collections.emptyList());
        }

        LineOffsets lineOffsets1 = LineOffsetsUtil.create(diffData.vcsText());
        LineOffsets lineOffsets2 = LineOffsetsUtil.create(diffData.localText());

        List<Range> linesRanges = new ArrayList<>(ranges.size());
        for (LocalRange range : ranges) {
            linesRanges.add(new Range(range.getVcsLine1(), range.getVcsLine2(), range.getLine1(), range.getLine2()));
        }
        boolean areVCSBoundedActionsDisabled = textDiffProvider.noFitnessForParticularPurposePromised();
        List<List<LineFragment>> newFragments =
            Objects.requireNonNull(textDiffProvider.compare(diffData.vcsText(), diffData.localText(), linesRanges, indicator));

        List<ToggleableLineRange> toggleableLineRanges = new ArrayList<>();

        RangeExclusionState fallbackExclusionState = computeFallbackExclusionState(
            ranges,
            activeChangelistId,
            allowExcludeChangesFromCommit,
            areVCSBoundedActionsDisabled
        );
        for (int i = 0; i < ranges.size(); i++) {
            LocalRange localRange = ranges.get(i);
            Range lineRange = linesRanges.get(i);
            RangeExclusionState exclusionState = areVCSBoundedActionsDisabled ? fallbackExclusionState : localRange.getExclusionState();
            LineFragmentData rangesFragmentData = new LineFragmentData(activeChangelistId, localRange.getChangelistId(), exclusionState);
            if (!areVCSBoundedActionsDisabled && rangesFragmentData.isPartiallyExcluded() && allowExcludeChangesFromCommit) {
                LineFragment fragment = ComparisonManagerImpl.createLineFragment(
                    lineRange.start1(), lineRange.end1(),
                    lineRange.start2(), lineRange.end2(),
                    lineOffsets1, lineOffsets2
                );
                toggleableLineRanges.add(new ToggleableLineRange(lineRange, List.of(fragment), rangesFragmentData));
            }
            else {
                List<LineFragment> newFragment;
                if (i < newFragments.size()) {
                    newFragment = newFragments.get(i);
                }
                else {
                    assert areVCSBoundedActionsDisabled;
                    newFragment = Collections.emptyList();
                }
                toggleableLineRanges.add(new ToggleableLineRange(lineRange, newFragment, rangesFragmentData));
            }
        }
        return handler.done(isContentsEqual, areVCSBoundedActionsDisabled, texts, toggleableLineRanges);
    }

    private static RangeExclusionState computeFallbackExclusionState(
        List<LocalRange> rangeList,
        String activeChangeListId,
        boolean allowExcludeChangesFromCommit,
        boolean areVCSBoundedActionsDisabled
    ) {
        boolean isAnyRangeExcluded = false;
        for (LocalRange it : rangeList) {
            if (LineFragmentData.isExcluded(it.getChangelistId(), activeChangeListId, it.getExclusionState(), allowExcludeChangesFromCommit)
                || LineFragmentData.isPartiallyExcluded(it.getChangelistId(), activeChangeListId, it.getExclusionState())) {
                isAnyRangeExcluded = true;
                break;
            }
        }
        return areVCSBoundedActionsDisabled && isAnyRangeExcluded
            ? RangeExclusionState.Excluded.INSTANCE
            : RangeExclusionState.Included.INSTANCE;
    }

    private static List<LocalRange> toLocalRanges(List<VcsRange> ranges) {
        List<LocalRange> result = new ArrayList<>(ranges.size());
        for (VcsRange range : ranges) {
            result.add((LocalRange) range);
        }
        return result;
    }

    public interface LocalTrackerDiffHandler {
        default Runnable done(boolean isContentsEqual, CharSequence[] texts, List<ToggleableLineRange> toggleableLineRanges) {
            return done(isContentsEqual, true, texts, toggleableLineRanges);
        }

        Runnable done(
            boolean isContentsEqual,
            boolean areVCSBoundedActionsDisabled,
            CharSequence[] texts,
            List<ToggleableLineRange> toggleableLineRanges
        );

        Runnable retryLater();

        Runnable fallback();

        Runnable fallbackWithProgress();

        Runnable error();
    }

    public record ToggleableLineRange(Range lineRange, List<LineFragment> fragments, LineFragmentData fragmentData) {
    }

    public record LineFragmentData(String activeChangelistId, String changelistId, RangeExclusionState exclusionState) {
        public boolean isFromActiveChangelist() {
            return isFromActiveChangelist(changelistId, activeChangelistId);
        }

        public boolean isSkipped() {
            return !isFromActiveChangelist();
        }

        public boolean isExcluded(boolean allowExcludeChangesFromCommit) {
            return isExcluded(changelistId, activeChangelistId, exclusionState, allowExcludeChangesFromCommit);
        }

        public boolean isPartiallyExcluded() {
            return isPartiallyExcluded(changelistId, activeChangelistId, exclusionState);
        }

        public static boolean isFromActiveChangelist(String changelistId, String activeChangelistId) {
            return changelistId.equals(activeChangelistId);
        }

        public static boolean isExcluded(
            String changelistId,
            String activeChangelistId,
            RangeExclusionState exclusionState,
            boolean allowExcludeChangesFromCommit
        ) {
            return !isFromActiveChangelist(changelistId, activeChangelistId)
                || allowExcludeChangesFromCommit && exclusionState == RangeExclusionState.Excluded.INSTANCE;
        }

        public static boolean isPartiallyExcluded(String changelistId, String activeChangelistId, RangeExclusionState exclusionState) {
            return isFromActiveChangelist(changelistId, activeChangelistId) && exclusionState instanceof RangeExclusionState.Partial;
        }
    }

    private sealed interface TrackerData {
        final class Released implements TrackerData {
            static final Released INSTANCE = new Released();
        }

        record Invalid(List<String> affectedChangelist, boolean isLoading) implements TrackerData {
        }

        record Valid(List<String> affectedChangelist, TrackerDiffData diffData) implements TrackerData {
        }
    }

    private record TrackerDiffData(
        List<LocalRange> ranges,
        CharSequence localText,
        CharSequence vcsText,
        CharSequence trackerVcsText
    ) {
    }

    @RequiredUIAccess
    public static void installTrackerListener(DiffViewerBase viewer, LocalChangeListDiffRequest localRequest) {
        MyTrackerListener trackerListener = new MyTrackerListener(viewer);
        MyLineStatusTrackerManagerListener lstmListener = new MyLineStatusTrackerManagerListener(viewer, localRequest, trackerListener);

        LineStatusTrackerManager.getInstanceImpl(localRequest.getProject()).addTrackerListener(lstmListener, viewer);

        PartialLocalLineStatusTracker tracker = getPartialTracker(localRequest);
        if (tracker != null) {
            tracker.addListener(trackerListener, viewer);
        }
    }

    private static class MyTrackerListener implements PartialLocalLineStatusTracker.Listener {
        private final DiffViewerBase myViewer;

        private MyTrackerListener(DiffViewerBase viewer) {
            myViewer = viewer;
        }

        @Override
        public void onBecomingValid(PartialLocalLineStatusTracker tracker) {
            scheduleRediff();
        }

        @Override
        public void onChangeListMarkerChange(PartialLocalLineStatusTracker tracker) {
            scheduleRediff();
        }

        @Override
        public void onExcludedFromCommitChange(PartialLocalLineStatusTracker tracker) {
            scheduleRediff();
        }

        private void scheduleRediff() {
            runInEdt(myViewer::scheduleRediff);
        }
    }

    private static class MyLineStatusTrackerManagerListener implements LineStatusTrackerManagerListener {
        private final DiffViewerBase myViewer;
        private final LocalChangeListDiffRequest myLocalRequest;
        private final PartialLocalLineStatusTracker.Listener myTrackerListener;

        private MyLineStatusTrackerManagerListener(
            DiffViewerBase viewer,
            LocalChangeListDiffRequest localRequest,
            PartialLocalLineStatusTracker.Listener trackerListener
        ) {
            myViewer = viewer;
            myLocalRequest = localRequest;
            myTrackerListener = trackerListener;
        }

        @Override
        public void onTrackerAdded(LocalLineStatusTrackerImpl tracker) {
            if (tracker instanceof PartialLocalLineStatusTracker partialTracker
                && Objects.equals(tracker.getVirtualFile(), myLocalRequest.getVirtualFile())) {
                partialTracker.addListener(myTrackerListener, myViewer);
                runInEdt(myViewer::scheduleRediff);
            }
        }
    }

    private static void runInEdt(@RequiredUIAccess Runnable task) {
        Application application = Application.get();
        if (application.isDispatchThread()) {
            task.run();
        }
        else {
            application.invokeLater(task, ModalityState.any());
        }
    }

    public static RangeHighlighter createCheckboxToggle(EditorEx editor, int line, boolean isExcludedFromCommit, Runnable onClick) {
        int offset = DiffImplUtil.lineToOffset(editor, line);
        Image icon = isExcludedFromCommit ? PlatformIconGroup.diffGuttercheckbox() : PlatformIconGroup.diffGuttercheckboxselected();
        RangeHighlighter checkboxHighlighter = editor.getMarkupModel().addRangeHighlighter(
            offset,
            offset,
            HighlighterLayer.ADDITIONAL_SYNTAX,
            null,
            HighlighterTargetArea.LINES_IN_RANGE
        );
        LocalizeValue message = DiffLocalize.actionPresentationDiffIncludeIntoCommitText();
        KeyboardShortcut shortcut = ActionManager.getInstance().getKeyboardShortcut("Vcs.Diff.IncludeWholeChangedLinesIntoCommit");
        if (shortcut != null) {
            message = LocalizeValue.join(message, LocalizeValue.of(" (" + KeymapUtil.getShortcutText(shortcut) + ")"));
        }
        checkboxHighlighter.setGutterIconRenderer(new CheckboxDiffGutterRenderer(icon, message, onClick));
        return checkboxHighlighter;
    }

    private static class CheckboxDiffGutterRenderer extends DiffGutterRenderer {
        private final Runnable myOnClick;

        private CheckboxDiffGutterRenderer(Image icon, LocalizeValue tooltip, Runnable onClick) {
            super(icon, tooltip);
            myOnClick = onClick;
        }

        @Override
        protected void performAction(AnActionEvent e) {
            myOnClick.run();
        }
    }

    @RequiredUIAccess
    public static void toggleBlockExclusion(LocalTrackerActionProvider provider, int line, boolean wasExcludedFromCommit) {
        PartialLocalLineStatusTracker tracker = getPartialTracker(provider.getLocalRequest());
        if (tracker == null) {
            return;
        }

        VcsRange range = tracker.getRangeForLine(line);
        if (range == null) {
            return;
        }
        tracker.setExcludedFromCommit(range, !wasExcludedFromCommit);

        provider.getViewer().rediff();
    }

    @RequiredUIAccess
    public static void toggleLinePartialExclusion(LocalTrackerActionProvider provider, int line, Side side, boolean wasExcludedFromCommit) {
        PartialLocalLineStatusTracker tracker = getPartialTracker(provider.getLocalRequest());
        if (tracker == null) {
            return;
        }

        BitSet lines = new BitSet();
        lines.set(line);
        tracker.setPartiallyExcludedFromCommit(lines, side, !wasExcludedFromCommit);

        provider.getViewer().rediff();
    }

    /**
     * @param includedIntoCommitCount Changes that belong into current changelist AND included for commit
     * @param excludedCount           Changes that belong to another changelist
     */
    public static LocalizeValue getStatusText(int totalCount, int includedIntoCommitCount, int excludedCount, ThreeState isContentsEqual) {
        if (totalCount == 0 && isContentsEqual == ThreeState.NO) {
            return DiffLocalize.diffAllDifferencesIgnoredText();
        }

        int actualChanges = totalCount - excludedCount;
        LocalizeValue message = DiffLocalize.diffCountDifferencesStatusText(totalCount - excludedCount);
        if (includedIntoCommitCount != actualChanges) {
            message = LocalizeValue.join(message, DiffLocalize.diffIncludedCountDifferencesStatusText(includedIntoCommitCount));
        }
        if (excludedCount > 0) {
            message = LocalizeValue.join(message, LocalizeValue.space(), DiffLocalize.diffInactiveCountDifferencesStatusText(excludedCount));
        }
        return message;
    }

    public static boolean shouldShowToggleAreaThumb(ToggleableLineRange toggleableLineRange) {
        if (toggleableLineRange.fragmentData().isPartiallyExcluded()) {
            return false;
        }

        BitSet lines1 = new BitSet();
        BitSet lines2 = new BitSet();
        // do not show thumb for HighlightPolicy.BY_WORD_SPLIT mode
        for (LineFragment fragment : toggleableLineRange.fragments()) {
            lines1.set(fragment.getStartLine1(), fragment.getEndLine1());
            lines2.set(fragment.getStartLine2(), fragment.getEndLine2());
        }

        Range lineRange = toggleableLineRange.lineRange();
        return lines1.nextClearBit(lineRange.start1()) != lineRange.end1()
            || lines2.nextClearBit(lineRange.start2()) != lineRange.end2();
    }

    public static int getSingleCheckBoxLine(ToggleableLineRange toggleableLineRange, Side side) {
        List<LineFragment> fragments = toggleableLineRange.fragments();
        if (!fragments.isEmpty()) {
            return side.getStartLine(fragments.get(0));
        }

        Range lineRange = toggleableLineRange.lineRange();
        return side.select(lineRange.start1(), lineRange.start2());
    }

    public static RangeHighlighter createToggleAreaThumb(EditorEx editor, int line1, int line2, Runnable onClick) {
        TextRange range = DiffImplUtil.getLinesRange(editor.getDocument(), line1, line2);
        RangeHighlighter checkboxHighlighter = editor.getMarkupModel().addRangeHighlighter(
            range.getStartOffset(),
            range.getEndOffset(),
            DiffDrawUtil.LST_LINE_MARKER_LAYER,
            null,
            HighlighterTargetArea.LINES_IN_RANGE
        );
        checkboxHighlighter.setLineMarkerPresentationProvider(new ToggleAreaThumbRenderer(onClick));
        return checkboxHighlighter;
    }

    public static boolean hasIconHighlighters(@Nullable Project project, EditorEx editor, int line) {
        if (hasIconHighlighters(editor, line, editor.getMarkupModel())) {
            return true;
        }

        MarkupModelEx documentModel = DocumentMarkupModel.forDocument(editor.getDocument(), project, false);
        return documentModel != null && hasIconHighlighters(editor, line, documentModel);
    }

    private static boolean hasIconHighlighters(EditorEx editor, int line, MarkupModelEx markupModelEx) {
        boolean[] found = new boolean[1];

        Document document = editor.getDocument();
        int start = document.getLineStartOffset(line);
        int end = document.getLineEndOffset(line);
        markupModelEx.processRangeHighlightersOverlappingWith(start, end, it -> {
            if (it.getGutterIconRenderer() instanceof CheckboxDiffGutterRenderer && it.getEditorFilter().availableIn(editor)) {
                found[0] = true;
                return false;
            }
            return true;
        });
        return found[0];
    }

    private static class ToggleAreaThumbRenderer implements LineMarkerPresentationProvider {
        private final Runnable myOnClick;

        private ToggleAreaThumbRenderer(Runnable onClick) {
            myOnClick = onClick;
        }

        @Override
        public Set<EditorGutterArea> getUsedAreas() {
            return Set.of(EditorGutterArea.RIGHT_FREE_PAINTERS);
        }

        @Override
        public List<? extends LineMarkerPresentation> buildPresentations(LineMarkerPresentationContext context) {
            ColorValue color = context.getColor(EditorColors.DIFF_BLOCK_AREA_HIGHLIGHT_MARKER);
            if (color == null) {
                return List.of();
            }
            return List.of(new FillColorLineMarkerPresentation(
                context.startLine(),
                context.endLine(),
                EditorGutterArea.RIGHT_FREE_PAINTERS,
                color,
                null
            ));
        }

        @Override
        public LocalizeValue getTooltipValue(LineMarkerPresentation presentation) {
            return DiffLocalize.actionPresentationDiffIncludeIntoCommitAreaMarkerText();
        }

        @Override
        public boolean canDoAction(LineMarkerPresentation presentation, InputDetails details) {
            return true;
        }

        @Override
        public void doAction(Editor editor, LineMarkerPresentation presentation, InputDetails details) {
            myOnClick.run();
        }
    }

    public static List<AnAction> createTrackerEditorPopupActions(LocalTrackerActionProvider provider) {
        return List.of(
            new MoveSelectedChangesToAnotherChangelistAction(provider),
            new PartiallyExcludeSelectedLinesFromCommitAction(provider, false),
            new PartiallyExcludeSelectedLinesFromCommitAction(provider, true)
        );
    }

    public static List<AnAction> createTrackerShortcutOnlyActions(LocalTrackerActionProvider provider) {
        return List.of(new ExcludeSelectedChangesFromCommitAction(provider));
    }

    static class MoveSelectedChangesToAnotherChangelistAction extends MySelectedChangesActionBase {
        MoveSelectedChangesToAnotherChangelistAction(LocalTrackerActionProvider provider) {
            super(false, provider);
            AnAction action = ActionManager.getInstance().getAction("Vcs.MoveChangedLinesToChangelist");
            if (action != null) {
                copyShortcutFrom(action);
            }
        }

        @Override
        protected LocalizeValue getText(List<LocalTrackerChange> changes) {
            if (!changes.isEmpty() && ContainerUtil.all(changes, it -> !isFromActiveChangelist(it))) {
                String shortChangeListName = StringUtil.trimMiddle(myProvider.getLocalRequest().getChangelistName(), 40);
                return VcsLocalize.changesMoveToChangelist(StringUtil.notNullize(StringUtil.escapeMnemonics(shortChangeListName)));
            }
            else {
                return ActionLocalize.actionChangesviewMoveText();
            }
        }

        @Override
        @RequiredUIAccess
        protected void doPerform(AnActionEvent e, PartialLocalLineStatusTracker tracker, List<LocalTrackerChange> changes) {
            BitSet selectedLines = getLocalSelectedLines(changes);

            if (ContainerUtil.all(changes, it -> !isFromActiveChangelist(it))) {
                Project project = myProvider.getLocalRequest().getProject();
                LocalChangeList changeList = ChangeListManager.getInstance(project).getChangeList(getActiveChangelistId());
                if (changeList != null) {
                    tracker.moveToChangelist(selectedLines, changeList);
                }
            }
            else {
                MoveChangesLineStatusAction.moveToAnotherChangelist(tracker, selectedLines);
            }

            myProvider.getViewer().rediff();
        }
    }

    static class ExcludeSelectedChangesFromCommitAction extends MySelectedChangesActionBase {
        ExcludeSelectedChangesFromCommitAction(LocalTrackerActionProvider provider) {
            super(true, provider);
            ActionUtil.copyFrom(this, "Vcs.Diff.IncludeWholeChangedLinesIntoCommit");
        }

        @Override
        protected LocalizeValue getText(List<LocalTrackerChange> changes) {
            boolean hasExcluded = ContainerUtil.exists(changes, it -> it.exclusionState().hasExcluded());
            return !changes.isEmpty() && !hasExcluded
                ? VcsLocalize.changesExcludeLinesFromCommit()
                : VcsLocalize.changesIncludeLinesIntoCommit();
        }

        @Override
        @RequiredUIAccess
        protected void doPerform(AnActionEvent e, PartialLocalLineStatusTracker tracker, List<LocalTrackerChange> changes) {
            BitSet selectedLines = getLocalSelectedLines(changes);

            boolean hasExcluded = ContainerUtil.exists(changes, it -> it.exclusionState().hasExcluded());
            tracker.setExcludedFromCommit(selectedLines, !hasExcluded);

            myProvider.getViewer().rediff();
        }
    }

    abstract static class MySelectedChangesActionBase extends DumbAwareAction implements AnActionWithSyncUpdate {
        private final boolean myForActiveChangelistOnly;
        protected final LocalTrackerActionProvider myProvider;

        MySelectedChangesActionBase(boolean forActiveChangelistOnly, LocalTrackerActionProvider provider) {
            myForActiveChangelistOnly = forActiveChangelistOnly;
            myProvider = provider;
        }

        @Override
        public void update(AnActionEvent e) {
            if (myForActiveChangelistOnly && !myProvider.isAllowExcludeChangesFromCommit()) {
                e.getPresentation().setEnabledAndVisible(false);
                return;
            }

            if (DiffImplUtil.isFromShortcut(e)) {
                e.getPresentation().setEnabledAndVisible(true);
                return;
            }

            PartialLocalLineStatusTracker tracker = getPartialTracker(myProvider.getLocalRequest());
            List<LocalTrackerChange> affectedChanges = getAffectedChanges(e);
            if (tracker == null || affectedChanges == null) {
                e.getPresentation().setVisible(true);
                e.getPresentation().setEnabled(false);
                e.getPresentation().setText(getText(Collections.emptyList()));
                return;
            }

            e.getPresentation().setVisible(true);
            e.getPresentation().setEnabled(!affectedChanges.isEmpty());
            e.getPresentation().setText(getText(affectedChanges));
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            PartialLocalLineStatusTracker tracker = getPartialTracker(myProvider.getLocalRequest());
            if (tracker == null) {
                return;
            }
            List<LocalTrackerChange> affectedChanges = getAffectedChanges(e);
            if (affectedChanges == null || affectedChanges.isEmpty()) {
                return;
            }

            doPerform(e, tracker, affectedChanges);
        }

        private @Nullable List<LocalTrackerChange> getAffectedChanges(AnActionEvent e) {
            List<LocalTrackerChange> changes = myProvider.getSelectedTrackerChanges(e);
            if (changes == null) {
                return null;
            }
            if (myForActiveChangelistOnly) {
                List<LocalTrackerChange> result = new ArrayList<>();
                for (LocalTrackerChange change : changes) {
                    if (isFromActiveChangelist(change)) {
                        result.add(change);
                    }
                }
                return result;
            }
            else {
                return changes;
            }
        }

        protected LocalizeValue getText(List<LocalTrackerChange> changes) {
            return getTemplatePresentation().getTextValue();
        }

        protected boolean isFromActiveChangelist(LocalTrackerChange change) {
            return change.changelistId().equals(getActiveChangelistId());
        }

        protected String getActiveChangelistId() {
            return myProvider.getLocalRequest().getChangelistId();
        }

        @RequiredUIAccess
        protected abstract void doPerform(AnActionEvent e, PartialLocalLineStatusTracker tracker, List<LocalTrackerChange> changes);
    }

    static class PartiallyExcludeSelectedLinesFromCommitAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private final LocalTrackerActionProvider myProvider;
        private final boolean myIsExclude;

        PartiallyExcludeSelectedLinesFromCommitAction(LocalTrackerActionProvider provider, boolean isExclude) {
            myProvider = provider;
            myIsExclude = isExclude;
            ActionUtil.copyFrom(this, isExclude ? "Vcs.Diff.ExcludeChangedLinesFromCommit" : "Vcs.Diff.IncludeChangedLinesIntoCommit");
        }

        @Override
        public void update(AnActionEvent e) {
            if (!myProvider.isAllowExcludeChangesFromCommit()) {
                e.getPresentation().setEnabledAndVisible(false);
                return;
            }

            if (DiffImplUtil.isFromShortcut(e)) {
                e.getPresentation().setEnabledAndVisible(true);
                return;
            }

            SelectedTrackerLine selectedLines = myProvider.getSelectedTrackerLines(e);
            if (selectedLines == null) {
                e.getPresentation().setEnabledAndVisible(false);
                return;
            }

            List<LocalRange> affectedRanges = getAffectedRanges(selectedLines);
            boolean isPartialBlockSelection = ContainerUtil.exists(affectedRanges, it -> isPartiallySelected(it, selectedLines));

            if (affectedRanges.isEmpty()) {
                e.getPresentation().setText(myIsExclude
                    ? ActionLocalize.actionVcsDiffExcludechangedlinesfromcommitText()
                    : ActionLocalize.actionVcsDiffIncludechangedlinesintocommitText());
                e.getPresentation().setEnabled(false);
            }
            else if (isPartialBlockSelection) {
                boolean willSplit = ContainerUtil.exists(affectedRanges, it -> !(it.getExclusionState() instanceof RangeExclusionState.Partial));
                int rangesCount = willSplit ? affectedRanges.size() : 0;
                BitSet localLines = selectedLines.localLines();
                BitSet vcsLines = selectedLines.vcsLines();
                int selectionSize = (localLines != null ? localLines.cardinality() : 0) + (vcsLines != null ? vcsLines.cardinality() : 0);
                e.getPresentation().setText(myIsExclude
                    ? ActionLocalize.actionVcsDiffExcludechangedlinesfromcommitTemplateText(rangesCount, selectionSize)
                    : ActionLocalize.actionVcsDiffIncludechangedlinesintocommitTemplateText(rangesCount, selectionSize));

                e.getPresentation().setEnabled(ContainerUtil.exists(affectedRanges, it -> {
                    SelectionState selectionState = checkPartialSelectionState(it, selectedLines);
                    return myIsExclude ? selectionState.hasIncluded() : selectionState.hasExcluded();
                }));
            }
            else {
                e.getPresentation().setText(myIsExclude
                    ? VcsLocalize.changesExcludechangedlinesfromcommitChunksActionText()
                    : VcsLocalize.changesIncludechangedlinesintocommitChunksActionText());

                e.getPresentation().setEnabled(ContainerUtil.exists(affectedRanges, it -> {
                    RangeExclusionState exclusionState = it.getExclusionState();
                    return myIsExclude ? exclusionState.hasIncluded() : exclusionState.hasExcluded();
                }));
            }
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            SelectedTrackerLine selectedLines = myProvider.getSelectedTrackerLines(e);
            if (selectedLines == null) {
                return;
            }
            PartialLocalLineStatusTracker tracker = getPartialTracker(myProvider.getLocalRequest());
            if (tracker == null) {
                return;
            }
            List<LocalRange> affectedRanges = getAffectedRanges(selectedLines);
            boolean isPartialBlockSelection = ContainerUtil.exists(affectedRanges, it -> isPartiallySelected(it, selectedLines));

            if (isPartialBlockSelection) {
                BitSet vcsLines = selectedLines.vcsLines();
                BitSet localLines = selectedLines.localLines();
                if (vcsLines != null) {
                    tracker.setPartiallyExcludedFromCommit(vcsLines, Side.LEFT, myIsExclude);
                }
                if (localLines != null) {
                    tracker.setPartiallyExcludedFromCommit(localLines, Side.RIGHT, myIsExclude);
                }
            }
            else {
                for (LocalRange range : affectedRanges) {
                    tracker.setExcludedFromCommit(range, myIsExclude);
                }
            }

            myProvider.getViewer().rediff();
        }

        private List<LocalRange> getAffectedRanges(SelectedTrackerLine selectedLines) {
            String activeChangelistId = myProvider.getLocalRequest().getChangelistId();
            PartialLocalLineStatusTracker tracker = getPartialTracker(myProvider.getLocalRequest());
            if (tracker == null) {
                return Collections.emptyList();
            }

            List<VcsRange> ranges = tracker.getRanges();
            if (ranges == null) {
                return Collections.emptyList();
            }

            List<LocalRange> result = new ArrayList<>();
            for (VcsRange range : ranges) {
                LocalRange change = (LocalRange) range;
                if (change.getChangelistId().equals(activeChangelistId) && isSelected(change, selectedLines)) {
                    result.add(change);
                }
            }
            return result;
        }

        private static boolean isSelected(LocalRange range, SelectedTrackerLine selectedLines) {
            BitSet vcsLines = selectedLines.vcsLines();
            BitSet localLines = selectedLines.localLines();
            return vcsLines != null && DiffImplUtil.isSelectedByLine(vcsLines, range.getVcsLine1(), range.getVcsLine2())
                || localLines != null && DiffImplUtil.isSelectedByLine(localLines, range.getLine1(), range.getLine2());
        }

        private static boolean isPartiallySelected(LocalRange range, SelectedTrackerLine selectedLines) {
            if (range.getExclusionState() instanceof RangeExclusionState.Partial) {
                return true;
            }

            BitSet localLines = selectedLines.localLines();
            if (localLines != null && range.getLine1() != range.getLine2()
                && !selectionCovers(localLines, range.getLine1(), range.getLine2())) {
                return true;
            }
            BitSet vcsLines = selectedLines.vcsLines();
            if (vcsLines != null && range.getVcsLine1() != range.getVcsLine2()
                && !selectionCovers(vcsLines, range.getVcsLine1(), range.getVcsLine2())) {
                return true;
            }
            return false;
        }

        private static SelectionState checkPartialSelectionState(LocalRange range, SelectedTrackerLine selectedLines) {
            RangeExclusionState exclusionState = range.getExclusionState();
            if (!(exclusionState instanceof RangeExclusionState.Partial partial)) {
                return new SelectionState(exclusionState.hasExcluded(), exclusionState.hasIncluded());
            }

            boolean[] hasExcluded = new boolean[1];
            boolean[] hasIncluded = new boolean[1];
            BitSet localLines = selectedLines.localLines();
            if (localLines != null) {
                int changeStart = range.getLine1();
                partial.iterateAdditionOffsets((start, end, isIncluded) -> {
                    if (selectionIntersects(localLines, changeStart + start, changeStart + end)) {
                        if (isIncluded) {
                            hasIncluded[0] = true;
                        }
                        else {
                            hasExcluded[0] = true;
                        }
                    }
                });
            }

            BitSet vcsLines = selectedLines.vcsLines();
            if (vcsLines != null) {
                int changeStart = range.getVcsLine1();
                partial.iterateDeletionOffsets((start, end, isIncluded) -> {
                    if (selectionIntersects(vcsLines, changeStart + start, changeStart + end)) {
                        if (isIncluded) {
                            hasIncluded[0] = true;
                        }
                        else {
                            hasExcluded[0] = true;
                        }
                    }
                });
            }

            return new SelectionState(hasExcluded[0], hasIncluded[0]);
        }

        private static boolean selectionCovers(BitSet selection, int startLine, int endLine) {
            return selection.nextClearBit(startLine) >= endLine;
        }

        private static boolean selectionIntersects(BitSet selection, int startLine, int endLine) {
            int nextSetBit = selection.nextSetBit(startLine);
            return nextSetBit != -1 && nextSetBit < endLine;
        }

        private record SelectionState(boolean hasExcluded, boolean hasIncluded) {
        }
    }

    private static BitSet getLocalSelectedLines(List<LocalTrackerChange> changes) {
        BitSet selectedLines = new BitSet();
        for (LocalTrackerChange change : changes) {
            int startLine = change.startLine();
            int endLine = change.endLine();
            selectedLines.set(startLine, startLine == endLine ? startLine + 1 : endLine);
        }
        return selectedLines;
    }

    public static class ExcludeAllCheckboxPanel {
        private final DiffViewerBase myViewer;
        private @Nullable LocalChangeListDiffRequest myLocalRequest;
        private final Button myCheckbox;

        @RequiredUIAccess
        public ExcludeAllCheckboxPanel(DiffViewerBase viewer) {
            myViewer = viewer;

            myCheckbox = Button.create(LocalizeValue.empty(), event -> toggleState());
            myCheckbox.addStyle(ButtonStyle.INPLACE);
            myCheckbox.setIcon(PlatformIconGroup.diffGuttercheckbox());
            myCheckbox.setVisible(false);
        }

        public Component getComponent() {
            return myCheckbox;
        }

        private @Nullable Image getIcon() {
            LocalChangeListDiffRequest localRequest = myLocalRequest;
            PartialLocalLineStatusTracker tracker = localRequest != null ? getPartialTracker(localRequest) : null;
            if (localRequest == null || tracker == null || !tracker.isValid()) {
                return null;
            }

            return switch (tracker.getExcludedFromCommitState(localRequest.getChangelistId())) {
                case ALL_INCLUDED -> PlatformIconGroup.diffGuttercheckboxselected();
                case ALL_EXCLUDED -> PlatformIconGroup.diffGuttercheckbox();
                case PARTIALLY -> PlatformIconGroup.diffGuttercheckboxindeterminate();
                case NO_CHANGES -> null;
            };
        }

        public void init(LocalChangeListDiffRequest localRequest, boolean allowExcludeChangesFromCommit) {
            if (allowExcludeChangesFromCommit) {
                myLocalRequest = localRequest;
            }
        }

        @RequiredUIAccess
        private void toggleState() {
            LocalChangeListDiffRequest localRequest = myLocalRequest;
            PartialLocalLineStatusTracker tracker = localRequest != null ? getPartialTracker(localRequest) : null;
            if (localRequest != null && tracker != null && tracker.isValid()) {
                ExclusionState exclusionState = tracker.getExcludedFromCommitState(localRequest.getChangelistId());
                tracker.setExcludedFromCommit(localRequest.getChangelistId(), exclusionState == ExclusionState.ALL_INCLUDED);
                refresh();
                myViewer.rediff();
            }
        }

        @RequiredUIAccess
        public void refresh() {
            Image icon = getIcon();
            if (icon != null) {
                myCheckbox.setIcon(icon);
                myCheckbox.setVisible(true);
            }
            else {
                myCheckbox.setVisible(false);
            }
        }
    }

    public interface LocalTrackerActionProvider {
        DiffViewerBase getViewer();

        LocalChangeListDiffRequest getLocalRequest();

        boolean isAllowExcludeChangesFromCommit();

        @Nullable List<LocalTrackerChange> getSelectedTrackerChanges(AnActionEvent e);

        @Nullable SelectedTrackerLine getSelectedTrackerLines(AnActionEvent e);
    }

    public record SelectedTrackerLine(@Nullable BitSet vcsLines, @Nullable BitSet localLines) {
    }

    public record LocalTrackerChange(int startLine, int endLine, String changelistId, RangeExclusionState exclusionState) {
    }

    private static @Nullable PartialLocalLineStatusTracker getPartialTracker(LocalChangeListDiffRequest localRequest) {
        return localRequest.getLineStatusTracker() instanceof PartialLocalLineStatusTracker partialTracker ? partialTracker : null;
    }
}
