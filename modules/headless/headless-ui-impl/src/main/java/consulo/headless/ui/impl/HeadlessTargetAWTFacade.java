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
package consulo.headless.ui.impl;

import consulo.annotation.DeprecationInfo;
import consulo.ui.Rectangle2D;
import consulo.ui.Size2D;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import consulo.ui.ex.awtUnsafe.internal.TargetAWTFacade;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;

/**
 * @author VISTALL
 * @since 2026-09-23
 */
@Deprecated
@DeprecationInfo("AWT dep - must removed")
@SuppressWarnings("NullAway")
public class HeadlessTargetAWTFacade implements TargetAWTFacade {
    private static class IconWrapper implements Icon {
        private final Image myImage;

        private IconWrapper(Image image) {
            myImage = image;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {

        }

        @Override
        public int getIconWidth() {
            return myImage.getWidth();
        }

        @Override
        public int getIconHeight() {
            return myImage.getHeight();
        }
    }


    @Override
    public Dimension to(Size2D size) {
        return new Dimension(size.width(), size.height());
    }

    @Override
    public Color to(RGBColor color) {
        return new java.awt.Color(color.getRed(), color.getGreen(), color.getBlue(), color.getAlpha());
    }

    @Override
    public Color to(@Nullable ColorValue colorValue) {
        return colorValue == null ? null : to(colorValue.toRGB());
    }

    @Override
    public Rectangle to(@Nullable Rectangle2D rectangle2D) {
        if (rectangle2D == null) {
            return null;
        }
        return new Rectangle(rectangle2D.minX(), rectangle2D.minY(), rectangle2D.width(), rectangle2D.height());
    }

    @Override
    public Component to(consulo.ui.@Nullable Component component) {
        return null;
    }

    /**
     * {@code null} for a component this frontend never made, which is a question worth asking rather than a mistake -
     * a popup handed a point measured against something else falls back to placing itself.
     */
    @Override
    public consulo.ui.@Nullable Component from(@Nullable Component component) {
        return null;
    }

    @Override
    public Window to(consulo.ui.@Nullable Window component) {
        return null;
    }

    @Override
    public consulo.ui.Window from(@Nullable Window component) {
        return null;
    }

    @Override
    public Rectangle2D from(@Nullable Rectangle rectangle) {
        if (rectangle == null) {
            return null;
        }
        return new Rectangle2D(rectangle.x, rectangle.y, rectangle.width, rectangle.height);
    }

    @Override
    public RGBColor from(@Nullable Color color) {
        if (color == null) {
            return null;
        }
        return new RGBColor(color.getRed(), color.getGreen(), color.getBlue(), color.getAlpha() / 255f);
    }

    @Override
    public Icon to(@Nullable Image image) {
        if (image == null) {
            return null;
        }

        if (image instanceof Icon) {
            return (Icon) image;
        }

        return new IconWrapper(image);
    }

    @Override
    public Image from(@Nullable Icon icon) {
        if (icon == null) {
            return null;
        }

        if (icon instanceof IconWrapper) {
            return ((IconWrapper) icon).myImage;
        }

        if (icon instanceof Image) {
            return (Image) icon;
        }

        return null;
    }


    @Override
    public Font to(consulo.ui.font.Font font) {
        return new Font(font.getName(), font.getFontStyle(), font.getFontSize());
    }

    @Override
    public consulo.ui.Component wrap(Component component) {
        return null;
    }
}
