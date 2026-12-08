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
package consulo.desktop.awt.ui.impl;

import consulo.desktop.awt.ui.impl.facade.FromSwingComponentWrapper;
import consulo.desktop.awt.ui.impl.base.DesktopSearchHighlight;
import consulo.desktop.awt.ui.impl.base.SwingComponentDelegate;
import consulo.desktop.awt.ui.impl.util.AWTFocusAdapterAsBlurListener;
import consulo.desktop.awt.ui.impl.util.AWTFocusAdapterAsFocusListener;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.ui.*;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.event.BlurEvent;
import consulo.ui.event.ComponentEventListener;
import consulo.ui.event.FocusEvent;
import consulo.ui.ex.awt.JBLabel;
import consulo.ui.ex.awt.JBUI;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.ex.internal.LabelTrim;
import consulo.ui.ex.internal.LocalizeValueWithMnemonic;
import consulo.ui.image.Image;
import consulo.ui.internal.SearchHighlightUtil;
import consulo.ui.util.TextWithMnemonic;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import javax.swing.plaf.basic.BasicHTML;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Insets;

/**
 * @author VISTALL
 * @since 2016-06-12
 */
class DesktopLabelImpl extends SwingComponentDelegate<DesktopLabelImpl.MyJLabel> implements Label {
    public class MyJLabel extends JBLabel implements FromSwingComponentWrapper {
        private LocalizeValue myTextValue;

        private HorizontalAlignment myHorizontalAlignment2 = HorizontalAlignment.LEFT;

        private ColorValue myForegroundColor;

        private @Nullable Length myMinWidth;

        private @Nullable String mySearchHighlight;

        private @Nullable LabelStyle myTrim;

        private @Nullable String myPaintedText;

        MyJLabel(LocalizeValue text, LabelOptions options) {
            super("");

            setHorizontalAlignment2(options.getHorizontalAlignment());

            myTextValue = text;

            updateText();
        }

        @Override
        public void updateUI() {
            super.updateUI();

            updateText();
        }

        
        @Override
        public Component toUIComponent() {
            return DesktopLabelImpl.this;
        }

        public void setForegroundColor(ColorValue foregroundColor) {
            myForegroundColor = foregroundColor;

            updateForegroundColor();
        }

        public void setMinWidth(Length minWidth) {
            myMinWidth = minWidth;

            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            return withMinWidth(super.getPreferredSize());
        }

        @Override
        public Dimension getMinimumSize() {
            Dimension size = super.getMinimumSize();
            if (myTrim != null) {
                size.width = 0;
            }
            return withMinWidth(size);
        }

        public void setTrim(LabelStyle trim) {
            myTrim = trim;

            revalidate();
            repaint();
        }

        /**
         * The label ui reads the text while it paints, so a trimmed label answers with the piece which fits for the
         * time of the paint only - the size it asks for stays the size of the whole text.
         */
        @Override
        public String getText() {
            String painted = myPaintedText;
            return painted != null ? painted : super.getText();
        }

        @Override
        protected void paintComponent(Graphics g) {
            LabelStyle trim = myTrim;
            String text = super.getText();
            if (trim == null || text == null || text.isEmpty() || BasicHTML.isHTMLString(text)) {
                super.paintComponent(g);
                return;
            }

            Insets insets = getInsets();
            int width = getWidth() - insets.left - insets.right;
            Icon icon = getIcon();
            if (icon != null) {
                width -= icon.getIconWidth() + getIconTextGap();
            }

            FontMetrics metrics = getFontMetrics(getFont());
            myPaintedText = LabelTrim.trim(text, trim == LabelStyle.TRIM_MIDDLE, width, metrics::stringWidth);
            try {
                super.paintComponent(g);
            }
            finally {
                myPaintedText = null;
            }
        }

        private Dimension withMinWidth(Dimension size) {
            Length minWidth = myMinWidth;
            if (minWidth != null) {
                size.width = Math.max(size.width, DesktopLength.toPixels(this, minWidth));
            }
            return size;
        }

        private void setHorizontalAlignment2(HorizontalAlignment horizontalAlignment) {
            myHorizontalAlignment2 = horizontalAlignment;
            switch (horizontalAlignment) {
                case LEFT:
                    setHorizontalAlignment(SwingConstants.LEFT);
                    break;
                case CENTER:
                    setHorizontalAlignment(SwingConstants.CENTER);
                    break;
                case RIGHT:
                    setHorizontalAlignment(SwingConstants.RIGHT);
                    break;
            }
        }

        public HorizontalAlignment getHorizontalAlignment2() {
            return myHorizontalAlignment2;
        }

        public LocalizeValue getTextValue() {
            return myTextValue;
        }

        public void setText(LocalizeValue textValue) {
            myTextValue = textValue;

            updateText();
        }

        public void setSearchHighlight(@Nullable String query) {
            mySearchHighlight = query;

            updateText();
        }

        private void updateForegroundColor() {
            if (myForegroundColor == null) {
                setForeground(null);
            }
            else {
                setForeground(TargetAWT.to(myForegroundColor));
            }
        }

