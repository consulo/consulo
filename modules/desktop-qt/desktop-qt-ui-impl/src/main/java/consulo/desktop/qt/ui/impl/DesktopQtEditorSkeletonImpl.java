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
package consulo.desktop.qt.ui.impl;

import consulo.codeEditor.internal.skeleton.EditorSkeletonFrameState;
import consulo.codeEditor.internal.skeleton.EditorSkeletonLayout;
import consulo.codeEditor.internal.skeleton.EditorSkeletonPalette;
import consulo.codeEditor.internal.skeleton.EditorSkeletonTimeline;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import io.qt.core.QRect;
import io.qt.core.QRectF;
import io.qt.core.QTimer;
import io.qt.core.Qt;
import io.qt.gui.QBrush;
import io.qt.gui.QColor;
import io.qt.gui.QHideEvent;
import io.qt.gui.QPaintEvent;
import io.qt.gui.QPainter;
import io.qt.gui.QPalette;
import io.qt.gui.QShowEvent;
import io.qt.widgets.QWidget;
import org.jspecify.annotations.Nullable;

/**
 * Paints the editor skeleton: the layout, the timeline and the colors are shared with other frontends,
 * here are only the frames and the painting of the blocks.
 *
 * @author VISTALL
 * @since 2026-12-07
 */
public class DesktopQtEditorSkeletonImpl extends QtComponentDelegate<QWidget> {
    private static final int FRAME_DELAY_MS = 16;

    private class SkeletonWidget extends QWidget {
        private final EditorSkeletonTimeline myTimeline = new EditorSkeletonTimeline(
            EditorSkeletonTimeline.DEFAULT_FADE_IN_MS,
            true,
            EditorSkeletonTimeline.DEFAULT_PULSE_DURATION_MS
        );
        private final QTimer myTimer = new QTimer(this);

        private long myStartMs;
        private @Nullable EditorSkeletonPalette myPalette;

        SkeletonWidget(QWidget parent) {
            super(parent);
            myTimer.setInterval(FRAME_DELAY_MS);
            myTimer.timeout.connect(() -> update());
        }

        // the timeline runs only while the skeleton is on the screen, every showing starts it from the fade-in
        @Override
        protected void showEvent(QShowEvent event) {
            super.showEvent(event);
            myStartMs = System.currentTimeMillis();
            myTimer.start();
        }

        @Override
        protected void hideEvent(QHideEvent event) {
            super.hideEvent(event);
            myTimer.stop();
        }

        @Override
        protected void paintEvent(QPaintEvent event) {
            QRect rect = rect();
            if (rect.width() <= 1 || rect.height() <= 1) {
                return;
            }

            RGBColor backgroundColor = backgroundColor();
            EditorSkeletonPalette palette = myPalette;
            if (palette == null || !palette.getBackground().equals(backgroundColor)) {
                palette = new EditorSkeletonPalette(backgroundColor);
                myPalette = palette;
            }

            EditorSkeletonFrameState state = myTimeline.stateAt(System.currentTimeMillis() - myStartMs);
            RGBColor blocks = palette.blocksColor(state);

            QPainter painter = new QPainter(this);
            try {
                painter.fillRect(rect, new QColor(backgroundColor.getRed(), backgroundColor.getGreen(), backgroundColor.getBlue()));

                painter.setRenderHint(QPainter.RenderHint.Antialiasing, true);
                painter.setPen(Qt.PenStyle.NoPen);
                QBrush brush = new QBrush(new QColor(blocks.getRed(), blocks.getGreen(), blocks.getBlue(), blocks.getAlpha()));
                painter.setBrush(brush);

                EditorSkeletonLayout.layout(rect.width(), rect.height(), new EditorSkeletonLayout.Painter() {
                    @Override
                    public void block(int x, int y, int width, int height) {
                        painter.drawRoundedRect(
                            new QRectF(x, y, width, height),
                            EditorSkeletonLayout.BLOCK_RADIUS,
                            EditorSkeletonLayout.BLOCK_RADIUS
                        );
                    }

                    @Override
                    public void border(int x, int y, int width, int height) {
                        painter.fillRect(new QRect(x, y, width, height), brush);
                    }
                });
            }
            finally {
                painter.end();
            }
        }

        private RGBColor backgroundColor() {
            ColorValue background = getBackgroundColor();
            if (background != null) {
                return background.toRGB();
            }
            QColor window = palette().color(QPalette.ColorRole.Window);
            return new RGBColor(window.red(), window.green(), window.blue());
        }
    }

    @Override
    protected QWidget createQt(QWidget parent) {
        return new SkeletonWidget(parent);
    }
}
