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

        LspStyle style = LspStyleManager.INSTANCE.getCurrentStyle();
        String libraryId = dark ? style.getDarkIconLibraryId() : style.getIconLibraryId();
        ImageReference reference = iconLibraryManager.resolveImage(libraryId, imageKey);
        if (reference instanceof LspImageReference lspReference && lspReference.isSVG()) {
            return new String(lspReference.getData(), StandardCharsets.UTF_8);
        }
        return null;
    }

    public static @Nullable String toSvg(String key, boolean dark) {
        int open = key.indexOf('[');
        if (open > 0 && key.endsWith("]")) {
            return composeSvg(key.substring(0, open), splitArguments(key.substring(open + 1, key.length() - 1)), dark);
        }
        ImageKey imageKey = ImageKey.fromString(key, Image.DEFAULT_ICON_SIZE, Image.DEFAULT_ICON_SIZE);
        return imageKey == null ? null : toSvg((Image) imageKey, dark);
    }

    /**
     * The key of an icon: {@code group@id} for an icon of a library, and for one composed of others what it is made
     * of - {@code layered[a,b]}, {@code right[a,b]}, {@code alpha[0.5,a]}, {@code grayed[a]} - which {@link #toSvg(String, boolean)}
     * draws again from the icons of the library.
     */
    public static @Nullable String toKey(@Nullable Image image) {
        return toKey(image, 0);
    }

    private static @Nullable String toKey(@Nullable Image image, int depth) {
        if (image == null || depth > MAX_DEPTH) {
            return null;
        }
        switch (image) {
            case ImageKey imageKey -> {
                return imageKey.getGroupId() + "@" + imageKey.getImageId();
            }
            case HeadlessLazyImage lazyImage -> {
                return toKey(lazyImage.resolve(), depth + 1);
            }
            case HeadlessStatedImage<?> statedImage -> {
                return toKey(statedImage.resolve(), depth + 1);
            }
            case HeadlessLayeredImage layeredImage -> {
                List<String> layers = new ArrayList<>();
                for (Image layer : layeredImage.getLayers()) {
                    String layerKey = toKey(layer, depth + 1);
                    if (layerKey != null) {
                        layers.add(layerKey);
                    }
                }
                if (layers.isEmpty()) {
                    return null;
                }
                return layers.size() == 1 ? layers.getFirst() : "layered[" + String.join(",", layers) + "]";
            }
            case HeadlessAppendRightImage appendRightImage -> {
                String left = toKey(appendRightImage.getLeft(), depth + 1);
                String right = toKey(appendRightImage.getRight(), depth + 1);
                if (left == null || right == null) {
                    return left != null ? left : right;
                }
                return "right[" + left + "," + right + "]";
            }
            case HeadlessEffectImage effectImage -> {
                String base = toKey(effectImage.getBase(), depth + 1);
                if (base == null) {
                    return null;
                }
                String effect = effectImage.getEffect();
                if (effect.equals("grayed")) {
                    return "grayed[" + base + "]";
                }
                if (effect.startsWith("transparent(") && effect.endsWith(")")) {
                    return "alpha[" + effect.substring("transparent(".length(), effect.length() - 1) + "," + base + "]";
                }
                // a resize, a colour or a text over the icon the client draws as the icon itself
                return base;
            }
            default -> {
                return null;
            }
        }
    }

    private static @Nullable String composeSvg(String kind, List<String> arguments, boolean dark) {
        int size = Image.DEFAULT_ICON_SIZE;
        StringBuilder body = new StringBuilder();
        int width = size;
        switch (kind) {
            case "layered" -> {
                for (String layer : arguments) {
                    String svg = toSvg(layer, dark);
                    if (svg != null) {
                        body.append(image(0, size, svg, ""));
                    }
                }
            }
            case "right" -> {
                if (arguments.size() != 2) {
                    return null;
                }
                String left = toSvg(arguments.get(0), dark);
                String right = toSvg(arguments.get(1), dark);
                if (left == null || right == null) {
                    return null;
                }
                width = size * 2;
                body.append(image(0, size, left, "")).append(image(size, size, right, ""));
            }
            case "alpha" -> {
                String svg = arguments.size() == 2 ? toSvg(arguments.get(1), dark) : null;
                if (svg == null) {
                    return null;
                }
                body.append(image(0, size, svg, " opacity=\"" + arguments.get(0) + "\""));
            }
            case "grayed" -> {
                String svg = arguments.size() == 1 ? toSvg(arguments.get(0), dark) : null;
                if (svg == null) {
                    return null;
                }
                body.append("<defs><filter id=\"grayed\"><feColorMatrix type=\"saturate\" values=\"0\"/></filter></defs>");
                body.append(image(0, size, svg, " filter=\"url(#grayed)\" opacity=\"0.5\""));
            }
            default -> {
                return null;
            }
        }
        if (body.isEmpty()) {
            return null;
        }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\"" + width
            + "\" height=\"" + size + "\" viewBox=\"0 0 " + width + " " + size + "\">" + body + "</svg>";
    }

    /**
     * An icon placed in a composed one: as a picture of its own, so the ids and the box of each icon stay apart.
     */
    private static String image(int x, int size, String svg, String attributes) {
        String uri = "data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
        return "<image x=\"" + x + "\" y=\"0\" width=\"" + size + "\" height=\"" + size + "\"" + attributes
            + " href=\"" + uri + "\" xlink:href=\"" + uri + "\"/>";
    }

    private static List<String> splitArguments(String text) {
        List<String> arguments = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '[') {
                depth++;
            }
            else if (c == ']') {
                depth--;
            }
            else if (c == ',' && depth == 0) {
                arguments.add(text.substring(start, i));
                start = i + 1;
            }
        }
        arguments.add(text.substring(start));
        return arguments;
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
