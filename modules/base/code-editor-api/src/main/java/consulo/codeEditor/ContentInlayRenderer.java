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
package consulo.codeEditor;

/**
 * An inline inlay given by its content alone - its images and texts - which every frontend lays out, draws and clicks
 * itself, so the renderer neither measures nor paints: it says what the inlay shows and answers a click on a part of it.
 *
 * @author VISTALL
 * @since 2026-12-10
 */
public interface ContentInlayRenderer extends EditorCustomElementRenderer {
    /**
     * Room around the content: the margin outside the chip the content is drawn on, and the padding inside it.
     */
    int MARGIN = 2;
    int PADDING = 4;

    @Override
    InlayContent getContent(Inlay<?> inlay);

    /**
     * The width the editor measures for the content; this is only what an editor which cannot measure it falls back to.
     */
    @Override
    default int calcWidthInPixels(Inlay<?> inlay) {
        int width = 2 * (MARGIN + PADDING);
        for (InlayContentSegment segment : getContent(inlay).segments()) {
            if (segment.image() != null) {
                width += segment.image().getWidth();
            }
            width += segment.text().length() * Math.max(1, inlay.getEditor().getLineHeight() / 2);
        }
        return width;
    }
}
