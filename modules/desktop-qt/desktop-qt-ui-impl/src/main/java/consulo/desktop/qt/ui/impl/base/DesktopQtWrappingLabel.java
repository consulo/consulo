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
package consulo.desktop.qt.ui.impl.base;

import consulo.ui.LabelStyle;
import consulo.ui.ex.internal.LabelTrim;
import io.qt.core.QMargins;
import io.qt.core.QRect;
import io.qt.core.QSize;
import io.qt.core.Qt;
import io.qt.gui.QFontMetrics;
import io.qt.gui.QPaintEvent;
import io.qt.gui.QPainter;
import io.qt.gui.QTextDocument;
import io.qt.widgets.QLabel;
import io.qt.widgets.QWidget;
import org.jspecify.annotations.Nullable;

public class DesktopQtWrappingLabel extends QLabel {
    private @Nullable QTextDocument myMeasureDocument;

    private @Nullable LabelStyle myTrim;

    public DesktopQtWrappingLabel(@Nullable QWidget parent) {
        super(parent);
    }

    /**
     * @param trim {@link LabelStyle#TRIM_END} or {@link LabelStyle#TRIM_MIDDLE}
     */
    public void setTrim(LabelStyle trim) {
        myTrim = trim;

        updateGeometry();
        update();
    }

    @Override
    public QSize minimumSizeHint() {
        QSize hint = super.minimumSizeHint();
        return myTrim == null ? hint : new QSize(0, hint.height());
    }

    /**
     * A trimmed label keeps the whole text - the size it asks for comes from it - and draws the piece which fits.
     */
    @Override
    protected void paintEvent(@Nullable QPaintEvent event) {
        LabelStyle trim = myTrim;
        String text = text();
        if (trim == null || text.isEmpty() || wordWrap() || isRichText(text)) {
            super.paintEvent(event);
            return;
        }

        QRect rect = contentsRect();
        QFontMetrics metrics = fontMetrics();
        String shown = LabelTrim.trim(text, trim == LabelStyle.TRIM_MIDDLE, rect.width(), metrics::horizontalAdvance);
        if (shown.isEmpty()) {
            return;
        }

        QPainter painter = new QPainter(this);
        try {
            style().drawItemText(painter, rect, alignment().value(), palette(), isEnabled(), shown, foregroundRole());
        }
        finally {
            painter.end();
        }
    }

    private boolean isRichText(String text) {
        Qt.TextFormat format = textFormat();
        return format == Qt.TextFormat.RichText
            || format == Qt.TextFormat.MarkdownText
            || format == Qt.TextFormat.AutoText && mightBeMarkup(text);
    }

    /**
     * A text which could be markup is left to the label: an auto format label decides by the tags it finds.
     */
    private static boolean mightBeMarkup(String text) {
        int open = text.indexOf('<');
        return open >= 0 && text.indexOf('>', open) > open;
    }

    @Override
    public QSize sizeHint() {
        QSize hint = super.sizeHint();
        String text = text();
        if (!wordWrap() || text.isEmpty()) {
            return hint;
        }

        QMargins margins = contentsMargins();
        int lineWidth = (int) Math.ceil(measure(text).idealWidth()) + margins.left() + margins.right() + 2 * margin();
        int width = Math.max(lineWidth, hint.width());
        return new QSize(width, heightForWidth(width));
    }

    private QTextDocument measure(String text) {
        QTextDocument document = myMeasureDocument;
        if (document == null) {
            document = new QTextDocument(this);
            document.setDocumentMargin(0);
            myMeasureDocument = document;
        }

        document.setDefaultFont(font());

        Qt.TextFormat format = textFormat();
        if (format == Qt.TextFormat.RichText) {
            document.setHtml(text);
        }
        else if (format == Qt.TextFormat.MarkdownText) {
            document.setMarkdown(text);
        }
        else {
            document.setPlainText(text);
        }
        return document;
    }
}
