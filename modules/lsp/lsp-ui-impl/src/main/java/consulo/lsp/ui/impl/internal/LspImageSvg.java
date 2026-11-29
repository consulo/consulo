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

import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.attributes.ViewBox;
import consulo.headless.ui.impl.HeadlessAppendRightImage;
import consulo.headless.ui.impl.HeadlessCanvasImage;
import consulo.headless.ui.impl.HeadlessEffectImage;
import consulo.headless.ui.impl.HeadlessLayeredImage;
import consulo.headless.ui.impl.HeadlessLazyImage;
import consulo.headless.ui.impl.HeadlessStatedImage;
import consulo.logging.Logger;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import consulo.ui.image.IconLibraryManager;
import consulo.ui.image.Image;
import consulo.ui.image.ImageKey;
import consulo.ui.impl.image.BaseIconLibraryImpl;
import consulo.ui.impl.image.BaseIconLibraryManager;
import consulo.ui.impl.image.ImageReference;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

/**
 * Reads an icon of an icon library back as the SVG text it was loaded from, and finds the library icon an image that
 * is composed of several is built on.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public final class LspImageSvg {
    private static final Logger LOG = Logger.getInstance(LspImageSvg.class);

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
        return unwrap(image) instanceof ImageKey imageKey ? imageKey.getGroupId() + "@" + imageKey.getImageId() : null;
    }

    /**
     * @return the colour as {@code #rrggbb} when the image is nothing but a swatch of one colour, null otherwise
     */
    public static @Nullable String toColor(@Nullable Image image) {
        if (!(unwrap(image) instanceof HeadlessCanvasImage canvasImage)) {
            return null;
        }

        ColorValue color = canvasImage.getFillColor();
        if (color == null) {
            return null;
        }

        RGBColor rgb = color.toRGB();
        return String.format("#%02x%02x%02x", rgb.getRed(), rgb.getGreen(), rgb.getBlue());
    }

    /**
     * @return the keys of all icons of the light icon library, sorted
     */
    public static List<String> listKeys() {
        List<String> keys = new ArrayList<>();
        if (IconLibraryManager.get() instanceof BaseIconLibraryManager iconLibraryManager) {
            BaseIconLibraryImpl library = iconLibraryManager.getLibrary(IconLibraryManager.LIGHT_LIBRARY_ID);
            if (library != null) {
                library.forEachIcon((groupId, imageId) -> keys.add(groupId + "@" + imageId));
            }
        }
        Collections.sort(keys);
        return keys;
    }

    /**
     * Follows an image that is composed of others down to the one it is built on.
     */
    private static @Nullable Image unwrap(@Nullable Image image) {
        Image current = image;
        for (int depth = 0; depth < MAX_DEPTH && current != null; depth++) {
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
                return current;
            }
        }
        return null;
    }

    /**
     * @return the icon drawn into a square picture of the given size, as PNG encoded with Base64
     */
    public static @Nullable String toPng(String key, boolean dark, int size) {
        String svg = toSvg(key, dark);
        if (svg == null || size <= 0) {
            return null;
        }

        try {
            SVGDocument document = new SVGLoader().load(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
            if (document == null) {
                return null;
            }

            BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = image.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                document.render((Component) null, graphics, new ViewBox(0, 0, size, size));
            }
            finally {
                graphics.dispose();
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        }
        catch (Exception e) {
            LOG.warn("Cannot draw " + key, e);
            return null;
        }
    }

    private LspImageSvg() {
    }
}