        private void updateText() {
            // null when called from updateUI from super constructor before initializing myTextValue
            if (myTextValue == null) {
                return;
            }

            if (!isMnemonicParsed()) {
                String text = myTextValue.get();
                String highlighted = DesktopSearchHighlight.toHtml(text, mySearchHighlight);
                setText(highlighted == null ? text : highlighted);
                setDisplayedMnemonicIndex(-1);
                setDisplayedMnemonic(0);
                return;
            }

            TextWithMnemonic mnemonicInfo = LocalizeValueWithMnemonic.get(myTextValue);

            String highlighted = DesktopSearchHighlight.toHtml(mnemonicInfo.getText(), mySearchHighlight);
            if (highlighted != null) {
                setText(highlighted);
                setDisplayedMnemonic(mnemonicInfo.hasMnemonic() ? mnemonicInfo.getMnemonic() : 0);
                setDisplayedMnemonicIndex(-1);
                return;
            }

            if (!mnemonicInfo.hasMnemonic()) {
                setText(mnemonicInfo.getText());
                setDisplayedMnemonicIndex(-1);
                setDisplayedMnemonic(0);
            }
            else {
                setText(mnemonicInfo.getText());
                setDisplayedMnemonicIndex(mnemonicInfo.getMnemonicIndex());
                setDisplayedMnemonic(mnemonicInfo.getMnemonic());
            }
        }
    }

    /**
     * Whether an {@code &} in the text marks the mnemonic. False for html, where an ampersand opens a
     * character entity - {@code &lt;} is text the label has to keep, not a mnemonic on the {@code l}.
     */
    protected boolean isMnemonicParsed() {
        return true;
    }

    private final LocalizeValue myInitText;
    private final LabelOptions myLabelOptions;

    public DesktopLabelImpl(LocalizeValue text, LabelOptions options) {
        myInitText = text;
        myLabelOptions = options;
    }

    @Override
    public void addStyle(LabelStyle style) {
        MyJLabel label = toAWTComponent();
        switch (style) {
            case TRANSPARENT_BACKGROUND -> label.setOpaque(false);
            case FONT_BOLD -> label.setFont(label.getFont().deriveFont(Font.BOLD));
            case TRIM_END, TRIM_MIDDLE -> label.setTrim(style);
            default -> {
                Font base = UIUtil.getLabelFont();
                label.setFont(base.deriveFont(label.getFont().getStyle(), base.getSize2D() + JBUI.scale((float) style.getFontPointDelta())));
            }
        }
    }

    @Override
    protected MyJLabel createComponent() {
        return new MyJLabel(myInitText, myLabelOptions);
    }

    @Override
    public void setImage(@Nullable Image icon) {
        toAWTComponent().setIcon(TargetAWT.to(icon));
    }

    @Override
    public @Nullable Image getImage() {
        return TargetAWT.from(toAWTComponent().getIcon());
    }

    @RequiredUIAccess
    @Override
    public void setText(LocalizeValue text) {
        toAWTComponent().setText(text);
    }

    @Override
    public LocalizeValue getText() {
        return toAWTComponent().getTextValue();
    }

    @Override
    public void setForegroundColor(ColorValue colorValue) {
        toAWTComponent().setForegroundColor(colorValue);
    }

    @RequiredUIAccess
    @Override
    public void setMinWidth(Length width) {
        toAWTComponent().setMinWidth(width);
    }

    @RequiredUIAccess
    @Override
    public void setWidth(Length width) {
        throw new UnsupportedOperationException();
    }

    @RequiredUIAccess
    @Override
    public void setHeight(Length height) {
        throw new UnsupportedOperationException();
    }

    @RequiredUIAccess
    @Override
    public void setMinHeight(Length height) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Disposable addFocusListener(ComponentEventListener<HasFocus, FocusEvent> listener) {
        AWTFocusAdapterAsFocusListener adapter = new AWTFocusAdapterAsFocusListener(this, listener);
        toAWTComponent().addFocusListener(adapter);
        return () -> toAWTComponent().removeFocusListener(adapter);
    }

    @Override
    public Disposable addBlurListener(ComponentEventListener<HasFocus, BlurEvent> listener) {
        AWTFocusAdapterAsBlurListener adapter = new AWTFocusAdapterAsBlurListener(this, listener);
        toAWTComponent().addFocusListener(adapter);
        return () -> toAWTComponent().removeFocusListener(adapter);
    }

    @Override
    public @Nullable ColorValue getForegroundColor() {
        return toAWTComponent().myForegroundColor;
    }

    @Override
    public @Nullable Component getTarget() {
        return TargetAWT.from(toAWTComponent().getLabelFor());
    }

    @Override
    public void setTarget(@Nullable Component component) {
        toAWTComponent().setLabelFor(TargetAWT.to(component));
    }

    @RequiredUIAccess
    @Override
    public void setSearchHighlight(@Nullable String query) {
        toAWTComponent().setSearchHighlight(SearchHighlightUtil.normalizeQuery(query));
    }

    @Override
    public @Nullable String getSearchHighlight() {
        return toAWTComponent().mySearchHighlight;
    }
}
