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
package consulo.lsp.ui.impl.internal;

import consulo.headless.ui.impl.HeadlessAppendRightImage;
import consulo.headless.ui.impl.HeadlessEffectImage;
import consulo.headless.ui.impl.HeadlessLayeredImage;
import consulo.headless.ui.impl.HeadlessLazyImage;
import consulo.headless.ui.impl.HeadlessStatedImage;
import consulo.ui.image.IconLibraryManager;
import consulo.ui.image.Image;
import consulo.ui.image.ImageKey;
import consulo.ui.impl.image.BaseIconLibraryManager;
import consulo.ui.impl.image.ImageReference;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;

/**
 * Reads an icon of an icon library back as the SVG text it was loaded from, and finds the library icon an image that
 * is composed of several is built on.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public final class LspImageSvg {
    private static final int MAX_DEPTH = 16;

    public static @Nullable String toSvg(Image image, boolean dark) {
        if (!(image instanceof ImageKey imageKey)) {
            return null;
        }

        if (!(IconLibraryManager.get() instanceof BaseIconLibraryManager iconLibraryManager)) {
            return null;
        }

        String libraryId = dark ? IconLibraryManager.DARK_LIBRARY_ID : IconLibraryManager.LIGHT_LIBRARY_ID;
        ImageReference reference = iconLibraryManager.resolveImage(libraryId, imageKey);
        if (reference instanceof LspImageReference lspReference && lspReference.isSVG()) {
            return new String(lspReference.getData(), StandardCharsets.UTF_8);
        }
        return null;
    }

    public static @Nullable String toSvg(String key, boolean dark) {
        ImageKey imageKey = ImageKey.fromString(key, Image.DEFAULT_ICON_SIZE, Image.DEFAULT_ICON_SIZE);
        return imageKey == null ? null : toSvg((Image) imageKey, dark);
    }

    public static @Nullable String toKey(@Nullable Image image) {
        Image current = image;
        for (int depth = 0; depth < MAX_DEPTH && current != null; depth++) {
            if (current instanceof ImageKey imageKey) {
                return imageKey.getGroupId() + "@" + imageKey.getImageId();
            }

            if (current instanceof HeadlessLayeredImage layeredImage) {
                Image base = null;
                for (Image layer : layeredImage.getLayers()) {
                    if (layer != null) {
                        base = layer;
                        break;
                    }
                }
                current = base;
            }
            else if (current instanceof HeadlessLazyImage lazyImage) {
                current = lazyImage.resolve();
            }
            else if (current instanceof HeadlessStatedImage<?> statedImage) {
                current = statedImage.resolve();
            }
            else if (current instanceof HeadlessEffectImage effectImage) {
                current = effectImage.getBase();
            }
            else if (current instanceof HeadlessAppendRightImage appendRightImage) {
                current = appendRightImage.getLeft();
            }
            else {
                return null;
            }
        }
        return null;
    }

    private LspImageSvg() {
    }
}
