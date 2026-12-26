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

import consulo.colorScheme.TextAttributes;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ComponentEvent;

import java.awt.*;
import java.awt.geom.Rectangle2D;

/**
 * A custom fold region given by its content alone, which every frontend lays out, draws and clicks itself - the renderer
 * neither measures nor paints. The counterpart of {@link ContentInlayRenderer} for {@link CustomFoldRegion}.
 * <p>
 * The frontend asks for the content again whenever the region was {@link CustomFoldRegion#update() updated}.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public interface ContentFoldRegionRenderer extends CustomFoldRegionRenderer {
    FoldRegionContent getContent(CustomFoldRegion region);

    /**
     * Called by the frontend once it has laid the content out; the region is updated by the caller afterwards, and takes
     * this size from then on.
     */
    void setContentSize(int width, int height);

    /**
     * @param href  the target of the link exactly as the content has it
     * @param event the click, measured against the component of the editor
     */
    @RequiredUIAccess
    void handleLinkClick(CustomFoldRegion region, String href, ComponentEvent<?> event);

    @Override
    default void paint(CustomFoldRegion region, Graphics2D g, Rectangle2D targetRegion, TextAttributes textAttributes) {
        // the frontend draws the content
    }
}
