// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.impl.internal.change.diff.lst;

import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.progress.ProgressIndicator;
import consulo.codeEditor.event.EditorMouseEvent;
import consulo.codeEditor.event.EditorMouseEventArea;
import consulo.codeEditor.event.EditorMouseListener;
import consulo.codeEditor.event.EditorMouseMotionListener;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.component.ProcessCanceledException;
import consulo.diff.DiffContext;
import consulo.diff.fragment.LineFragment;
import consulo.diff.impl.internal.fragment.HighlightRange;
import consulo.diff.impl.internal.fragment.UnifiedDiffChange;
import consulo.diff.impl.internal.fragment.UnifiedDiffChangeUi;
import consulo.diff.impl.internal.fragment.UnifiedDiffState;
import consulo.diff.impl.internal.fragment.UnifiedDiffViewer;
import consulo.diff.impl.internal.fragment.UnifiedFragmentBuilder;
import consulo.diff.impl.internal.util.DiffDrawUtil.LineHighlighterBuilder;
import consulo.diff.impl.internal.util.UnifiedDiffUtil;
import consulo.diff.internal.DiffImplUtil;
import consulo.diff.internal.LineNumberConvertor;
import consulo.diff.util.LineRange;
import consulo.diff.util.Range;
import consulo.diff.util.Side;
import consulo.diff.util.TextDiffType;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.layout.DockLayout;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.ExcludeAllCheckboxPanel;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.LineFragmentData;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.LocalTrackerActionProvider;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.LocalTrackerChange;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.LocalTrackerDiffHandler;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.SelectedTrackerLine;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalTrackerDiffUtil.ToggleableLineRange;
import consulo.versionControlSystem.lineStatus.RangeExclusionState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;

public class UnifiedLocalChangeListDiffViewer extends UnifiedDiffViewer {
    private final LocalChangeListDiffRequest myLocalRequest;

    private final boolean myIsAllowExcludeChangesFromCommit;

    private final LocalTrackerActionProvider myTrackerActionProvider;
    private final ExcludeAllCheckboxPanel myExcludeAllCheckboxPanel;
    private final GutterCheckboxMouseMotionListener myGutterCheckboxMouseMotionListener;

    private final List<RangeHighlighter> myViewerHighlighters = new ArrayList<>();

