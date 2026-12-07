// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.skeleton;

/**
 * The layout of the editor skeleton: the blocks of the line numbers, of the gutter icons and of the text lines.
 * It is the same for all skeletons, a frontend only paints the blocks it gets from {@link #layout}.
 * <p>
 * All sizes are in unscaled pixels.
 */
public final class EditorSkeletonLayout {
    public interface Painter {
        /**
         * A rounded block, see {@link #BLOCK_RADIUS}
         */
        void block(int x, int y, int width, int height);

        /**
         * The line between the gutter and the text
         */
        void border(int x, int y, int width, int height);
    }

    public static final int BLOCK_HEIGHT = 16;
    public static final int BLOCK_RADIUS = 4;

    private static final int GUTTER_SMALL = 10;
    private static final int GUTTER_NORMAL = 16;
    private static final int SMALL = 32;
    private static final int NORMAL = 69;
    private static final int LARGE = 184;
    private static final int EXTRA_LARGE = 197;

    private static final int GUTTER_ICONS_RIGHT_PADDING = 22;
    private static final int LINE_NUMBERS_LEFT_PADDING = 20;
    private static final int GUTTER_LINE_NUMBERS_AND_ICONS_GAP = 4;
    private static final int OUTER_PADDING = 2;
    private static final int LINES_GAP = 6;

    private static final int EDITOR_LEFT_GAP = 6;
    private static final int INDENT_WIDTH = 30;
    private static final int BLOCKS_GAP = 6;

    private static final int[] GUTTER_ICON_LINES = {2, 4, 15, 25, 30};

    /**
     * The text lines: the first number of a line is the count of its indents, the rest are the widths of its blocks.
     * An empty line has no blocks.
     */
    private static final int[][] EDITOR_LINES = {
        {},
        {0, NORMAL, EXTRA_LARGE, SMALL},
        {},
        {0, LARGE, SMALL, SMALL},
        {},
        {0, SMALL},
        {0, EXTRA_LARGE, SMALL},
        {1, LARGE},
        {1, LARGE},
        {1, NORMAL},
        {1, SMALL},
        {1, NORMAL, SMALL},
        {},
        {0, NORMAL, NORMAL},
        {1, NORMAL, SMALL},
        {2, NORMAL, NORMAL},
        {2, NORMAL, NORMAL, SMALL},
        {},
        {1, NORMAL, NORMAL},
        {},
    };

    private EditorSkeletonLayout() {
    }

    /**
     * Gives the painter all blocks which are visible in the area of the given size.
     */
    public static void layout(int width, int height, Painter painter) {
        int lineNumbersRight = LINE_NUMBERS_LEFT_PADDING + GUTTER_NORMAL;
        int iconsX = lineNumbersRight + GUTTER_LINE_NUMBERS_AND_ICONS_GAP;
        int borderX = iconsX + GUTTER_NORMAL + GUTTER_ICONS_RIGHT_PADDING;
        int textX = borderX + 1 + GUTTER_LINE_NUMBERS_AND_ICONS_GAP + EDITOR_LEFT_GAP;

        painter.border(borderX, 0, 1, height);

        int line = 0;
        for (int y = OUTER_PADDING; y < height; y += BLOCK_HEIGHT + LINES_GAP, line++) {
            int lineNumberWidth = line < 9 ? GUTTER_SMALL : GUTTER_NORMAL;
            painter.block(lineNumbersRight - lineNumberWidth, y, lineNumberWidth, BLOCK_HEIGHT);

            if (isGutterIconLine(line)) {
                painter.block(iconsX, y, GUTTER_NORMAL, BLOCK_HEIGHT);
            }

            int[] blocks = EDITOR_LINES[line % EDITOR_LINES.length];
            if (blocks.length == 0) {
                continue;
            }
            int x = textX + INDENT_WIDTH * blocks[0];
            for (int i = 1; i < blocks.length && x < width; i++) {
                painter.block(x, y, blocks[i], BLOCK_HEIGHT);
                x += blocks[i] + BLOCKS_GAP;
            }
        }
    }

    private static boolean isGutterIconLine(int line) {
        for (int iconLine : GUTTER_ICON_LINES) {
            if (iconLine == line) {
                return true;
            }
        }
        return false;
    }
}
