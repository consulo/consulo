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
package consulo.desktop.awt.ui.impl.layout;

import consulo.desktop.awt.ui.impl.facade.FromSwingComponentWrapper;
import consulo.ui.Component;
import consulo.ui.color.RGBColor;
import consulo.ui.ex.awt.JBUI;
import consulo.codeEditor.internal.skeleton.EditorSkeletonFrameState;
import consulo.codeEditor.internal.skeleton.EditorSkeletonLayout;
import consulo.codeEditor.internal.skeleton.EditorSkeletonPalette;
import consulo.codeEditor.internal.skeleton.EditorSkeletonTimeline;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.HierarchyEvent;

/**
 * Paints the editor skeleton: the layout, the timeline and the colors are shared with other frontends,
 * here are only the frames and the painting of the blocks.
 */
class AWTEditorSkeleton extends JComponent implements FromSwingComponentWrapper {
    private static final int FRAME_DELAY_MS = 16;

    private final EditorSkeletonTimeline myTimeline = new EditorSkeletonTimeline(
        EditorSkeletonTimeline.DEFAULT_FADE_IN_MS,
        true,
        EditorSkeletonTimeline.DEFAULT_PULSE_DURATION_MS
    );
    private final Timer myTimer = new Timer(FRAME_DELAY_MS, e -> repaint());

    private final Component myUIComponent;

    private long myStartMs;
    private @Nullable EditorSkeletonPalette myPalette;

    AWTEditorSkeleton(Component uiComponent) {
        myUIComponent = uiComponent;
        setOpaque(true);
        // the timeline runs only while the skeleton is on the screen, every showing starts it from the fade-in
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) {
                if (isShowing()) {
                    myStartMs = System.currentTimeMillis();
                    myTimer.start();
                }
                else {
                    myTimer.stop();
                }
            }
        });
    }

    @Override
    public Component toUIComponent() {
        return myUIComponent;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Color background = getBackground();
        if (background == null) {
            return;
        }
        RGBColor backgroundColor = new RGBColor(background.getRed(), background.getGreen(), background.getBlue());
        EditorSkeletonPalette palette = myPalette;
        if (palette == null || !palette.getBackground().equals(backgroundColor)) {
            palette = new EditorSkeletonPalette(backgroundColor);
            myPalette = palette;
        }

        EditorSkeletonFrameState state = myTimeline.stateAt(System.currentTimeMillis() - myStartMs);
        RGBColor blocks = palette.blocksColor(state);

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setColor(background);
            g2.fillRect(0, 0, getWidth(), getHeight());

            float scale = JBUI.scale(1f);
            g2.scale(scale, scale);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new Color(blocks.getRed(), blocks.getGreen(), blocks.getBlue(), blocks.getAlpha()));

            int width = (int) Math.ceil(getWidth() / scale);
            int height = (int) Math.ceil(getHeight() / scale);
            int arc = 2 * EditorSkeletonLayout.BLOCK_RADIUS;
            EditorSkeletonLayout.layout(width, height, new EditorSkeletonLayout.Painter() {
                @Override
                public void block(int x, int y, int blockWidth, int blockHeight) {
                    g2.fillRoundRect(x, y, blockWidth, blockHeight, arc, arc);
                }

                @Override
                public void border(int x, int y, int borderWidth, int borderHeight) {
                    g2.fillRect(x, y, borderWidth, borderHeight);
                }
            });
        }
        finally {
            g2.dispose();
        }
    }
}
