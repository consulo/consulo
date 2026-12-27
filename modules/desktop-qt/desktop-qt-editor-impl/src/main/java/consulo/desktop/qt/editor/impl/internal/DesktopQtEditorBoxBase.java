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
package consulo.desktop.qt.editor.impl.internal;

import consulo.language.editor.ui.EditorBoxStyle;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorFactory;
import consulo.desktop.qt.ui.impl.QtComponentDelegate;
import consulo.desktop.qt.ui.impl.TargetQt;
import consulo.document.Document;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.internal.EditorBoxOptions;
import consulo.language.editor.ui.internal.EditorBoxSupport;
import consulo.localize.LocalizeValue;
import consulo.project.ProjectManager;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ValueComponentEvent;
import consulo.virtualFileSystem.fileType.FileType;
import io.qt.core.Qt;
import io.qt.core.QMargins;
import io.qt.gui.QFontInfo;
import io.qt.gui.QFontMetrics;
import io.qt.widgets.QHBoxLayout;
import io.qt.widgets.QScrollBar;
import io.qt.widgets.QWidget;
import org.jspecify.annotations.Nullable;

abstract class DesktopQtEditorBoxBase<W extends QWidget & DesktopQtEditorHost> extends QtComponentDelegate<W> implements EditorBox {
    /**
     * How many lines a box of several lines shows at least, when nothing around it scrolls.
     */
    private static final int REQUIRED_LINES = 10;

    private boolean myInplace;
    protected final EditorBoxSupport mySupport;

    private @Nullable Component mySuffixComponent;

    private boolean myFireListeners = true;

    private int myVisibleLength;

    protected DesktopQtEditorBoxBase(EditorBoxOptions options, EditorFactory editorFactory, ProjectManager projectManager) {
        mySupport = new EditorBoxSupport(options, editorFactory, projectManager, this::valueChanged, this::editorReleasing);
    }

    protected abstract W createHost(QWidget parent);

    @Override
    protected W createQt(QWidget parent) {
        W frame = createHost(parent);
        frame.setInplace(myInplace);
        frame.setOneLine(mySupport.isOneLine());
        frame.setPaletteListener(() -> updateEditorBackground(frame));

        QFontInfo fontInfo = new QFontInfo(frame.font());
        mySupport.setInheritedFont(fontInfo.family(), fontInfo.pixelSize());
        return frame;
    }

    @RequiredUIAccess
    @Override
    protected void initialize(W component) {
        super.initialize(component);

        applyVisibleLength(component);
        attachEditor(component);

        Component suffixComponent = mySuffixComponent;
        if (suffixComponent != null) {
            attachSuffix(component, suffixComponent);
        }

        component.destroyed.connect(() -> mySupport.releaseEditor());
    }

    @RequiredUIAccess
    private void attachEditor(W frame) {
        EditorEx editor = mySupport.createEditor();

        QtComponentDelegate<?> editorComponent = (QtComponentDelegate<?>) editor.getContentUIComponent();
        editorComponent.setParent(this);
        editorComponent.bind(frame, null);

        QWidget editorWidget = editorComponent.toQtComponent();
        QHBoxLayout layout = frame.getBoxLayout();
        layout.insertWidget(0, editorWidget, 1);
        frame.setFocusProxy(editorWidget);

        updateEditorBackground(frame);

        if (editor instanceof DesktopQtEditorImpl qtEditor) {
            DesktopQtEditorWidget surface = qtEditor.getSurface();
            if (surface != null) {
                frame.watchFocus(surface);

                if (mySupport.isOneLine()) {
                    surface.setVerticalScrollBarPolicy(Qt.ScrollBarPolicy.ScrollBarAlwaysOff);
                    surface.setHorizontalScrollBarPolicy(Qt.ScrollBarPolicy.ScrollBarAlwaysOff);
                    surface.setFixedHeight(qtEditor.getLineHeight() + surface.frameWidth() * 2);
                    layout.setAlignment(editorWidget, Qt.AlignmentFlag.AlignVCenter);
                }
                else {
                    // a box of several lines is as high as its text, as a viewer or while it is edited
                    fitContentHeight(frame, qtEditor, surface);
                    surface.horizontalScrollBar().rangeChanged.connect((minimum, maximum) -> fitContentHeight(frame, qtEditor, surface));

                    Document document = editor.getDocument();
                    DocumentListener listener = new DocumentListener() {
                        @Override
                        public void documentChanged(DocumentEvent event) {
                            fitContentHeight(frame, qtEditor, surface);
                        }
                    };
                    document.addDocumentListener(listener);
                    surface.destroyed.connect(() -> document.removeDocumentListener(listener));
                }
            }
        }
    }

    /**
     * A box of several lines asks for the room of them all, with the horizontal scroll bar under them while they are wider than it.
     */
    private void fitContentHeight(W frame, DesktopQtEditorImpl editor, DesktopQtEditorWidget surface) {
        if (surface.isDisposed()) {
            return;
        }
        int lines = Math.max(1, editor.getDocument().getLineCount());
        int height = lines * editor.getLineHeight() + surface.frameWidth() * 2;
        QScrollBar bar = surface.horizontalScrollBar();
        if (bar.maximum() > bar.minimum() && !fitsVisibleLength(frame, surface)) {
            height += bar.sizeHint().height();
        }
        surface.setTextHeight(height, REQUIRED_LINES * editor.getLineHeight() + surface.frameWidth() * 2);
    }

