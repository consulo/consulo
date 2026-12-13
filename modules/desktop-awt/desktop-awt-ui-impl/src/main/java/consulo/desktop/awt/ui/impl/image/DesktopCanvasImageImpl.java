/*
 * Copyright 2013-2018 consulo.io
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
package consulo.desktop.awt.ui.impl.image;

import consulo.ui.ex.awt.util.GraphicsUtil;
import consulo.ui.ex.awt.JBUI;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.UIModificationTracker;
import consulo.desktop.awt.ui.impl.image.canvas.DesktopCanvas2DImpl;
import consulo.ui.image.Image;
import consulo.ui.image.canvas.Canvas2D;
import org.jspecify.annotations.Nullable;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;

/**
 * @author VISTALL
 * @since 2018-06-15
 */
public class DesktopCanvasImageImpl extends JBUI.RasterJBIcon implements Image, DesktopAWTImage {
  private static final UIModificationTracker ourUIModificationTracker = UIModificationTracker.getInstance();

  private final int myWidth;
  private final int myHeight;
  private final Consumer<Canvas2D> myCanvas2DConsumer;
  // images drawn on the canvas are taken from this icon library (e.g. the inverse one), null - as they are
  private final @Nullable String myForceLibraryId;

  private long myModificationCount;
  private java.awt.Image myImage;

  public DesktopCanvasImageImpl(int width, int height, Consumer<Canvas2D> canvas2DConsumer, @Nullable String forceLibraryId) {
    myWidth = width;
    myHeight = height;
    myCanvas2DConsumer = canvas2DConsumer;
    myForceLibraryId = forceLibraryId;
  }

  @Override
  public void paintIcon(Component c, Graphics g, int x, int y) {
    JBUI.ScaleContext ctx = JBUI.ScaleContext.create((Graphics2D)g);

    if (updateScaleContext(ctx) || myModificationCount != ourUIModificationTracker.getModificationCount()) {
      myImage = null;
    }

    if (myImage == null) {
      BufferedImage image = UIUtil.createImage(g, myWidth, myHeight, BufferedImage.TYPE_INT_ARGB);
      Graphics graphics = image.createGraphics();
      GraphicsUtil.setupAAPainting(graphics);

      DesktopCanvas2DImpl canvas2D = new DesktopCanvas2DImpl((Graphics2D)graphics, myForceLibraryId);
      myCanvas2DConsumer.accept(canvas2D);

      myModificationCount = ourUIModificationTracker.getModificationCount();
      myImage = image;
    }

    UIUtil.drawImage(g, myImage, x, y, c);
  }

  @Override
  public int getHeight() {
    return getIconHeight();
  }

  @Override
  public int getWidth() {
    return getIconWidth();
  }

  @Override
  public int getIconWidth() {
    return JBUI.scale(myWidth);
  }

  @Override
  public int getIconHeight() {
    return JBUI.scale(myHeight);
  }

  @Override
  public DesktopAWTImage copyWithNewSize(int width, int height) {
    // canvas scaling is uniform
    double scale = Math.min((double)width / Math.max(1, myWidth), (double)height / Math.max(1, myHeight));
    return new DesktopCanvasImageImpl(width, height, canvas -> {
      canvas.scale(scale);
      myCanvas2DConsumer.accept(canvas);
    }, myForceLibraryId);
  }

  /**
   * The images the consumer draws follow the library too - a badge overlay of an icon gets the inverse icon.
   */
  @Override
  public DesktopAWTImage copyWithForceLibraryId(String libraryId) {
    return new DesktopCanvasImageImpl(myWidth, myHeight, myCanvas2DConsumer, libraryId);
  }
}
