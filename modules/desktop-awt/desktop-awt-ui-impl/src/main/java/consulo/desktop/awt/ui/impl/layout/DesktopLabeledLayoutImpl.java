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

import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.ex.awt.IdeBorderFactory;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.LayoutConstraint;

import javax.swing.*;
import javax.swing.border.TitledBorder;
import java.awt.*;

/**
 * @author VISTALL
 * @since 2016-06-15
 */
public class DesktopLabeledLayoutImpl extends DesktopLayoutBase<JPanel, LayoutConstraint> implements LabeledLayout {
    class LabelJPanel extends MyJPanel {
        private final LocalizeValue myLabelValue;

        private boolean myIndent = true;

        private LabelJPanel(LayoutManager layout, LocalizeValue labelValue) {
            super(layout);
            myLabelValue = labelValue;
        }

        @Override
        public void updateUI() {
            super.updateUI();

            updateBorder();
        }

        @Override
        public Dimension getPreferredSize() {
            return fitTitle(super.getPreferredSize());
        }

        @Override
        public Dimension getMinimumSize() {
            return fitTitle(super.getMinimumSize());
        }

        /**
         * A panel lays out only its children - without this its title is cut when the content is narrower.
         */
        private Dimension fitTitle(Dimension size) {
            if (getBorder() instanceof TitledBorder titledBorder) {
                int titleWidth = titledBorder.getMinimumSize(this).width;
                if (titleWidth > size.width) {
                    return new Dimension(titleWidth, size.height);
                }
            }
            return size;
        }

        public void updateBorder() {
            // first component create
            if (myLabelValue != null) {
                setBorder(IdeBorderFactory.createTitledBorder(myLabelValue.get(), myIndent));
            }
        }
    }

    private final LocalizeValue myLabel;

    public DesktopLabeledLayoutImpl(LocalizeValue label) {
        myLabel = label;
    }

    @Override
    protected JPanel createComponent() {
        LabelJPanel component = new LabelJPanel(new BorderLayout(), myLabel);
        component.updateBorder();
        return component;
    }

    @Override
    public LocalizeValue getLabel() {
        return myLabel;
    }

    @Override
    public LabeledLayout add(Component component, LayoutConstraint constraint) {
        addImpl(component, BorderLayout.CENTER);
        return this;
    }

    @Override
    public void addStyle(LabeledLayoutStyle style) {
        switch (style) {
            case TRANSPARENT_BACKGROUND -> toAWTComponent().setOpaque(false);
            case NO_INDENT -> {
                LabelJPanel component = (LabelJPanel) toAWTComponent();
                component.myIndent = false;
                component.updateBorder();
            }
        }
    }
}
