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

import consulo.codeEditor.EditorKind;
import consulo.codeEditor.internal.PagedEditor;
import consulo.codeEditor.internal.PagedEditorListener;
import consulo.document.Document;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import io.qt.core.Qt;
import io.qt.widgets.QScrollBar;
import io.qt.widgets.QWidget;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2026-12-30
 */
public class DesktopQtPagedEditorImpl extends DesktopQtEditorImpl implements PagedEditor {
    private @Nullable QScrollBar myPageScrollBar;

    private int myPage;
    private int myPageCount;
    private boolean myPageUpdating;

    private @Nullable PagedEditorListener myListener;

    public DesktopQtPagedEditorImpl(Document document, Project project) {
        super(document, true, project, EditorKind.MAIN_EDITOR);

        getScrollingModel().addVisibleAreaListener(event -> fireViewChanged(), getDisposable());
    }

    @Override
    protected QWidget createSideBar(QWidget parent, DesktopQtEditorWidget surface) {
        surface.setVerticalScrollBarPolicy(Qt.ScrollBarPolicy.ScrollBarAlwaysOff);
        // a longer document does not move the view, so nothing else tells about it
        surface.verticalScrollBar().rangeChanged.connect((min, max) -> fireViewChanged());

        QScrollBar bar = new QScrollBar(Qt.Orientation.Vertical, parent);
        bar.valueChanged.connect(page -> {
            PagedEditorListener listener = myListener;
            if (!myPageUpdating && listener != null) {
                listener.pageSelected(page);
            }
        });
        bar.destroyed.connect(() -> {
            if (myPageScrollBar == bar) {
                myPageScrollBar = null;
            }
        });
        myPageScrollBar = bar;
        updatePageScrollBar();
        return bar;
    }

    private void updatePageScrollBar() {
        QScrollBar bar = myPageScrollBar;
        // the thumb is where the user holds it, not where the pages have come to
        if (bar == null || bar.isSliderDown()) {
            return;
        }

        myPageUpdating = true;
        try {
            bar.setRange(0, myPageCount);
            bar.setPageStep(1);
            bar.setValue(myPage);
        }
        finally {
            myPageUpdating = false;
        }
    }

    @Override
    public void setPagedEditorListener(PagedEditorListener listener) {
        myListener = listener;
    }

    @Override
    @RequiredUIAccess
    public void setVisiblePage(int page, int pageCount) {
        myPage = page;
        myPageCount = pageCount;
        updatePageScrollBar();
    }

    @Override
    @RequiredUIAccess
    public int getContentHeight() {
        return Math.max(getRowLayout().getContentHeight(), getScrollingModel().getVisibleArea().height);
    }

    @RequiredUIAccess
    private void fireViewChanged() {
        PagedEditorListener listener = myListener;
        if (listener != null && !isDisposed()) {
            listener.viewChanged();
        }
    }
}
