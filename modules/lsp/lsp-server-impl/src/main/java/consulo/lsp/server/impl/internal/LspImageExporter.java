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
     * @param key the group and the id of an icon, joined by {@code @}
     * @return the icon as SVG text, or null when there is no such icon or it cannot be given in that form
     */
    @Nullable String toSvg(String key, boolean dark);
}
