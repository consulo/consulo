// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.diff.impl.internal.fragment;

import consulo.application.AllIcons;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.markup.GutterIconRenderer;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.diff.impl.internal.util.DiffDrawUtil;
import consulo.diff.impl.internal.util.DiffGutterRenderer;
import consulo.diff.internal.DiffImplUtil;
import consulo.diff.localize.DiffLocalize;
import consulo.diff.util.Side;
import consulo.document.Document;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class UnifiedDiffChangeUi {
    protected final UnifiedDiffViewer myViewer;
    protected final EditorEx myEditor;
    protected final UnifiedDiffChange myChange;

    protected final List<RangeHighlighter> myHighlighters = new ArrayList<>();
    protected final List<MyGutterOperation> myOperations = new ArrayList<>();

    public UnifiedDiffChangeUi(UnifiedDiffViewer viewer, UnifiedDiffChange change) {
        myViewer = viewer;
        myEditor = viewer.getEditor();
        myChange = change;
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

    @RequiredUIAccess
    public void installHighlighter() {
        assert myHighlighters.isEmpty() && myOperations.isEmpty();

        doInstallHighlighters();
        doInstallActionHighlighters();
    }

    @RequiredUIAccess
    protected void doInstallActionHighlighters() {
        if (myChange.isSkipped()) {
            return;
        }

        boolean leftEditable = myViewer.isEditable(Side.LEFT, false);
        boolean rightEditable = myViewer.isEditable(Side.RIGHT, false);

        if (rightEditable) {
            myOperations.add(createAcceptOperation(Side.LEFT));
        }
        if (leftEditable) {
            myOperations.add(createAcceptOperation(Side.RIGHT));
        }
    }

    private void doInstallHighlighters() {
        myHighlighters.addAll(DiffDrawUtil.createUnifiedChunkHighlighters(
            myEditor,
            myChange.getDeletedRange(),
            myChange.getInsertedRange(),
            myChange.isExcluded(),
            myChange.isSkipped(),
            myChange.getLineFragment().getInnerFragments()
        ));
    }

    //
    // Gutter
    //

    @RequiredUIAccess
    public void updateGutterActions() {
        for (MyGutterOperation operation : myOperations) {
            operation.update();
        }
    }

    @RequiredUIAccess
    private MyGutterOperation createAcceptOperation(Side sourceSide) {
        int offset = myEditor.getDocument().getLineStartOffset(myChange.getLine1());
        RangeHighlighter highlighter = myEditor.getMarkupModel()
            .addRangeHighlighter(offset, offset, HighlighterLayer.ADDITIONAL_SYNTAX, null, HighlighterTargetArea.LINES_IN_RANGE);
        return new MyGutterOperation(sourceSide, highlighter);
    }

    protected class MyGutterOperation {
        private final Side mySide;
        private final RangeHighlighter myHighlighter;

        @RequiredUIAccess
        private MyGutterOperation(Side sourceSide, RangeHighlighter highlighter) {
            mySide = sourceSide;
            myHighlighter = highlighter;

            update();
        }

        public void dispose() {
            myHighlighter.dispose();
        }

        @RequiredUIAccess
        public void update() {
            if (myHighlighter.isValid()) {
                myHighlighter.setGutterIconRenderer(createRenderer());
            }
        }

        @RequiredUIAccess
        private @Nullable GutterIconRenderer createRenderer() {
            if (myViewer.isStateIsOutOfDate()) {
                return null;
            }
            if (!myViewer.isEditable(mySide.other(), true)) {
                return null;
            }

            LocalizeValue text = mySide.isLeft()
                ? DiffLocalize.actionPresentationDiffRevertText()
                : DiffLocalize.actionPresentationDiffAcceptText();
            Image icon = mySide.selectNotNull(AllIcons.Diff.Remove, AllIcons.Actions.Checked);

            return createIconRenderer(mySide, text, icon);
        }
    }

    private GutterIconRenderer createIconRenderer(Side sourceSide, LocalizeValue tooltipText, Image icon) {
        return new DiffGutterRenderer(icon, tooltipText) {
            @Override
            @RequiredUIAccess
            protected void performAction(AnActionEvent e) {
                if (myViewer.isStateIsOutOfDate()) {
                    return;
                }
                if (!myViewer.isEditable(sourceSide.other(), true)) {
                    return;
                }

                Project project = e.getData(Project.KEY);
                Document document = myViewer.getDocument(sourceSide.other());

                DiffImplUtil.newWriteCommand()
                    .project(project)
                    .document(document)
                    .name(DiffLocalize.messageReplaceChangeCommand())
                    .run(() -> {
                        myViewer.replaceChange(myChange, sourceSide);
                        myViewer.scheduleRediff();
                    });
                // applyChange() will schedule rediff, but we want to try to do it in sync
                // and we can't do it inside write action
                myViewer.rediff();
            }
        };
    }
}
