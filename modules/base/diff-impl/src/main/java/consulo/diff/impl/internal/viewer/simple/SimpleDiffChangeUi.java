// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.diff.impl.internal.viewer.simple;

import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.markup.GutterIconRenderer;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.diff.fragment.DiffFragment;
import consulo.diff.impl.internal.util.DiffDrawUtil;
import consulo.diff.impl.internal.util.DiffGutterRenderer;
import consulo.diff.internal.DiffImplUtil;
import consulo.diff.localize.DiffLocalize;
import consulo.diff.util.Side;
import consulo.diff.util.TextDiffType;
import consulo.externalService.statistic.UsageTrigger;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.ModifiedInputDetails;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.image.Image;
import consulo.util.collection.Lists;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class SimpleDiffChangeUi {
    protected final SimpleDiffViewer myViewer;
    protected final SimpleDiffChange myChange;

    protected final List<RangeHighlighter> myHighlighters = new ArrayList<>();
    protected final List<MyGutterOperation> myOperations = new ArrayList<>();

    public SimpleDiffChangeUi(SimpleDiffViewer viewer, SimpleDiffChange change) {
        myViewer = viewer;
        myChange = change;
    }

    public void installHighlighter(@Nullable SimpleDiffChange previousChange) {
        assert myHighlighters.isEmpty() && myOperations.isEmpty();

        createHighlighter(Side.LEFT);
        createHighlighter(Side.RIGHT);

        List<DiffFragment> innerFragments = myChange.getFragment().getInnerFragments();
        for (DiffFragment fragment : Lists.notNullize(innerFragments)) {
            createInlineHighlighter(fragment, Side.LEFT);
            createInlineHighlighter(fragment, Side.RIGHT);
        }

        createNonSquashedChangesSeparator(previousChange, Side.LEFT);
        createNonSquashedChangesSeparator(previousChange, Side.RIGHT);

        doInstallActionHighlighters();
    }

    public void destroyHighlighter() {
        for (RangeHighlighter highlighter : myHighlighters) {
            highlighter.dispose();
        }
        myHighlighters.clear();

        for (MyGutterOperation operation : myOperations) {
            operation.dispose();
        }
        myOperations.clear();
    }

    protected void doInstallActionHighlighters() {
        if (myChange.isSkipped()) {
            return;
        }

        myOperations.add(createOperation(Side.LEFT));
        myOperations.add(createOperation(Side.RIGHT));
    }

    protected void createHighlighter(Side side) {
        Editor editor = myViewer.getEditor(side);

        TextDiffType type = myChange.getDiffType();
        int startLine = myChange.getStartLine(side);
        int endLine = myChange.getEndLine(side);
        boolean ignored = myChange.getFragment().getInnerFragments() != null;

        myHighlighters.addAll(new DiffDrawUtil.LineHighlighterBuilder(editor, startLine, endLine, type)
            .withIgnored(ignored)
            .withExcludedInEditor(myChange.isSkipped())
            .withExcludedInGutter(myChange.isExcluded())
            .done());
    }

    private void createInlineHighlighter(DiffFragment innerFragment, Side side) {
        if (myChange.isSkipped()) {
            return;
        }

        int start = side.getStartOffset(innerFragment);
        int end = side.getEndOffset(innerFragment);
        TextDiffType type = DiffImplUtil.getDiffType(innerFragment);

        int startOffset = side.getStartOffset(myChange.getFragment());
        start += startOffset;
        end += startOffset;

        Editor editor = myViewer.getEditor(side);
        myHighlighters.addAll(DiffDrawUtil.createInlineHighlighter(editor, start, end, type));
    }

    private void createNonSquashedChangesSeparator(@Nullable SimpleDiffChange previousChange, Side side) {
        if (previousChange == null) {
            return;
        }

        int startLine = myChange.getStartLine(side);
        int endLine = myChange.getEndLine(side);

        int prevStartLine = previousChange.getStartLine(side);
        int prevEndLine = previousChange.getEndLine(side);

        if (startLine == endLine) {
            return;
        }
        if (prevStartLine == prevEndLine) {
            return;
        }
        if (prevEndLine != startLine) {
            return;
        }

        myHighlighters.addAll(DiffDrawUtil.createLineMarker(myViewer.getEditor(side), startLine, TextDiffType.MODIFIED));
    }

    public void updateGutterActions(boolean force) {
        for (MyGutterOperation operation : myOperations) {
            operation.update(force);
        }
    }

    public void invalidate() {
        for (MyGutterOperation operation : myOperations) {
            operation.dispose();
        }
        myOperations.clear();
    }

    //
    // Helpers
    //

    private MyGutterOperation createOperation(Side side) {
        int offset = side.getStartOffset(myChange.getFragment());
        EditorEx editor = myViewer.getEditor(side);
        RangeHighlighter highlighter = editor.getMarkupModel()
            .addRangeHighlighter(offset, offset, HighlighterLayer.ADDITIONAL_SYNTAX, null, HighlighterTargetArea.LINES_IN_RANGE);
        return new MyGutterOperation(side, highlighter);
    }

    protected class MyGutterOperation {
        private final Side mySide;

        private final RangeHighlighter myHighlighter;

        private MyGutterOperation(Side side, RangeHighlighter highlighter) {
            mySide = side;
            myHighlighter = highlighter;

            update(true);
        }

        public void dispose() {
            myHighlighter.dispose();
        }

        public void update(boolean force) {
            if (!force) {
                return;
            }
            if (myHighlighter.isValid()) {
                myHighlighter.setGutterIconRenderer(createRenderer());
            }
        }

        public @Nullable GutterIconRenderer createRenderer() {
            boolean isOtherEditable = DiffImplUtil.isEditable(myViewer.getEditor(mySide.other()));
            if (!isOtherEditable) {
                return null;
            }

            boolean isAppendable = myChange.getDiffType() == TextDiffType.MODIFIED;
            return createApplyRenderer(mySide, isAppendable);
        }
    }

    private @Nullable GutterIconRenderer createApplyRenderer(Side side, boolean appendable) {
        return createIconRenderer(
            side,
            DiffLocalize.actionPresentationDiffAcceptText(),
            DiffImplUtil.getArrowIcon(side),
            e -> {
                if (appendable && isAppendRequested(e)) {
                    UsageTrigger.trigger("diff.SimpleDiffChange.Append");
                    myViewer.appendChange(myChange, side);
                }
                else {
                    myViewer.replaceChange(myChange, side);
                }
            }
        );
    }

    private static boolean isAppendRequested(AnActionEvent e) {
        return e.getInputDetails() instanceof ModifiedInputDetails details && details.withCtrl();
    }

    private @Nullable GutterIconRenderer createIconRenderer(
        Side sourceSide,
        LocalizeValue tooltipText,
        Image icon,
        Consumer<AnActionEvent> perform
    ) {
        if (!DiffImplUtil.isEditable(myViewer.getEditor(sourceSide.other()))) {
            return null;
        }
        return new DiffGutterRenderer(icon, tooltipText) {
            @Override
            @RequiredUIAccess
            protected void performAction(AnActionEvent e) {
                if (!myChange.isValid()) {
                    return;
                }
                DiffImplUtil.newWriteCommand()
                    .project(e.getData(Project.KEY))
                    .document(myViewer.getEditor(sourceSide.other()).getDocument())
                    .name(DiffLocalize.messageReplaceChangeCommand())
                    .run(() -> perform.accept(e));
            }
        };
    }
}
