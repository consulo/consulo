/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.ui.ex.awt;

import consulo.ui.ex.internal.ShrinkToFit;

import javax.swing.SwingConstants;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager2;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * This class is intended to lay out added components horizontally.
 * It allows to add them into the LEFT, CENTER, or RIGHT group, which are aligned separately.
 * Every group can contain any amount of components. The specified gap is added between components,
 * and the double gap is added between groups of components.
 * <p><b>NB!: this class must be modified together with the <code>VerticalLayout</code> class accordingly</b></p>
 *
 * @author Sergey.Malenkov
 * @see VerticalLayout
 */
public final class HorizontalLayout implements LayoutManager2 {
  public static final String LEFT = "LEFT";
  public static final String RIGHT = "RIGHT";
  public static final String CENTER = "CENTER";

  private final ArrayList<Component> myLeft = new ArrayList<>();
  private final ArrayList<Component> myRight = new ArrayList<>();
  private final ArrayList<Component> myCenter = new ArrayList<>();
  private final int myAlignment;
  private final int myGap;
  private final boolean myShrinkToFit;

  /**
   * Creates a layout with the specified gap.
   * All components will have preferred widths,
   * but their heights will be set according to the container.
   *
   * @param gap horizontal gap between components
   */
  public HorizontalLayout(int gap) {
    this(gap, false);
  }

  public HorizontalLayout(int gap, boolean shrinkToFit) {
    myGap = gap;
    myAlignment = -1;
    myShrinkToFit = shrinkToFit;
  }

  /**
   * Creates a layout with the specified gap and vertical alignment.
   * All components will have preferred sizes.
   *
   * @param gap       horizontal gap between components
   * @param alignment vertical alignment for components
   *
   * @see SwingConstants#TOP
   * @see SwingConstants#BOTTOM
   * @see SwingConstants#CENTER
   */
  public HorizontalLayout(int gap, int alignment) {
    myGap = gap;
    switch (alignment) {
      case SwingConstants.TOP:
      case SwingConstants.BOTTOM:
      case SwingConstants.CENTER:
        myAlignment = alignment;
        break;
      default:
        throw new IllegalArgumentException("unsupported alignment: " + alignment);
    }
    myShrinkToFit = false;
  }

  @Override
  public void addLayoutComponent(Component component, Object constraints) {
    if ((constraints == null) || (constraints instanceof String)) {
      addLayoutComponent((String)constraints, component);
    }
    else {
      throw new IllegalArgumentException("unsupported constraints: " + constraints);
    }
  }

