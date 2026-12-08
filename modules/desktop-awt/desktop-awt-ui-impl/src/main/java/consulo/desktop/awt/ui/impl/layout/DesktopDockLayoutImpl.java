/*
 * Copyright 2013-2016 consulo.io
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
package consulo.desktop.awt.ui.impl.layout;

import consulo.desktop.awt.ui.impl.DesktopSpace;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.StaticPosition;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.internal.LayoutVisualOrder;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.Layout;
import consulo.ui.layout.LayoutStyle;

import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.util.function.Consumer;

/**
 * @author VISTALL
 * @since 2016-06-09
 */
public class DesktopDockLayoutImpl extends DesktopLayoutBase<JPanel, StaticPosition> implements DockLayout {
    public DesktopDockLayoutImpl(Space gap) {
        int gapInPixels = DesktopSpace.toPixels(gap);
        initDefaultPanel(new FittingBorderLayout(gapInPixels));
    }

    /**
     * A border layout hands a side its preferred width whatever the width of the container is, so a side wider
     * than the container hangs out of it. Here such a side is cut down to the room there is - what it holds can
     * then shrink or trim itself.
     */
    private static class FittingBorderLayout extends BorderLayout {
        FittingBorderLayout(int gap) {
            super(gap, gap);
        }

        @Override
        public void layoutContainer(Container target) {
            super.layoutContainer(target);

            synchronized (target.getTreeLock()) {
                Insets insets = target.getInsets();
                int left = insets.left;
                int right = target.getWidth() - insets.right;

                java.awt.Component west = visible(getLayoutComponent(target, WEST));
                java.awt.Component east = visible(getLayoutComponent(target, EAST));

                if (west != null && west.getX() + west.getWidth() > right) {
                    west.setBounds(west.getX(), west.getY(), Math.max(0, right - west.getX()), west.getHeight());
                }

                if (east != null) {
                    int start = west == null ? left : Math.min(right, west.getX() + west.getWidth() + getHgap());
                    if (east.getX() < start) {
                        east.setBounds(start, east.getY(), Math.max(0, right - start), east.getHeight());
                    }
                }
            }
        }

        private static java.awt.@Nullable Component visible(java.awt.@Nullable Component component) {
            return component != null && component.isVisible() ? component : null;
        }
    }

    @Override
    protected Object convertConstraints(StaticPosition constraint) {
        return switch (constraint) {
            case TOP -> BorderLayout.NORTH;
            case BOTTOM -> BorderLayout.SOUTH;
            case LEFT -> BorderLayout.WEST;
            case RIGHT -> BorderLayout.EAST;
            case CENTER -> BorderLayout.CENTER;
            default -> throw new IllegalArgumentException(constraint.name());
        };
    }

    @Override
    public Layout<StaticPosition> add(Component component, StaticPosition constraint) {
        set(component, convertConstraints(constraint));
        return this;
    }

    @Override
    public void forEachChild(@RequiredUIAccess Consumer<Component> consumer) {
        BorderLayout layout = (BorderLayout) toAWTComponent().getLayout();
        for (StaticPosition position : LayoutVisualOrder.DOCK_POSITIONS) {
            DesktopLayoutChildren.accept(layout.getLayoutComponent(convertConstraints(position)), consumer);
        }
    }

    protected void set(Component component, Object constraints) {
        JPanel panel = toAWTComponent();

        BorderLayout layout = (BorderLayout) panel.getLayout();
        java.awt.Component old = layout.getLayoutComponent(constraints);
        if (old != null) {
            panel.remove(old);
        }

        panel.add(DesktopLayoutChildren.toAWT(component), constraints);
        panel.revalidate();
        panel.repaint();
    }

    @Override
    public void addStyle(LayoutStyle style) {
        if (style == LayoutStyle.TRANSPARENT_BACKGROUND) {
            toAWTComponent().setOpaque(false);
        }
    }
}