    @RequiredUIAccess
    public UnifiedLocalChangeListDiffViewer(DiffContext context, LocalChangeListDiffRequest localRequest) {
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
    protected @Nullable Component createTitles() {
        Component titles = super.createTitles();

        DockLayout titleWithCheckbox = DockLayout.create();
        if (titles != null) {
            titleWithCheckbox.center(titles);
        }
        titleWithCheckbox.left(myExcludeAllCheckboxPanel.getComponent());
        return titleWithCheckbox;
    }

    @Override
    protected List<AnAction> createEditorPopupChangesActions() {
        List<AnAction> actions = new ArrayList<>(super.createEditorPopupChangesActions());
        actions.addAll(LocalTrackerDiffUtil.createTrackerEditorPopupActions(myTrackerActionProvider));
        return actions;
    }

    @Override
    protected UnifiedDiffChangeUi createUi(UnifiedDiffChange change) {
        if (change instanceof MyUnifiedDiffChange myChange) {
            return new MyUnifiedDiffChangeUi(this, myChange);
        }
        return super.createUi(change);
    }

    @Override
    protected LocalizeValue getStatusTextMessage() {
        List<UnifiedDiffChange> allChanges = getDiffChanges();
        if (myIsAllowExcludeChangesFromCommit && allChanges != null) {
            int totalCount = 0;
            int includedIntoCommitCount = 0;
            int excludedCount = 0;

            for (UnifiedDiffChange change : allChanges) {
                RangeExclusionState exclusionState = change instanceof MyUnifiedDiffChange myChange
                    ? myChange.getExclusionState()
                    : RangeExclusionState.Included.INSTANCE;

                totalCount += exclusionState.countAffectedVisibleChanges(false);
                if (change.isSkipped()) {
                    excludedCount += exclusionState.countAffectedVisibleChanges(false);
                }
                else {
                    includedIntoCommitCount += exclusionState.countAffectedVisibleChanges(true);
                }
            }

            return LocalTrackerDiffUtil.getStatusText(totalCount, includedIntoCommitCount, excludedCount, myModel.isContentsEqual());
        }

        return super.getStatusTextMessage();
    }

    private Runnable superComputeDifferences(ProgressIndicator indicator) {
        return super.computeDifferences(indicator);
    }

    @Override
    protected Runnable computeDifferences(ProgressIndicator indicator) {
        Document document1 = getContent1().getDocument();
        Document document2 = getContent2().getDocument();

        return LocalTrackerDiffUtil.computeDifferences(
            myLocalRequest.getLineStatusTracker(),
            document1,
            document2,
            myLocalRequest.getChangelistId(),
            myIsAllowExcludeChangesFromCommit,
            myTextDiffProvider,
            indicator,
            new MyLocalTrackerDiffHandler(document1, document2, indicator)
        );
    }

    private class MyLocalTrackerDiffHandler implements LocalTrackerDiffHandler {
        private final Document myDocument1;
        private final Document myDocument2;
        private final ProgressIndicator myProgressIndicator;

        private MyLocalTrackerDiffHandler(Document document1, Document document2, ProgressIndicator progressIndicator) {
            myDocument1 = document1;
            myDocument2 = document2;
            myProgressIndicator = progressIndicator;
        }

        @Override
        public Runnable done(
            boolean isContentsEqual,
            boolean areVCSBoundedActionsDisabled,
            CharSequence[] texts,
            List<ToggleableLineRange> toggleableLineRanges
        ) {
            UnifiedLocalFragmentBuilder.LocalUnifiedDiffState builder = ReadAction.compute(() -> {
                myProgressIndicator.checkCanceled();
                return new UnifiedLocalFragmentBuilder(myDocument1, myDocument2, myMasterSide, myIsAllowExcludeChangesFromCommit)
                    .exec(toggleableLineRanges);
            });

            Runnable applyChanges = apply(builder, texts, myProgressIndicator);
            Runnable applyGutterExcludeOperations = applyGutterOperations(builder, toggleableLineRanges, areVCSBoundedActionsDisabled);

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
            return applyErrorNotification();
        }
    }

    public static class UnifiedLocalFragmentBuilder extends UnifiedFragmentBuilder {
        private final boolean myAllowExcludeChangesFromCommit;
        private final List<ToggleRangeArea> myRangeAreas = new ArrayList<>();

        public UnifiedLocalFragmentBuilder(
            Document document1,
            Document document2,
            Side masterSide,
            boolean allowExcludeChangesFromCommit
        ) {
            super(document1, document2, masterSide);
            myAllowExcludeChangesFromCommit = allowExcludeChangesFromCommit;
        }

        public boolean isAllowExcludeChangesFromCommit() {
            return myAllowExcludeChangesFromCommit;
        }

        public LocalUnifiedDiffState exec(List<ToggleableLineRange> toggleableLineRanges) {
            for (ToggleableLineRange toggleableRange : toggleableLineRanges) {
                LineFragmentData data = toggleableRange.fragmentData();
                Range lineRange = toggleableRange.lineRange();
                boolean isSkipped = data.isSkipped();
                boolean isExcluded = data.isExcluded(myAllowExcludeChangesFromCommit);

                int rangeStart = processEquals(lineRange.start1() - 1, lineRange.start2() - 1);
                for (LineFragment fragment : toggleableRange.fragments()) {
                    BlockLineRange blockLineRange = processChanged(asLineRange(fragment));

                    MyUnifiedDiffChange change = new MyUnifiedDiffChange(
                        blockLineRange.blockStart, blockLineRange.insertedStart, blockLineRange.blockEnd,
                        fragment, isExcluded, isSkipped,
                        data.changelistId(), data.isPartiallyExcluded(), data.exclusionState()
                    );
                    reportChange(change);
                }
                int rangeEnd = processEquals(lineRange.end1() - 1, lineRange.end2() - 1);

                myRangeAreas.add(new ToggleRangeArea(rangeStart, rangeEnd));
            }
            finishDocuments();

            return new LocalUnifiedDiffState(
                myMasterSide, myTextBuilder, myChanges, myRanges,
                myConvertorBuilder.build(),
                myChangedLines, myRangeAreas
            );
        }

        public static class LocalUnifiedDiffState extends UnifiedDiffState {
            private final List<ToggleRangeArea> myRangeAreas;

            public LocalUnifiedDiffState(
                Side masterSide,
                CharSequence text,
                List<UnifiedDiffChange> changes,
                List<HighlightRange> ranges,
                LineNumberConvertor convertor,
                List<LineRange> changedLines,
                List<ToggleRangeArea> rangeAreas
            ) {
                super(masterSide, text, changes, ranges, convertor, changedLines);
                myRangeAreas = rangeAreas;
            }

            public List<ToggleRangeArea> getRangeAreas() {
                return myRangeAreas;
            }
        }

        /**
         * Affected lines in myEditor, even if change is fully ignored.
         */
        public record ToggleRangeArea(int line1, int line2) {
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

        for (RangeHighlighter operation : myViewerHighlighters) {
            operation.dispose();
        }
        myViewerHighlighters.clear();

        myGutterCheckboxMouseMotionListener.destroyHoverHighlighter();
    }

    private Runnable applyGutterOperations(
        UnifiedLocalFragmentBuilder.LocalUnifiedDiffState builder,
        List<ToggleableLineRange> toggleableLineRanges,
        boolean areGutterIconsEnabled
    ) {
        return () -> {
            if (areGutterIconsEnabled) {
                return;
            }
            for (int index = 0; index < toggleableLineRanges.size(); index++) {
                ToggleableLineRange toggleableLineRange = toggleableLineRanges.get(index);
                UnifiedLocalFragmentBuilder.ToggleRangeArea rangeArea = builder.getRangeAreas().get(index);
                if (myIsAllowExcludeChangesFromCommit) {
                    myViewerHighlighters.addAll(createGutterToggleRenderers(builder, toggleableLineRange, rangeArea));
                }
            }

            if (!myViewerHighlighters.isEmpty()) {
                getEditor().getGutterComponentEx().revalidateMarkup();
            }
        };
    }

    private List<RangeHighlighter> createGutterToggleRenderers(
        UnifiedLocalFragmentBuilder.LocalUnifiedDiffState builder,
        ToggleableLineRange toggleableLineRange,
        UnifiedLocalFragmentBuilder.ToggleRangeArea rangeArea
    ) {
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
                    result.add(createLineCheckboxToggleHighlighter(builder, i + lineRange.start1(), Side.LEFT, !isIncluded));
                }
            });
            partialExclusionState.iterateAdditionOffsets((start, end, isIncluded) -> {
                for (int i = start; i < end; i++) {
                    result.add(createLineCheckboxToggleHighlighter(builder, i + lineRange.start2(), Side.RIGHT, !isIncluded));
                }
            });
        }
        else {
            result.add(createBlockCheckboxToggleHighlighter(builder, toggleableLineRange));
        }

        if (LocalTrackerDiffUtil.shouldShowToggleAreaThumb(toggleableLineRange)) {
            RangeHighlighter thumb = createToggleAreaThumb(toggleableLineRange, rangeArea);
            if (thumb != null) {
                result.add(thumb);
            }
        }
        return result;
    }

    private RangeHighlighter createBlockCheckboxToggleHighlighter(
        UnifiedLocalFragmentBuilder.LocalUnifiedDiffState builder,
        ToggleableLineRange toggleableLineRange
    ) {
        Side side = Side.RIGHT;
        int line = LocalTrackerDiffUtil.getSingleCheckBoxLine(toggleableLineRange, side);
        boolean isExcludedFromCommit = toggleableLineRange.fragmentData().exclusionState() instanceof RangeExclusionState.Excluded;

        int editorLine = convertApproximateInv(builder.getConvertor(), side, line);

        return LocalTrackerDiffUtil.createCheckboxToggle(getEditor(), editorLine, isExcludedFromCommit, () -> {
            LocalTrackerDiffUtil.toggleBlockExclusion(myTrackerActionProvider, line, isExcludedFromCommit);
        });
    }

    private RangeHighlighter createLineCheckboxToggleHighlighter(
        UnifiedLocalFragmentBuilder.LocalUnifiedDiffState builder,
        int line,
        Side side,
        boolean isExcludedFromCommit
    ) {
        int editorLine = convertApproximateInv(builder.getConvertor(), side, line);

        return LocalTrackerDiffUtil.createCheckboxToggle(getEditor(), editorLine, isExcludedFromCommit, () -> {
            LocalTrackerDiffUtil.toggleLinePartialExclusion(myTrackerActionProvider, line, side, isExcludedFromCommit);
        });
    }

    private static int convertApproximateInv(LineNumberConvertor lineConvertor, Side side, int line) {
        return side.isLeft() ? lineConvertor.convertApproximateInv1(line) : lineConvertor.convertApproximateInv2(line);
    }

    private @Nullable RangeHighlighter createToggleAreaThumb(
        ToggleableLineRange toggleableLineRange,
        UnifiedLocalFragmentBuilder.ToggleRangeArea rangeArea
    ) {
        int line1 = rangeArea.line1();
        int line2 = rangeArea.line2();
        if (line1 < 0 || line2 < 0 || line2 < line1 || line2 > DiffImplUtil.getLineCount(myDocument)) {
            LOG.warn("Failed to show toggle area thumb");
            return null;
        }

        int localDocumentLine = toggleableLineRange.lineRange().start1();
        boolean isExcludedFromCommit = toggleableLineRange.fragmentData().exclusionState() instanceof RangeExclusionState.Excluded;
        return LocalTrackerDiffUtil.createToggleAreaThumb(getEditor(), line1, line2, () -> {
            LocalTrackerDiffUtil.toggleBlockExclusion(myTrackerActionProvider, localDocumentLine, isExcludedFromCommit);
        });
    }

    public static class MyUnifiedDiffChange extends UnifiedDiffChange {
        private final String myChangelistId;
        private final boolean myIsPartiallyExcluded;
        private final RangeExclusionState myExclusionState;

        public MyUnifiedDiffChange(
            int blockStart,
            int insertedStart,
            int blockEnd,
            LineFragment lineFragment,
            boolean isExcluded,
            boolean isSkipped,
            String changelistId,
            boolean isPartiallyExcluded,
            RangeExclusionState exclusionState
        ) {
            super(blockStart, insertedStart, blockEnd, lineFragment, isExcluded, isSkipped);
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

    private static class MyUnifiedDiffChangeUi extends UnifiedDiffChangeUi {
        private final UnifiedLocalChangeListDiffViewer myLocalViewer;
        private final MyUnifiedDiffChange myLocalChange;

        private MyUnifiedDiffChangeUi(UnifiedLocalChangeListDiffViewer viewer, MyUnifiedDiffChange change) {
            super(viewer, change);
            myLocalViewer = viewer;
            myLocalChange = change;
        }

        @Override
        @RequiredUIAccess
        public void installHighlighter() {
            if (myLocalChange.isPartiallyExcluded() && myLocalViewer.myIsAllowExcludeChangesFromCommit) {
                assert myHighlighters.isEmpty() && myOperations.isEmpty();

                int deletionStart = myLocalChange.getDeletedRange().start();
                int additionStart = myLocalChange.getInsertedRange().start();

                RangeExclusionState.Partial exclusionState = (RangeExclusionState.Partial) myLocalChange.getExclusionState();
                exclusionState.iterateDeletionOffsets((start, end, isIncluded) -> {
                    myHighlighters.addAll(
                        new LineHighlighterBuilder(myEditor,
                            start + deletionStart,
                            end + deletionStart,
                            TextDiffType.DELETED
                        )
                            .withExcludedInEditor(myLocalChange.isSkipped())
                            .withExcludedInGutter(!isIncluded)
                            .done());
                });
                exclusionState.iterateAdditionOffsets((start, end, isIncluded) -> {
                    myHighlighters.addAll(
                        new LineHighlighterBuilder(myEditor,
                            start + additionStart,
                            end + additionStart,
                            TextDiffType.INSERTED
                        )
                            .withExcludedInEditor(myLocalChange.isSkipped())
                            .withExcludedInGutter(!isIncluded)
                            .done());
                });

                // do not draw ">>"
                // doInstallActionHighlighters();
            }
            else {
                super.installHighlighter();
            }
        }
    }

    private static class MyLocalTrackerActionProvider implements LocalTrackerActionProvider {
        private final UnifiedLocalChangeListDiffViewer myViewer;
        private final LocalChangeListDiffRequest myLocalRequest;
        private final boolean myAllowExcludeChangesFromCommit;

        private MyLocalTrackerActionProvider(
            UnifiedLocalChangeListDiffViewer viewer,
            LocalChangeListDiffRequest localRequest,
            boolean allowExcludeChangesFromCommit
        ) {
            myViewer = viewer;
            myLocalRequest = localRequest;
            myAllowExcludeChangesFromCommit = allowExcludeChangesFromCommit;
        }

        @Override
        public UnifiedLocalChangeListDiffViewer getViewer() {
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
            if (!myViewer.isContentGood()) {
                return null;
            }

            List<LocalTrackerChange> result = new ArrayList<>();
            for (UnifiedDiffChange change : myViewer.getSelectedChanges()) {
                if (change instanceof MyUnifiedDiffChange myChange) {
                    result.add(new LocalTrackerChange(
                        myViewer.transferLineFromOneside(Side.RIGHT, myChange.getLine1()),
                        myViewer.transferLineFromOneside(Side.RIGHT, myChange.getLine2()),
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
            if (!myViewer.isContentGood()) {
                return null;
            }

            BitSet deletions = new BitSet();
            BitSet additions = new BitSet();
            DiffImplUtil.getSelectedLines(myViewer.getEditor()).stream().forEach(line -> {
                int line1 = myViewer.transferLineFromOnesideStrict(Side.LEFT, line);
                if (line1 != -1) {
                    deletions.set(line1);
                }
                int line2 = myViewer.transferLineFromOnesideStrict(Side.RIGHT, line);
                if (line2 != -1) {
                    additions.set(line2);
                }
            });

            return new SelectedTrackerLine(deletions, additions);
        }
    }

    private class GutterCheckboxMouseMotionListener {
        private @Nullable RangeHighlighter myHighlighter;

        @RequiredUIAccess
        public void install() {
            MyGutterMouseListener listener = new MyGutterMouseListener();
            myEditor.addEditorMouseListener(listener, UnifiedLocalChangeListDiffViewer.this);
            myEditor.addEditorMouseMotionListener(listener);
            Disposer.register(UnifiedLocalChangeListDiffViewer.this, () -> myEditor.removeEditorMouseMotionListener(listener));
        }

        public void destroyHoverHighlighter() {
            RangeHighlighter highlighter = myHighlighter;
            if (highlighter != null) {
                highlighter.dispose();
                myHighlighter = null;
            }
        }

        @RequiredUIAccess
        private void updateHoverHighlighter(int editorLine) {
            List<UnifiedDiffChange> changes = getDiffChanges();
            if (changes == null) {
                destroyHoverHighlighter();
                return;
            }

            MyUnifiedDiffChange change = null;
            for (UnifiedDiffChange it : changes) {
                if (it.getLine1() <= editorLine && it.getLine2() > editorLine) {
                    change = it instanceof MyUnifiedDiffChange myChange ? myChange : null;
                    break;
                }
            }

            if (change == null
                || change.isPartiallyExcluded()
                || !myLocalRequest.getChangelistId().equals(change.getChangelistId())) {
                destroyHoverHighlighter();
                return;
            }

            int rightLine = transferLineFromOnesideStrict(Side.RIGHT, editorLine);
            int leftLine = transferLineFromOnesideStrict(Side.LEFT, editorLine);

            int line;
            Side side;
            if (rightLine != -1) {
                line = rightLine;
                side = Side.RIGHT;
            }
            else if (leftLine != -1) {
                line = leftLine;
                side = Side.LEFT;
            }
            else {
                destroyHoverHighlighter();
                return;
            }

            if (LocalTrackerDiffUtil.hasIconHighlighters(myProject, myEditor, editorLine)) {
                RangeHighlighter highlighter = myHighlighter;
                if (highlighter != null && myEditor.getDocument().getLineNumber(highlighter.getStartOffset()) != editorLine) {
                    destroyHoverHighlighter();
                }
                return;
            }

            destroyHoverHighlighter();

            boolean isExcludedFromCommit = change.getExclusionState() instanceof RangeExclusionState.Excluded;
            myHighlighter = LocalTrackerDiffUtil.createCheckboxToggle(myEditor, editorLine, isExcludedFromCommit, () -> {
                LocalTrackerDiffUtil.toggleLinePartialExclusion(myTrackerActionProvider, line, side, isExcludedFromCommit);
                destroyHoverHighlighter();
            });
        }

        private class MyGutterMouseListener implements EditorMouseListener, EditorMouseMotionListener {
            @Override
            @RequiredUIAccess
            public void mouseMoved(EditorMouseEvent e) {
                if (!myIsAllowExcludeChangesFromCommit) {
                    destroyHoverHighlighter();
                    return;
                }

                if (e.getArea() != EditorMouseEventArea.LINE_MARKERS_AREA) {
                    destroyHoverHighlighter();
                    return;
                }

                updateHoverHighlighter(e.getLogicalPosition().line);
            }

            @Override
            public void mouseExited(EditorMouseEvent e) {
                destroyHoverHighlighter();
            }
        }
    }
}
