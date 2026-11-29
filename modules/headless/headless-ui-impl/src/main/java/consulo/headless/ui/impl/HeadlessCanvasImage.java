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

import consulo.ui.color.ColorValue;
import consulo.ui.image.Image;
import consulo.ui.image.canvas.Canvas2D;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Proxy;
import java.util.function.Consumer;

/**
 * An image that is drawn by code. Nothing is painted here, but the drawing is kept, so what it would paint can
 * still be asked: a drawing that only fills one rectangle is a swatch of a colour.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public final class HeadlessCanvasImage implements Image {
    private final int myWidth;
    private final int myHeight;
    private final Consumer<Canvas2D> myDrawing;

    public HeadlessCanvasImage(int width, int height, Consumer<Canvas2D> drawing) {
        myWidth = width;
        myHeight = height;
        myDrawing = drawing;
    }

    @Override
    public int getWidth() {
        return myWidth;
    }

    @Override
    public int getHeight() {
        return myHeight;
    }

    /**
     * @return the colour of the image when all it draws is one filled rectangle, null for any other drawing
     */
    public @Nullable ColorValue getFillColor() {
        ColorValue[] fillStyle = new ColorValue[1];
        ColorValue[] filled = new ColorValue[1];
        int[] calls = new int[1];
        boolean[] other = new boolean[1];

        Canvas2D recorder = (Canvas2D) Proxy.newProxyInstance(
            Canvas2D.class.getClassLoader(),
            new Class<?>[]{Canvas2D.class},
            (proxy, method, args) -> {
                String name = method.getName();
                if ("setFillStyle".equals(name) && args != null && args.length == 1 && args[0] instanceof ColorValue color) {
                    fillStyle[0] = color;
                }
                else if ("fillRect".equals(name)) {
                    filled[0] = fillStyle[0];
                    calls[0]++;
                }
                else if (method.getDeclaringClass() != Object.class) {
                    other[0] = true;
                }

                Class<?> returnType = method.getReturnType();
                if (returnType == boolean.class) {
                    return Boolean.FALSE;
                }
                if (returnType == int.class) {
                    return 0;
                }
                if (returnType == long.class) {
                    return 0L;
                }
                if (returnType == float.class) {
                    return 0f;
                }
                if (returnType == double.class) {
                    return 0d;
                }
                return null;
            }
        );

        try {
            myDrawing.accept(recorder);
        }
        catch (RuntimeException e) {
            return null;
        }
        return calls[0] == 1 && !other[0] ? filled[0] : null;
    }

    @Override
    public String toString() {
        return "canvas(" + myWidth + "x" + myHeight + ")";
    }
}
