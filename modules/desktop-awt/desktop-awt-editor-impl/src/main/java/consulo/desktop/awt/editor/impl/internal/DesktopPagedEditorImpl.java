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
package consulo.desktop.awt.editor.impl.internal;

import consulo.codeEditor.EditorKind;
import consulo.codeEditor.internal.PagedEditor;
import consulo.codeEditor.internal.PagedEditorListener;
import consulo.document.Document;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.JBLayeredPane;
import consulo.ui.ex.awt.JBScrollBar;
import consulo.ui.ex.awt.JBUI;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * @author VISTALL
 * @since 2026-12-30
 */
public class DesktopPagedEditorImpl extends DesktopEditorImpl implements PagedEditor {
    private static final Logger LOG = Logger.getInstance(DesktopPagedEditorImpl.class);

    private static final int TEXT_INDENT = 5;

    private final PageScrollBar myPageScrollBar;

    private @Nullable PagedEditorListener myListener;

    public DesktopPagedEditorImpl(Document document, Project project) {
        super(document, true, project, EditorKind.MAIN_EDITOR);

        myPageScrollBar = new PageScrollBar();

        getScrollPane().setVerticalScrollBar(new DocumentScrollBar());
        getScrollPane().getVerticalScrollBar().setOpaque(true);

        getContentComponent().setBorder(JBUI.Borders.emptyLeft(TEXT_INDENT));

        installPageScrollBar();
    }

    private void installPageScrollBar() {
        JComponent root = getComponent();
        Component content = root.getLayout() instanceof BorderLayout layout ? layout.getLayoutComponent(BorderLayout.CENTER) : null;
        if (content == null) {
            LOG.error("No place for the scroll bar in " + root);
            return;
        }

        JBLayeredPane pane = new JBLayeredPane() {
            @Override
            public void doLayout() {
                int barWidth = myPageScrollBar.getPreferredSize().width;
                for (Component component : getComponents()) {
                    if (component == myPageScrollBar) {
                        component.setBounds(getWidth() - barWidth, 0, barWidth, getHeight());
                    }
                    else {
                        component.setBounds(0, 0, getWidth(), getHeight());
                    }
                }
            }

            @Override
            public Dimension getPreferredSize() {
                return content.getPreferredSize();
            }
        };
        pane.add(content, JLayeredPane.DEFAULT_LAYER);
        pane.add(myPageScrollBar, JLayeredPane.PALETTE_LAYER);

        root.add(pane, BorderLayout.CENTER);
    }

    @Override
    public void setPagedEditorListener(PagedEditorListener listener) {
        myListener = listener;
    }

    @Override
    @RequiredUIAccess
    public void setVisiblePage(int page, int pageCount) {
        // the extent of one page keeps the thumb as small as it can be
        myPageScrollBar.setValues(page, 1, 0, pageCount + 1);
    }

    @Override
    @RequiredUIAccess
    public int getContentHeight() {
        return getContentComponent().getHeight();
    }

    @RequiredUIAccess
    private void fireViewChanged() {
        PagedEditorListener listener = myListener;
        if (listener != null && !isDisposed()) {
            listener.viewChanged();
        }
    }

    private class PageScrollBar extends JBScrollBar {
        private PageScrollBar() {
            MouseAdapter mouseAdapter = new MouseAdapter() {
                @Override
                @RequiredUIAccess
                public void mouseReleased(MouseEvent e) {
                    firePageSelected();
                }

                @Override
                @RequiredUIAccess
                public void mouseDragged(MouseEvent e) {
                    firePageSelected();
                }
            };
            addMouseListener(mouseAdapter);
            addMouseMotionListener(mouseAdapter);

            // to make thumb always visible
            setOpaque(true);
        }

        @RequiredUIAccess
        private void firePageSelected() {
            PagedEditorListener listener = myListener;
            if (listener != null) {
                listener.pageSelected(getValue());
            }
        }
    }

    /**
     * The bar the scroll pane works with. It is not visible, but has to stay in the pane - without it the wheel scrolls
     * nothing.
     */
    private class DocumentScrollBar extends JBScrollBar {
        private DocumentScrollBar() {
            setModel(new DefaultBoundedRangeModel() {
                @Override
                @RequiredUIAccess
                public void setRangeProperties(int newValue, int newExtent, int newMin, int newMax, boolean adjusting) {
                    super.setRangeProperties(newValue, newExtent, newMin, newMax, adjusting);

                    fireViewChanged();
                }
            });

            Dimension noSize = new Dimension(0, 0);
            setMinimumSize(noSize);
            setPreferredSize(noSize);
            setMaximumSize(noSize);
        }
    }
}
