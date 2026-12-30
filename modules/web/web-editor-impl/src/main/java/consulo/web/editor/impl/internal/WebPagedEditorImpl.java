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
package consulo.web.editor.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.EditorKind;
import consulo.codeEditor.internal.PagedEditor;
import consulo.codeEditor.internal.PagedEditorListener;
import consulo.document.Document;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.web.ui.impl.internal.base.TargetVaadin;
import org.jspecify.annotations.Nullable;

import java.awt.*;

/**
 * @author VISTALL
 * @since 2026-12-30
 */
public class WebPagedEditorImpl extends WebEditorImpl implements PagedEditor {
    private final WebPageScrollBar myPageScrollBar;

    private boolean myPageScrollBarInstalled;

    private @Nullable PagedEditorListener myListener;

    @RequiredReadAction
    public WebPagedEditorImpl(Document document, Project project) {
        super(document, true, project, EditorKind.MAIN_EDITOR);

        myPageScrollBar = new WebPageScrollBar(this::firePageSelected);

        com.vaadin.flow.component.Component content = TargetVaadin.to(getContentUIComponent());
        content.addClassName("arquill-editor-paged");
        // a fresh editor of the browser stands at the top, which is not a scroll of the user
        content.addAttachListener(event -> {
            Rectangle visibleArea = getScrollingModel().getVisibleArea();
            if (visibleArea.y > 0) {
                scrollToPixelOnClient(visibleArea.x, visibleArea.y);
            }
        });

        getScrollingModel().addVisibleAreaListener(event -> fireViewChanged(), getDisposable());

        // the browser scrolls up when the text gets shorter than what it shows, and pages are taken out of the document only
        // to be put back - the offset known here has to go the same way, or the scroll down again is taken for none at all
        document.addDocumentListener(new DocumentListener() {
            @Override
            @RequiredUIAccess
            public void documentChanged(DocumentEvent event) {
                Rectangle visibleArea = getScrollingModel().getVisibleArea();
                int maximum = getMaximumScrollOffset(visibleArea);
                if (visibleArea.y > maximum) {
                    getScrollingModel().scrollVertically(maximum);
                }
            }
        }, getDisposable());
    }

    @Override
    @RequiredUIAccess
    public Component getUIComponent() {
        Component component = super.getUIComponent();
        if (!myPageScrollBarInstalled && component instanceof DockLayout layout) {
            myPageScrollBarInstalled = true;
            layout.right(myPageScrollBar);
        }
        return component;
    }

    @Override
    public void setPagedEditorListener(PagedEditorListener listener) {
        myListener = listener;
    }

    @Override
    @RequiredUIAccess
    public void setVisiblePage(int page, int pageCount) {
        myPageScrollBar.setPage(page, pageCount);
    }

    @Override
    @RequiredUIAccess
    public int getContentHeight() {
        return Math.max(visualLineToY(getVisibleLineCount()), getScrollingModel().getVisibleArea().height);
    }

    @RequiredUIAccess
    private void firePageSelected(int page) {
        PagedEditorListener listener = myListener;
        if (listener != null && !isDisposed()) {
            listener.pageSelected(page);
        }
    }

    @RequiredUIAccess
    private void fireViewChanged() {
        PagedEditorListener listener = myListener;
        if (listener != null && !isDisposed()) {
            listener.viewChanged();
        }
    }
}
