// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.documentation.render;

import consulo.codeEditor.Editor;
import consulo.codeEditor.event.CaretEvent;
import consulo.codeEditor.event.CaretListener;
import consulo.codeEditor.event.SelectionEvent;
import consulo.codeEditor.event.SelectionListener;
import consulo.disposer.Disposable;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

final class DocRenderSelectionManager implements CaretListener, SelectionListener, Disposable {
    private static final Key<DocRenderSelectionManager> OUR_KEY = Key.create("DocRenderSelectionManager");

    private final Editor myEditor;

    private DesktopAWTDocRenderer.EditorInlineHtmlPane myPaneWithSelection;
    private boolean mySkipSelectionEvents;

    DocRenderSelectionManager(Editor editor) {
        myEditor = editor;
        editor.getCaretModel().addCaretListener(this, this);
        editor.getSelectionModel().addSelectionListener(this, this);
        editor.putUserData(OUR_KEY, this);
    }

    @Override
    public void dispose() {
        myEditor.putUserData(OUR_KEY, null);
    }

    void setPaneWithSelection(@Nullable DesktopAWTDocRenderer.EditorInlineHtmlPane pane) {
        if (pane != myPaneWithSelection) {
            if (myPaneWithSelection != null) {
                myPaneWithSelection.removeSelection();
            }
            myPaneWithSelection = pane;
            if (myPaneWithSelection != null) {
                mySkipSelectionEvents = true;
                try {
                    myEditor.getSelectionModel().removeSelection(true);
                }
                finally {
                    mySkipSelectionEvents = false;
                }
            }
        }
    }

    @Override
    public void caretPositionChanged(CaretEvent event) {
        setPaneWithSelection(null);
    }

    @Override
    public void caretAdded(CaretEvent event) {
        setPaneWithSelection(null);
    }

    @Override
    public void caretRemoved(CaretEvent event) {
        setPaneWithSelection(null);
    }

    @Override
    public void selectionChanged(SelectionEvent e) {
        if (!mySkipSelectionEvents) {
            setPaneWithSelection(null);
        }
    }

    public static @Nullable DesktopAWTDocRenderer.EditorInlineHtmlPane getPaneWithSelection(Editor editor) {
        DocRenderSelectionManager selectionManager = editor.getUserData(OUR_KEY);
        return selectionManager == null ? null : selectionManager.myPaneWithSelection;
    }
}
