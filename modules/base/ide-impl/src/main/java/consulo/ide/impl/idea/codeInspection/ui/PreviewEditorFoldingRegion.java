// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.ide.impl.idea.codeInspection.ui;

/**
 * @param startLine the first line of the region
 * @param endLine   the line after the last one
 */
record PreviewEditorFoldingRegion(int startLine, int endLine) implements Comparable<PreviewEditorFoldingRegion> {
    boolean contain(int position) {
        return startLine <= position && endLine > position;
    }

    @Override
    public int compareTo(PreviewEditorFoldingRegion o) {
        return Integer.compare(startLine, o.startLine);
    }
}