  @Override
  public Dimension maximumLayoutSize(Container target) {
    return new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE);
  }

  @Override
  public float getLayoutAlignmentX(Container target) {
    return .5f;
  }

  @Override
  public float getLayoutAlignmentY(Container target) {
    return .5f;
  }

  @Override
  public void invalidateLayout(Container target) {
  }

  @Override
  public void addLayoutComponent(String name, Component component) {
    synchronized (component.getTreeLock()) {
      if (name == null || LEFT.equalsIgnoreCase(name)) {
        myLeft.add(component);
      }
      else if (CENTER.equalsIgnoreCase(name)) {
        myCenter.add(component);
      }
      else if (RIGHT.equalsIgnoreCase(name)) {
        myRight.add(component);
      }
      else {
        throw new IllegalArgumentException("unsupported name: " + name);
      }
    }
  }

  @Override
  public void removeLayoutComponent(Component component) {
    myLeft.remove(component);
    myRight.remove(component);
    myCenter.remove(component);
  }

  @Override
  public Dimension preferredLayoutSize(Container container) {
    return getPreferredSize(container, true);
  }

  @Override
  public Dimension minimumLayoutSize(Container container) {
    if (myShrinkToFit) {
      // the layout cuts a component down to its minimum width when it is given less than it asks for, so it can
      // do with the sum of those widths itself - otherwise nothing above it would ever give it less
      return getSize(container, false, HorizontalLayout::shrunkSize);
    }
    return getPreferredSize(container, false);
  }

  private static Dimension shrunkSize(Component component) {
    Dimension size = component.getPreferredSize();
    size.width = Math.min(size.width, component.getMinimumSize().width);
    return size;
  }

  @Override
  public void layoutContainer(Container container) {
    synchronized (container.getTreeLock()) {
      Insets insets = container.getInsets();
      int width = container.getWidth() - insets.left - insets.right;
      int height = container.getHeight() - insets.top - insets.bottom;

      Map<Component, Integer> widths = shrinkWidths(container, width);
      Function<Component, Dimension> sizer = component -> fittedSize(component, widths);

      Dimension left = getSize(myLeft, sizer);
      Dimension right = getSize(myRight, sizer);
      Dimension center = getSize(myCenter, sizer);

      int leftX = 0;
      if (left != null) {
        leftX = myGap + layout(myLeft, 0, height, insets, sizer);
      }
      int rightX = width;
      if (right != null) {
        rightX -= right.width;
      }
      if (rightX < leftX) {
        rightX = leftX;
      }
      if (center != null) {
        int centerX = (width - center.width) / 2;
        if (centerX > leftX) {
          int centerRightX = centerX + center.width + myGap + myGap;
          if (centerRightX > rightX) {
            centerX = rightX - center.width - myGap - myGap;
          }
        }
        if (centerX < leftX) {
          centerX = leftX;
        }
        centerX = myGap + layout(myCenter, centerX, height, insets, sizer);
        if (rightX < centerX) {
          rightX = centerX;
        }
      }
      if (right != null) {
        layout(myRight, rightX, height, insets, sizer);
      }
    }
  }

  private Map<Component, Integer> shrinkWidths(Container container, int width) {
    if (!myShrinkToFit) {
      return Map.of();
    }

    Insets insets = container.getInsets();
    int deficit = getPreferredSize(container, false).width - insets.left - insets.right - width;
    if (deficit <= 0) {
      return Map.of();
    }

    List<Component> shrinkable = new ArrayList<>();
    for (List<Component> list : List.of(myLeft, myCenter, myRight)) {
      for (Component component : list) {
        if (component.isVisible() && component.getMinimumSize().width < component.getPreferredSize().width) {
          shrinkable.add(component);
        }
      }
    }

    if (shrinkable.isEmpty()) {
      return Map.of();
    }

    int[] preferred = new int[shrinkable.size()];
    int[] minimum = new int[shrinkable.size()];
    for (int i = 0; i < shrinkable.size(); i++) {
      preferred[i] = shrinkable.get(i).getPreferredSize().width;
      minimum[i] = shrinkable.get(i).getMinimumSize().width;
    }

    int[] fitted = ShrinkToFit.widths(preferred, minimum, deficit);
    Map<Component, Integer> widths = new IdentityHashMap<>();
    for (int i = 0; i < shrinkable.size(); i++) {
      widths.put(shrinkable.get(i), fitted[i]);
    }
    return widths;
  }

  private static Dimension fittedSize(Component component, Map<Component, Integer> widths) {
    Dimension size = component.getPreferredSize();
    Integer width = widths.get(component);
    if (width != null) {
      size.width = width;
    }
    return size;
  }

  private int layout(ArrayList<Component> list, int x, int height, Insets insets, Function<Component, Dimension> sizer) {
    for (Component component : list) {
      if (component.isVisible()) {
        Dimension size = sizer.apply(component);
        int y = 0;
        if (myAlignment == -1) {
          size.height = height;
        }
        else if (myAlignment != SwingConstants.TOP) {
          y = height - size.height;
          if (myAlignment == SwingConstants.CENTER) {
            y /= 2;
          }
        }
        component.setBounds(x + insets.left, y + insets.top, size.width, size.height);
        x += size.width + myGap;
      }
    }
    return x;
  }

  private static Dimension join(Dimension result, int gap, Dimension size) {
    if (size == null) {
      return result;
    }
    if (result == null) {
      return new Dimension(size);
    }
    result.width += gap + size.width;
    if (result.height < size.height) {
      result.height = size.height;
    }
    return result;
  }

  private Dimension getSize(ArrayList<Component> list, Function<Component, Dimension> sizer) {
    Dimension result = null;
    for (Component component : list) {
      if (component.isVisible()) {
        result = join(result, myGap, sizer.apply(component));
      }
    }
    return result;
  }

  private Dimension getPreferredSize(Container container, boolean aligned) {
    return getSize(container, aligned, Component::getPreferredSize);
  }

  private Dimension getSize(Container container, boolean aligned, Function<Component, Dimension> sizer) {
    synchronized (container.getTreeLock()) {
      Dimension left = getSize(myLeft, sizer);
      Dimension right = getSize(myRight, sizer);
      Dimension center = getSize(myCenter, sizer);
      Dimension result = join(join(join(null, myGap + myGap, left), myGap + myGap, center), myGap + myGap, right);
      if (result == null) {
        result = new Dimension();
      }
      else if (aligned && center != null) {
        int leftWidth = left == null ? 0 : left.width;
        int rightWidth = right == null ? 0 : right.width;
        result.width += Math.abs(leftWidth - rightWidth);
      }
      Insets insets = container.getInsets();
      result.width += insets.left + insets.right;
      result.height += insets.top + insets.bottom;
      return result;
    }
  }
}
