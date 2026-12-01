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
package consulo.lsp.server.impl.internal;

import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Turns an image of the platform into something that can be sent to the client. How an image is kept is up to the
 * frontend, so the frontend supplies this.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public interface LspImageExporter {
    /**
     * @return the image as SVG text, or null when it cannot be given in that form
     */
    @Nullable String toSvg(Image image, boolean dark);

    /**
     * @return the key of the icon the image is, or is built on when it is composed of several, joined by {@code @};
     * null when there is no such icon behind it
     */
    @Nullable String toKey(Image image);

    /**
     * @return the colour as {@code #rrggbb} when the image is nothing but a swatch of one colour, null otherwise
     */
    @Nullable String toColor(Image image);

    /**
     * @return the keys of all icons of the icon libraries, sorted
     */
    List<String> listKeys();

    /**
     * @param key the group and the id of an icon, joined by {@code @}
     * @return the icon as SVG text, or null when there is no such icon or it cannot be given in that form
     */
    @Nullable String toSvg(String key, boolean dark);

    /**
     * @param size the width and the height of the picture, in pixels
     * @return the icon drawn as a PNG picture and encoded as Base64, or null when it cannot be drawn
     */
    @Nullable String toPng(String key, boolean dark, int size);
}