    /**
     * Whether the text gets no scroll bar in a box of the width set by {@link #setVisibleLength}: the box is never
     * narrower than that, but it is until it is laid out, and what holds the box is sized before.
     */
    private boolean fitsVisibleLength(W frame, DesktopQtEditorWidget surface) {
        if (myVisibleLength <= 0 || mySuffixComponent != null) {
            return false;
        }
        QMargins margins = frame.contentsMargins();
        int viewportWidth = surface.viewport().width();
        int textWidth = surface.horizontalScrollBar().maximum() + viewportWidth;
        int roomBesideText = margins.left() + margins.right() + surface.width() - viewportWidth;
        return textWidth + roomBesideText <= frame.minimumWidth();
    }

    private void updateEditorBackground(W frame) {
        EditorEx editor = mySupport.getEditor();
        if (editor != null) {
            editor.setBackgroundColor(TargetQt.from(frame.getBaseColor()));
        }
    }

    private void attachSuffix(W frame, Component suffixComponent) {
        QtComponentDelegate<?> suffix = (QtComponentDelegate<?>) suffixComponent;
        suffix.setParent(this);
        suffix.bind(frame, null);

        frame.getBoxLayout().addWidget(suffix.toQtComponent());
    }

    private void editorReleasing(EditorEx editor) {
        if (editor.getContentUIComponent() instanceof QtComponentDelegate<?> editorComponent) {
            editorComponent.disposeQt();
        }
    }

    @RequiredUIAccess
    private void recreateEditor() {
        W frame = myComponent;
        if (frame != null && !frame.isDisposed() && mySupport.getEditor() != null) {
            attachEditor(frame);
        }
    }

    @SuppressWarnings("unchecked")
    @RequiredUIAccess
    protected void valueChanged() {
        if (myFireListeners) {
            getListenerDispatcher(ValueComponentEvent.class).onEvent(new ValueComponentEvent(this, getValue()));
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeQt() {
        mySupport.releaseEditor();

        Component suffixComponent = mySuffixComponent;
        if (suffixComponent instanceof QtComponentDelegate<?> suffix) {
            suffix.disposeQt();
        }

        super.disposeQt();
    }

    @Override
    public Document getDocument() {
        return mySupport.getDocument();
    }

    @RequiredUIAccess
    @Override
    public void setDocument(Document document, FileType fileType) {
        mySupport.setDocument(document, fileType);

        recreateEditor();
    }

    @Override
    public @Nullable Editor getEditor() {
        return mySupport.getEditor();
    }

    @RequiredUIAccess
    @Override
    public void selectAll() {
        mySupport.selectAll();
    }

    @RequiredUIAccess
    @Override
    public void setVisibleLength(int columns) {
        myVisibleLength = columns;

        W frame = myComponent;
        if (frame != null && !frame.isDisposed()) {
            applyVisibleLength(frame);
        }
    }

    private void applyVisibleLength(W frame) {
        if (myVisibleLength <= 0) {
            return;
        }
        QMargins margins = frame.contentsMargins();
        frame.setMinimumWidth(new QFontMetrics(frame.font()).horizontalAdvance("m") * myVisibleLength + margins.left() + margins.right());
    }

    @RequiredUIAccess
    @Override
    public void setEnabled(boolean value) {
        super.setEnabled(value);

        if (mySupport.isEnabled() != value) {
            mySupport.setEnabled(value);

            recreateEditor();
        }
    }

    @Override
    public void setPlaceholder(LocalizeValue text) {
        mySupport.setPlaceholder(text);
    }

    @Override
    public void setSuffixComponent(@Nullable Component suffixComponent) {
        Component oldSuffix = mySuffixComponent;
        if (oldSuffix instanceof QtComponentDelegate<?> oldDelegate) {
            oldDelegate.setParent(null);
        }

        mySuffixComponent = suffixComponent;

        W frame = myComponent;
        if (suffixComponent != null && frame != null && !frame.isDisposed()) {
            attachSuffix(frame, suffixComponent);
        }
    }

    @Override
    public void addStyle(EditorBoxStyle style) {
        switch (style) {
            case INPLACE -> {
                myInplace = true;
                W frame = myComponent;
                if (frame != null && !frame.isDisposed()) {
                    frame.setInplace(true);
                }
            }
        }
    }

    @Override
    public @Nullable Component getSuffixComponent() {
        return mySuffixComponent;
    }

    @Override
    public String getValue() {
        return mySupport.getText();
    }

    @RequiredUIAccess
    @Override
    public void setValue(@Nullable String value, boolean fireListeners) {
        myFireListeners = fireListeners;
        try {
            mySupport.setText(value);
        }
        finally {
            myFireListeners = true;
        }
    }
}
