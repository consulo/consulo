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
package consulo.desktop.awt.ui.impl;

import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.ex.awt.CellRendererPanel;
import consulo.ui.ex.awt.JBUI;
import consulo.ui.ex.awt.SimpleColoredComponent;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.awt.tree.NodeRenderer;
import consulo.ui.ex.awt.tree.TreeUtil;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.font.Font;
import org.jspecify.annotations.Nullable;

import javax.swing.JTree;
import javax.swing.tree.TreeCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Objects;

/**
 * @author VISTALL
 * @since 2026-10-10
 */
class DesktopTreeCellRenderer extends CellRendererPanel implements TreeCellRenderer {
    private final NodeRenderer myTextRenderer = new NodeRenderer();
    private final DesktopTextItemSuffixComponent mySuffixComponent = new DesktopTextItemSuffixComponent();
    private final CellRendererPanel myLinesPanel = new CellRendererPanel(new GridLayout(0, 1));

    private @Nullable Font myTextFont;

    DesktopTreeCellRenderer() {
        super(new BorderLayout());

        add(myTextRenderer, BorderLayout.CENTER);
        add(mySuffixComponent, BorderLayout.EAST);
        add(myLinesPanel, BorderLayout.SOUTH);
    }

    @Override
    public Component getTreeCellRendererComponent(
        JTree tree,
        Object value,
        boolean selected,
        boolean expanded,
        boolean leaf,
        int row,
        boolean hasFocus
    ) {
        setPreferredSize(null);

        DesktopTreeRowDecoration decoration = decorationOf(value);

        Font font = decoration.font();
        if (!Objects.equals(font, myTextFont)) {
            myTextFont = font;
            myTextRenderer.setFont(font == null ? null : TargetAWT.to(font));
        }

        myTextRenderer.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);

        mySuffixComponent.update(
            decoration.suffixText(),
            decoration.suffixIcon(),
            selected && hasFocus ? UIUtil.getTreeSelectionForeground(true) : null,
            tree.getFont()
        );

        updateLines(tree, decoration.lines(), selected && hasFocus ? UIUtil.getTreeSelectionForeground(true) : null);

        return this;
    }

    private void updateLines(JTree tree, List<DesktopTreeRowDecoration.Line> lines, @Nullable Color selectionForeground) {
        myLinesPanel.removeAll();
        myLinesPanel.setVisible(!lines.isEmpty());
        if (lines.isEmpty()) {
            return;
        }

        for (DesktopTreeRowDecoration.Line line : lines) {
            SimpleColoredComponent component = new SimpleColoredComponent();
            component.setOpaque(false);
            component.setFont(myTextFont == null ? tree.getFont() : TargetAWT.to(myTextFont));
            component.setForeground(myTextRenderer.getForeground());
            component.setIpad(new Insets(0, myTextRenderer.getFragmentOffset(line.alignedWith()), 0, 0));
            for (DesktopTreeRowDecoration.Fragment fragment : line.fragments()) {
                if (fragment.icon() != null) {
                    component.appendIcon(fragment.icon());
                    continue;
                }
                component.append(
                    fragment.text(),
                    selectionForeground == null
                        ? fragment.attributes()
                        : new SimpleTextAttributes(fragment.attributes().getStyle(), selectionForeground)
                );
            }
            myLinesPanel.add(component);
        }
        myLinesPanel.setBorder(JBUI.Borders.emptyBottom(2));
    }

    private static DesktopTreeRowDecoration decorationOf(Object value) {
        Object userObject = value instanceof DesktopTreeNodeDescriptor ? value : TreeUtil.getUserObject(value);
        if (userObject instanceof DesktopTreeNodeDescriptor<?> descriptor) {
            return descriptor.getDecoration();
        }
        return DesktopTreeRowDecoration.EMPTY;
    }

    @Override
    public @Nullable String getToolTipText() {
        return myTextRenderer.getToolTipText();
    }

    @Override
    public @Nullable String getToolTipText(MouseEvent event) {
        return myTextRenderer.getToolTipText();
    }
}
