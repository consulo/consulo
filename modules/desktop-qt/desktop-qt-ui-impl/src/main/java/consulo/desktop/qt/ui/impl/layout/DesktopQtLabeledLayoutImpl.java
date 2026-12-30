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
package consulo.desktop.qt.ui.impl.layout;

import consulo.desktop.qt.ui.impl.QtComponentDelegate;
import consulo.desktop.qt.ui.impl.QtMnemonic;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.LayoutConstraint;
import io.qt.gui.QFont;
import io.qt.gui.QFontInfo;
import io.qt.widgets.QFrame;
import io.qt.widgets.QHBoxLayout;
import io.qt.widgets.QLabel;
import io.qt.widgets.QLayout;
import io.qt.widgets.QSizePolicy;
import io.qt.widgets.QVBoxLayout;
import io.qt.widgets.QWidget;
import org.jspecify.annotations.Nullable;

/**
 * A small caption with a line next to it, and the content below, moved to the right - the geometry is the one of the titled border the
 * swing frontend draws. {@code QGroupBox} of qt is a box around the content instead.
 *
 * @author VISTALL
 * @since 2026-08-16
 */
public class DesktopQtLabeledLayoutImpl extends DesktopQtLayoutComponent<LayoutConstraint, Object> implements LabeledLayout {
    private static final int TOP_INSET = 7;
    private static final int BOTTOM_INSET = 10;
    private static final int CAPTION_GAP = 9;
    private static final int CONTENT_INDENT = 20;
    private static final int LINE_GAP = 6;
    private static final int LINE_RIGHT_INSET = 3;
    private static final int MIN_CAPTION_SIZE = 11;

    private final LocalizeValue myLabel;

    private boolean myIndent = true;

    private @Nullable QWidget myBody;

    public DesktopQtLabeledLayoutImpl(LocalizeValue label) {
        myLabel = label;
    }

    @Override
    protected QWidget createQt(QWidget parent) {
        QWidget widget = new QWidget(parent);

        QVBoxLayout layout = new QVBoxLayout(widget);
        layout.setContentsMargins(0, TOP_INSET, 0, BOTTOM_INSET);
        layout.setSpacing(CAPTION_GAP);

        QWidget header = new QWidget(widget);
        // the height left over goes to the content
        header.setSizePolicy(QSizePolicy.Policy.Preferred, QSizePolicy.Policy.Fixed);
        QHBoxLayout headerLayout = new QHBoxLayout(header);
        headerLayout.setContentsMargins(0, 0, LINE_RIGHT_INSET, 0);
        headerLayout.setSpacing(LINE_GAP);

        QLabel caption = new QLabel(QtMnemonic.plain(myLabel), header);
        QFont captionFont = new QFont(caption.font());
        captionFont.setPixelSize(Math.max(new QFontInfo(captionFont).pixelSize() - 2, MIN_CAPTION_SIZE));
        caption.setFont(captionFont);
        headerLayout.addWidget(caption);

        QFrame line = new QFrame(header);
        line.setFrameShape(QFrame.Shape.HLine);
        line.setFrameShadow(QFrame.Shadow.Plain);
        line.setFixedHeight(1);
        headerLayout.addWidget(line, 1);

        layout.addWidget(header);

        QWidget body = new QWidget(widget);
        body.setLayout(new QVBoxLayout());
        layout.addWidget(body, 1);

        myBody = body;
        updateIndent();
        return widget;
    }

    private void updateIndent() {
        QWidget body = myBody;
        if (isAlive(body)) {
            body.layout().setContentsMargins(myIndent ? CONTENT_INDENT : 0, 0, 0, 0);
        }
    }

    @Override
    protected void attach(QtComponentDelegate<?> child, @Nullable Object layoutData) {
        QWidget body = myBody;
        if (isAlive(body)) {
            body.layout().addWidget(child.toQtComponent());
        }
    }

    @Override
    protected void detach(QtComponentDelegate<?> child) {
        QWidget widget = child.toQtComponent();
        QWidget body = myBody;
        if (isAlive(widget) && isAlive(body)) {
            body.layout().removeWidget(widget);
        }
    }

    @Override
    public void disposeQt() {
        super.disposeQt();

        myBody = null;
    }

    @Override
    protected boolean isSingleChild() {
        return true;
    }

    @Override
    public LocalizeValue getLabel() {
        return myLabel;
    }

    @Override
    protected QLayout createLayout() {
        return new QVBoxLayout();
    }

    @Override
    @RequiredUIAccess
    public LabeledLayout set(Component component) {
        addImpl(component, null);
        return this;
    }

    @Override
    public void addStyle(LabeledLayoutStyle style) {
        switch (style) {
            case TRANSPARENT_BACKGROUND -> {
                // nothing is painted behind the content
            }
            case NO_INDENT -> {
                myIndent = false;
                updateIndent();
            }
        }
    }
}
