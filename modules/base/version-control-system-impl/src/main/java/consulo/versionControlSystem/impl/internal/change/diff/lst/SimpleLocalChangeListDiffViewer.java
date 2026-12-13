// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.impl.internal.change.diff.lst;

import consulo.application.Application;
import consulo.application.progress.ProgressIndicator;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.event.EditorMouseEvent;
import consulo.codeEditor.event.EditorMouseEventArea;
import consulo.codeEditor.event.EditorMouseListener;
import consulo.codeEditor.event.EditorMouseMotionListener;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.component.ProcessCanceledException;
import consulo.diff.DiffContext;
import consulo.diff.fragment.LineFragment;
import consulo.diff.impl.internal.util.DiffDrawUtil.LineHighlighterBuilder;
import consulo.diff.impl.internal.util.UnifiedDiffUtil;
import consulo.diff.impl.internal.viewer.DiffNotifications;
import consulo.diff.impl.internal.viewer.simple.SimpleDiffChange;
import consulo.diff.impl.internal.viewer.simple.SimpleDiffChangeUi;
import consulo.diff.impl.internal.viewer.simple.SimpleDiffViewer;
import consulo.diff.internal.DiffImplUtil;
import consulo.diff.util.Range;
import consulo.diff.util.Side;
import consulo.diff.util.TextDiffType;
import consulo.disposer.Disposer;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.layout.DockLayout;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.ExcludeAllCheckboxPanel;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.LocalTrackerActionProvider;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.LocalTrackerChange;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.LocalTrackerDiffHandler;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.LineFragmentData;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.SelectedTrackerLine;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.ToggleableLineRange;
import consulo.versionControlSystem.lineStatus.RangeExclusionState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SimpleLocalChangeListDiffViewer extends SimpleDiffViewer {
    private final LocalChangeListDiffRequest myLocalRequest;

    private final boolean myIsAllowExcludeChangesFromCommit;

    private final LocalTrackerActionProvider myTrackerActionProvider;
    private final ExcludeAllCheckboxPanel myExcludeAllCheckboxPanel;
    private final GutterCheckboxMouseMotionListener myGutterCheckboxMouseMotionListener;

    private final List<RangeHighlighter> myLocalHighlighters = new ArrayList<>();

    @RequiredUIAccess
    public SimpleLocalChangeListDiffViewer(DiffContext context, LocalChangeListDiffRequest localRequest) {
        super(context, localRequest.getRequest());
        myLocalRequest = localRequest;
        myIsAllowExcludeChangesFromCommit = DiffImplUtil.isUserDataFlagSet(LocalChangeListDiffTool.ALLOW_EXCLUDE_FROM_COMMIT, context);

        myTrackerActionProvider = new MyLocalTrackerActionProvider(this, localRequest, myIsAllowExcludeChangesFromCommit);
        myExcludeAllCheckboxPanel = new ExcludeAllCheckboxPanel(this);
        myExcludeAllCheckboxPanel.init(localRequest, myIsAllowExcludeChangesFromCommit);

        LocalTrackerDiffUtil.installTrackerListener(this, localRequest);

        myGutterCheckboxMouseMotionListener = new GutterCheckboxMouseMotionListener();
        myGutterCheckboxMouseMotionListener.install();

        for (AnAction action : LocalTrackerDiffUtil.createTrackerShortcutOnlyActions(myTrackerActionProvider)) {
            UnifiedDiffUtil.registerAction(action, myPanel.getComponent());
        }
    }

    @Override
    @RequiredUIAccess
    protected List<? extends @Nullable Component> createTitles() {
        List<? extends @Nullable Component> titles = super.createTitles();
        assert titles.size() == 2;

        DockLayout titleWithCheckbox = DockLayout.create();
        Component title2 = titles.get(1);
        if (title2 != null) {
            titleWithCheckbox.center(title2);
        }
        titleWithCheckbox.left(myExcludeAllCheckboxPanel.getComponent());

        return Arrays.asList(titles.get(0), titleWithCheckbox);
    }

    @Override
    protected List<AnAction> createEditorPopupChangesActions() {
        List<AnAction> actions = new ArrayList<>(super.createEditorPopupChangesActions());
        actions.addAll(LocalTrackerDiffUtil.createTrackerEditorPopupActions(myTrackerActionProvider));
        return actions;
    }

    @Override
    protected SimpleDiffChangeUi createUi(SimpleDiffChange change) {
        if (change instanceof MySimpleDiffChange mySimpleDiffChange) {
            return new MySimpleDiffChangeUi(this, mySimpleDiffChange);
        }
        return super.createUi(change);
    }

    @Override
    protected LocalizeValue getStatusTextMessage() {
        if (myIsAllowExcludeChangesFromCommit) {
            int totalCount = 0;
            int includedIntoCommitCount = 0;
            int excludedCount = 0;

            for (SimpleDiffChange change : getDiffChanges()) {
                RangeExclusionState exclusionState = change instanceof MySimpleDiffChange mySimpleDiffChange
                    ? mySimpleDiffChange.getExclusionState()
                    : RangeExclusionState.Included.INSTANCE;

                totalCount += exclusionState.countAffectedVisibleChanges(false);
                if (change.isSkipped()) {
                    excludedCount += exclusionState.countAffectedVisibleChanges(false);
                }
                else {
                    includedIntoCommitCount += exclusionState.countAffectedVisibleChanges(true);
                }
            }

            return LocalTrackerDiffUtil.getStatusText(totalCount, includedIntoCommitCount, excludedCount, isContentsEqual());
        }
        return super.getStatusTextMessage();
    }

    private Runnable superComputeDifferences(ProgressIndicator indicator) {
        return super.computeDifferences(indicator);
    }

    @Override
    protected Runnable computeDifferences(ProgressIndicator indicator) {
        return LocalTrackerDiffUtil.computeDifferences(
            myLocalRequest.getLineStatusTracker(),
            getContent1().getDocument(),
            getContent2().getDocument(),
            myLocalRequest.getChangelistId(),
            myIsAllowExcludeChangesFromCommit,
            myTextDiffProvider,
            indicator,
            new MyLocalTrackerDiffHandler(indicator)
        );
    }

    private class MyLocalTrackerDiffHandler implements LocalTrackerDiffHandler {
        private final ProgressIndicator myProgressIndicator;

        private MyLocalTrackerDiffHandler(ProgressIndicator progressIndicator) {
            myProgressIndicator = progressIndicator;
        }

        @Override
        public Runnable done(
            boolean isContentsEqual,
            boolean areVCSBoundedActionsDisabled,
            CharSequence[] texts,
            List<ToggleableLineRange> toggleableLineRanges
        ) {
            List<SimpleDiffChange> changes = new ArrayList<>();

            for (ToggleableLineRange toggleableLineRange : toggleableLineRanges) {
                LineFragmentData data = toggleableLineRange.fragmentData();
                boolean isSkipped = data.isSkipped();
                boolean isExcluded = data.isExcluded(myIsAllowExcludeChangesFromCommit);

                for (LineFragment fragment : toggleableLineRange.fragments()) {
                    changes.add(new MySimpleDiffChange(changes.size(), fragment, isExcluded, isSkipped,
                        data.changelistId(), data.isPartiallyExcluded(), data.exclusionState()
                    ));
                }
            }

            Runnable applyChanges = apply(changes, isContentsEqual);
            Runnable applyGutterExcludeOperations = applyGutterOperations(toggleableLineRanges, areVCSBoundedActionsDisabled);

            return () -> {
                applyChanges.run();
                applyGutterExcludeOperations.run();
            };
        }

        @Override
        public Runnable retryLater() {
            Application.get().invokeLater(() -> scheduleRediff());
            throw new ProcessCanceledException();
        }

        @Override
        public Runnable fallback() {
            return superComputeDifferences(myProgressIndicator);
        }

        @Override
        public Runnable fallbackWithProgress() {
            Runnable callback = superComputeDifferences(myProgressIndicator);
            return () -> {
                callback.run();
                getDiffStatusPanel().setBusy(true);
            };
        }

        @Override
        public Runnable error() {
            return applyNotification(DiffNotifications::createError);
        }
    }

    @Override
    @RequiredUIAccess
    protected void onAfterRediff() {
        super.onAfterRediff();
        myExcludeAllCheckboxPanel.refresh();
    }

    @Override
    @RequiredUIAccess
    protected void clearDiffPresentation() {
        super.clearDiffPresentation();

        for (RangeHighlighter operation : myLocalHighlighters) {
            operation.dispose();
        }
        myLocalHighlighters.clear();

        myGutterCheckboxMouseMotionListener.destroyHoverHighlighter();
    }

    private Runnable applyGutterOperations(List<ToggleableLineRange> toggleableLineRanges, boolean areVCSBoundedActionsDisabled) {
        return () -> {
            if (areVCSBoundedActionsDisabled) {
                return;
            }
            if (myIsAllowExcludeChangesFromCommit) {
                for (ToggleableLineRange toggleableLineRange : toggleableLineRanges) {
                    myLocalHighlighters.addAll(createGutterToggleRenderers(toggleableLineRange));
                }
            }

            if (!myLocalHighlighters.isEmpty()) {
                getEditor1().getGutterComponentEx().revalidateMarkup();
                getEditor2().getGutterComponentEx().revalidateMarkup();
            }
        };
    }

    private List<RangeHighlighter> createGutterToggleRenderers(ToggleableLineRange toggleableLineRange) {
        LineFragmentData fragmentData = toggleableLineRange.fragmentData();
        if (!fragmentData.isFromActiveChangelist()) {
            return Collections.emptyList();
        }

        List<RangeHighlighter> result = new ArrayList<>();
        RangeExclusionState exclusionState = fragmentData.exclusionState();
        if (fragmentData.isPartiallyExcluded()) {
            RangeExclusionState.Partial partialExclusionState = (RangeExclusionState.Partial) exclusionState;
            Range lineRange = toggleableLineRange.lineRange();

            partialExclusionState.iterateDeletionOffsets((start, end, isIncluded) -> {
                for (int i = start; i < end; i++) {
                    result.add(createLineCheckboxToggleHighlighter(i + lineRange.start1(), Side.LEFT, !isIncluded));
                }
            });
            partialExclusionState.iterateAdditionOffsets((start, end, isIncluded) -> {
                for (int i = start; i < end; i++) {
                    result.add(createLineCheckboxToggleHighlighter(i + lineRange.start2(), Side.RIGHT, !isIncluded));
                }
            });
        }
        else {
            result.add(createBlockCheckboxToggleHighlighter(toggleableLineRange));
        }

        if (LocalTrackerDiffUtil.shouldShowToggleAreaThumb(toggleableLineRange)) {
            result.add(createToggleAreaThumb(toggleableLineRange, Side.LEFT));
            result.add(createToggleAreaThumb(toggleableLineRange, Side.RIGHT));
        }

        return result;
    }

    private RangeHighlighter createBlockCheckboxToggleHighlighter(ToggleableLineRange toggleableLineRange) {
        Side side = Side.RIGHT;
        int line = LocalTrackerDiffUtil.getSingleCheckBoxLine(toggleableLineRange, side);
        boolean isExcludedFromCommit = toggleableLineRange.fragmentData().exclusionState() instanceof RangeExclusionState.Excluded;

        return LocalTrackerDiffUtil.createCheckboxToggle(getEditor(side), line, isExcludedFromCommit, () -> {
            LocalTrackerDiffUtil.toggleBlockExclusion(myTrackerActionProvider, line, isExcludedFromCommit);
        });
    }

    private RangeHighlighter createLineCheckboxToggleHighlighter(int line, Side side, boolean isExcludedFromCommit) {
        return LocalTrackerDiffUtil.createCheckboxToggle(getEditor(side), line, isExcludedFromCommit, () -> {
            LocalTrackerDiffUtil.toggleLinePartialExclusion(myTrackerActionProvider, line, side, isExcludedFromCommit);
        });
    }

    private RangeHighlighter createToggleAreaThumb(ToggleableLineRange toggleableLineRange, Side side) {
        EditorEx editor = getEditor(side);
        Range lineRange = toggleableLineRange.lineRange();
        int line1 = side.select(lineRange.start1(), lineRange.start2());
        int line2 = side.select(lineRange.end1(), lineRange.end2());
        boolean isExcludedFromCommit = toggleableLineRange.fragmentData().exclusionState() instanceof RangeExclusionState.Excluded;
        return LocalTrackerDiffUtil.createToggleAreaThumb(editor, line1, line2, () -> {
            LocalTrackerDiffUtil.toggleBlockExclusion(myTrackerActionProvider, lineRange.start1(), isExcludedFromCommit);
        });
    }

    public static class MySimpleDiffChange extends SimpleDiffChange {
        private final String myChangelistId;
        private final boolean myIsPartiallyExcluded;
        private final RangeExclusionState myExclusionState;

        MySimpleDiffChange(
            int index,
            LineFragment fragment,
            boolean isExcluded,
            boolean isSkipped,
            String changelistId,
            boolean isPartiallyExcluded,
            RangeExclusionState exclusionState
        ) {
            super(index, fragment, isExcluded, isSkipped);
            myChangelistId = changelistId;
            myIsPartiallyExcluded = isPartiallyExcluded;
            myExclusionState = exclusionState;
        }

        public String getChangelistId() {
            return myChangelistId;
        }

        public boolean isPartiallyExcluded() {
            return myIsPartiallyExcluded;
        }

        public RangeExclusionState getExclusionState() {
            return myExclusionState;
        }
    }

    private static class MySimpleDiffChangeUi extends SimpleDiffChangeUi {
        private final SimpleLocalChangeListDiffViewer myLocalViewer;
        private final MySimpleDiffChange myLocalChange;

        private MySimpleDiffChangeUi(SimpleLocalChangeListDiffViewer viewer, MySimpleDiffChange change) {
            super(viewer, change);
            myLocalViewer = viewer;
            myLocalChange = change;
        }

        @Override
        public void installHighlighter(@Nullable SimpleDiffChange previousChange) {
            if (myLocalChange.isPartiallyExcluded() && myLocalViewer.myIsAllowExcludeChangesFromCommit) {
                assert myHighlighters.isEmpty() && myOperations.isEmpty();

                int changeStart1 = myLocalChange.getStartLine(Side.LEFT);
                int changeStart2 = myLocalChange.getStartLine(Side.RIGHT);

                RangeExclusionState.Partial exclusionState = (RangeExclusionState.Partial) myLocalChange.getExclusionState();
                exclusionState.iterateDeletionOffsets((start, end, isIncluded) -> {
                    myHighlighters.addAll(
                        new LineHighlighterBuilder(myLocalViewer.getEditor(Side.LEFT),
                            start + changeStart1,
                            end + changeStart1,
                            TextDiffType.DELETED
                        )
                            .withExcludedInEditor(myLocalChange.isSkipped())
                            .withExcludedInGutter(!isIncluded)
                            .done());
                });
                exclusionState.iterateAdditionOffsets((start, end, isIncluded) -> {
                    myHighlighters.addAll(
                        new LineHighlighterBuilder(myLocalViewer.getEditor(Side.RIGHT),
                            start + changeStart2,
                            end + changeStart2,
                            TextDiffType.INSERTED
                        )
                            .withExcludedInEditor(myLocalChange.isSkipped())
                            .withExcludedInGutter(!isIncluded)
                            .done());
                });

                if (exclusionState.getDeletionsCount() == 0) {
                    myHighlighters.addAll(
                        new LineHighlighterBuilder(myLocalViewer.getEditor(Side.LEFT),
                            changeStart1,
                            changeStart1,
                            TextDiffType.INSERTED
                        )
                            .withExcludedInEditor(myLocalChange.isSkipped())
                            .withExcludedInGutter(false)
                            .done());
                }
                if (exclusionState.getAdditionsCount() == 0) {
                    myHighlighters.addAll(
                        new LineHighlighterBuilder(myLocalViewer.getEditor(Side.RIGHT),
                            changeStart2,
                            changeStart2,
                            TextDiffType.DELETED
                        )
                            .withExcludedInEditor(myLocalChange.isSkipped())
                            .withExcludedInGutter(false)
                            .done());
                }

                // do not draw ">>"
                // doInstallActionHighlighters();
            }
            else {
                super.installHighlighter(previousChange);
            }
        }
    }

    private static class MyLocalTrackerActionProvider implements LocalTrackerActionProvider {
        private final SimpleLocalChangeListDiffViewer myViewer;
        private final LocalChangeListDiffRequest myLocalRequest;
        private final boolean myAllowExcludeChangesFromCommit;

        private MyLocalTrackerActionProvider(
            SimpleLocalChangeListDiffViewer viewer,
            LocalChangeListDiffRequest localRequest,
            boolean allowExcludeChangesFromCommit
        ) {
            myViewer = viewer;
            myLocalRequest = localRequest;
            myAllowExcludeChangesFromCommit = allowExcludeChangesFromCommit;
        }

        @Override
        public SimpleLocalChangeListDiffViewer getViewer() {
            return myViewer;
        }

        @Override
        public LocalChangeListDiffRequest getLocalRequest() {
            return myLocalRequest;
        }

        @Override
        public boolean isAllowExcludeChangesFromCommit() {
            return myAllowExcludeChangesFromCommit;
        }

        @Override
        @RequiredUIAccess
        public @Nullable List<LocalTrackerChange> getSelectedTrackerChanges(AnActionEvent e) {
            Editor editor = e.getData(Editor.KEY);
            Side side = Side.fromValue(myViewer.getEditors(), editor);
            if (side == null) {
                return null;
            }

            List<LocalTrackerChange> result = new ArrayList<>();
            for (SimpleDiffChange change : myViewer.getSelectedChanges(side)) {
                if (change instanceof MySimpleDiffChange myChange) {
                    result.add(new LocalTrackerChange(
                        myChange.getStartLine(Side.RIGHT),
                        myChange.getEndLine(Side.RIGHT),
                        myChange.getChangelistId(),
                        myChange.getExclusionState()
                    ));
                }
            }
            return result;
        }

        @Override
        @RequiredUIAccess
        public @Nullable SelectedTrackerLine getSelectedTrackerLines(AnActionEvent e) {
            Editor editor = e.getData(Editor.KEY);
            Side side = Side.fromValue(myViewer.getEditors(), editor);
            if (editor == null || side == null) {
                return null;
            }

            BitSet selectedLines = DiffImplUtil.getSelectedLines(editor);
            if (side.isLeft()) {
                return new SelectedTrackerLine(selectedLines, null);
            }
            else {
                return new SelectedTrackerLine(null, selectedLines);
            }
        }
    }

    private class GutterCheckboxMouseMotionListener {
        private @Nullable RangeHighlighter myHighlighter;

        @RequiredUIAccess
        public void install() {
            for (Side side : Side.values()) {
                MyGutterMouseListener listener = new MyGutterMouseListener(side);
                EditorEx editor = getEditor(side);
                editor.addEditorMouseListener(listener, SimpleLocalChangeListDiffViewer.this);
                editor.addEditorMouseMotionListener(listener);
                Disposer.register(SimpleLocalChangeListDiffViewer.this, () -> editor.removeEditorMouseMotionListener(listener));
            }
        }

        public void destroyHoverHighlighter() {
            RangeHighlighter highlighter = myHighlighter;
            if (highlighter != null) {
                highlighter.dispose();
                myHighlighter = null;
            }
        }

        @RequiredUIAccess
        private void updateHoverHighlighter(Side side, int line) {
            MySimpleDiffChange change = null;
            for (SimpleDiffChange it : getDiffChanges()) {
                if (it.getStartLine(side) <= line && it.getEndLine(side) > line) {
                    change = it instanceof MySimpleDiffChange myChange ? myChange : null;
                    break;
                }
            }

            if (change == null
                || change.isPartiallyExcluded()
                || !myLocalRequest.getChangelistId().equals(change.getChangelistId())) {
                destroyHoverHighlighter();
                return;
            }

            EditorEx editor = getEditor(side);
            if (LocalTrackerDiffUtil.hasIconHighlighters(myProject, editor, line)) {
                RangeHighlighter highlighter = myHighlighter;
                if (highlighter != null && editor.getDocument().getLineNumber(highlighter.getStartOffset()) != line) {
                    destroyHoverHighlighter();
                }
                return;
            }

            destroyHoverHighlighter();

            boolean isExcludedFromCommit = change.getExclusionState() instanceof RangeExclusionState.Excluded;
            myHighlighter = LocalTrackerDiffUtil.createCheckboxToggle(editor, line, isExcludedFromCommit, () -> {
                LocalTrackerDiffUtil.toggleLinePartialExclusion(myTrackerActionProvider, line, side, isExcludedFromCommit);
                destroyHoverHighlighter();
            });
        }

        private class MyGutterMouseListener implements EditorMouseListener, EditorMouseMotionListener {
            private final Side mySide;

            private MyGutterMouseListener(Side side) {
                mySide = side;
            }

            @Override
            @RequiredUIAccess
            public void mouseMoved(EditorMouseEvent e) {
                if (!myIsAllowExcludeChangesFromCommit || myTextDiffProvider.noFitnessForParticularPurposePromised()) {
                    destroyHoverHighlighter();
                    return;
                }

                if (e.getArea() != EditorMouseEventArea.LINE_MARKERS_AREA) {
                    destroyHoverHighlighter();
                    return;
                }

                updateHoverHighlighter(mySide, e.getLogicalPosition().line);
            }

            @Override
            public void mouseExited(EditorMouseEvent e) {
                destroyHoverHighlighter();
            }
        }
    }
}
