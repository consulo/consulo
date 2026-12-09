// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.codeEditor.impl;

import consulo.codeEditor.ContentInlayRenderer;
import consulo.codeEditor.EditorCustomElementRenderer;
import consulo.codeEditor.Inlay;
import consulo.codeEditor.InlayProperties;
import consulo.codeEditor.VisualPosition;
import consulo.document.event.DocumentEvent;
import consulo.document.impl.RangeMarkerTree;
import consulo.document.util.DocumentUtil;
import consulo.util.dataholder.Key;

import java.awt.*;
import java.util.List;

public class InlineInlayImpl<R extends EditorCustomElementRenderer> extends InlayImpl<R, InlineInlayImpl<?>> {
    private static final Key<Integer> ORDER_BEFORE_DISPOSAL = Key.create("inlay.order.before.disposal");

    private final int myPriority;

    public InlineInlayImpl(CodeEditorBase editor,
                           int offset,
                           boolean relatesToPrecedingText,
                           int priority,
                           R renderer) {
        super(editor, offset, relatesToPrecedingText, renderer);
        myPriority = priority;
    }

    @Override
    RangeMarkerTree<InlineInlayImpl<?>> getTree() {
        return myEditor.getInlayModel().myInlineElementsTree;
    }

    @Override
    protected void changedUpdateImpl(DocumentEvent e) {
        myEditor.getInlayModel().myPutMergedIntervalsAtBeginning = intervalStart() == e.getOffset();
        super.changedUpdateImpl(e);
        if (isValid() && DocumentUtil.isInsideSurrogatePair(getDocument(), intervalStart())) {
            invalidate();
        }
    }

    @Override
    protected void onReTarget(DocumentEvent e) {
        CodeEditorInlayModelBase inlayModel = myEditor.getInlayModel();
        inlayModel.myPutMergedIntervalsAtBeginning = intervalStart() == e.getMoveOffset() + e.getNewLength();
        if (DocumentUtil.isInsideSurrogatePair(getDocument(), getOffset())) {
            inlayModel.myMoveInProgress = true;
            try {
                invalidate();
            }
            finally {
                inlayModel.myMoveInProgress = false;
            }
        }
    }

    @Override
    public void dispose() {
        if (isValid()) {
            int offset = getOffset();
            List<Inlay<?>> inlays = myEditor.getInlayModel().getInlineElementsInRange(offset, offset);
            putUserData(ORDER_BEFORE_DISPOSAL, inlays.indexOf(this));
        }
        super.dispose();
    }

    @Override
    void doUpdate() {
        // an inlay given by its content is as wide as this frontend draws the content
        myWidthInPixels = myRenderer instanceof ContentInlayRenderer contentRenderer
            ? myEditor.getInlayContentWidth(this, contentRenderer)
            : myRenderer.calcWidthInPixels(this);
        if (myWidthInPixels <= 0) {
            throw new IllegalArgumentException("Positive width should be defined for an inline element");
        }
    }

    
    @Override
    public Inlay.Placement getPlacement() {
        return Inlay.Placement.INLINE;
    }

    
    @Override
    public VisualPosition getVisualPosition() {
        int offset = getOffset();
        VisualPosition pos = myEditor.offsetToVisualPosition(offset);
        List<Inlay<?>> inlays = myEditor.getInlayModel().getInlineElementsInRange(offset, offset);
        int order = inlays.indexOf(this);
        return new VisualPosition(pos.line, pos.column + order, true);
    }

    @Override
    Point getPosition() {
        VisualPosition pos = getVisualPosition();
        return myEditor.visualPositionToXY(pos);
    }

    @Override
    public int getHeightInPixels() {
        return myEditor.getLineHeight();
    }

    public int getOrder() {
        Integer value = getUserData(ORDER_BEFORE_DISPOSAL);
        return value == null ? -1 : value;
    }

    @Override
    
    public InlayProperties getProperties() {
        return new InlayProperties()
            .relatesToPrecedingText(isRelatedToPrecedingText())
            .priority(myPriority);
    }

    @Override
    public String toString() {
        return "[Inline inlay, offset=" + getOffset() + ", width=" + myWidthInPixels + ", renderer=" + myRenderer + "]";
    }
}
