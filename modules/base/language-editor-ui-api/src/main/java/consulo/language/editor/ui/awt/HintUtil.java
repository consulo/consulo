// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.ui.awt;

import consulo.annotation.DeprecationInfo;
import consulo.colorScheme.EditorColorKey;
import consulo.colorScheme.EditorColorsScheme;
import consulo.language.editor.hint.HintColorUtil;
import consulo.localize.LocalizeValue;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.Html;
import consulo.ui.ex.JBColor;
import consulo.ui.ex.SimpleColoredText;
import consulo.ui.ex.awt.AWTConstants;
import consulo.ui.ex.awt.ColoredSideBorder;
import consulo.ui.ex.awt.SimpleColoredComponent;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.awt.hint.HintHint;
import consulo.ui.ex.awt.internal.IdeTooltipManager;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.image.Image;
import consulo.util.lang.ref.SimpleReference;
import consulo.util.lang.xml.XmlStringUtil;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.event.HyperlinkEvent;
import javax.swing.event.HyperlinkListener;
import java.awt.*;
import java.awt.event.MouseListener;
import java.util.function.Consumer;

public class HintUtil {
    /**
     * @deprecated use getInformationColor()
     */
    @Deprecated
    public static final Color INFORMATION_COLOR = HintColorUtil.INFORMATION_COLOR;
    @Deprecated
    public static final Color INFORMATION_BORDER_COLOR = HintColorUtil.INFORMATION_BORDER_COLOR;
    /**
     * @deprecated use getErrorColor()
     */
    @Deprecated
    public static final Color ERROR_COLOR = HintColorUtil.ERROR_COLOR;

    @Deprecated
    public static final EditorColorKey INFORMATION_COLOR_KEY = HintColorUtil.INFORMATION_COLOR_KEY;
    @Deprecated
    public static final EditorColorKey QUESTION_COLOR_KEY = HintColorUtil.QUESTION_COLOR_KEY;
    @Deprecated
    public static final EditorColorKey ERROR_COLOR_KEY = HintColorUtil.ERROR_COLOR_KEY;
    @Deprecated
    public static final Color QUESTION_UNDERSCORE_COLOR = HintColorUtil.QUESTION_UNDERSCORE_COLOR;
    @Deprecated
    public static final EditorColorKey RECENT_LOCATIONS_SELECTION_KEY = HintColorUtil.RECENT_LOCATIONS_SELECTION_KEY;

    private HintUtil() {
    }

    @Deprecated
    public static ColorValue getInformationColor() {
        return HintColorUtil.getInformationColor();
    }

    @Deprecated
    public static ColorValue getQuestionColor() {
        return HintColorUtil.getQuestionColor();
    }

    @Deprecated
    public static ColorValue getErrorColor() {
        return HintColorUtil.getErrorColor();
    }

    @Deprecated
    public static ColorValue getRecentLocationsSelectionColor(EditorColorsScheme colorsScheme) {
        return HintColorUtil.getRecentLocationsSelectionColor(colorsScheme);
    }

    public static JComponent createInformationLabel(LocalizeValue text) {
        return createInformationLabel(text.get(), null, null, null);
    }

    @Deprecated
    @DeprecationInfo("Use variant with LocalizeValue")
    public static JComponent createInformationLabel(String text) {
        return createInformationLabel(text, null, null, null);
    }

    public static JComponent createInformationLabel(
        String text,
        @Nullable HyperlinkListener hyperlinkListener,
        @Nullable MouseListener mouseListener,
        @Nullable SimpleReference<? super Consumer<? super String>> updatedTextConsumer
    ) {
        HintHint hintHint = getInformationHint();
        HintLabel label = createLabel(text, null, hintHint.getTextBackground(), hintHint);
        configureLabel(label, hyperlinkListener, mouseListener, updatedTextConsumer);
        return label;
    }

    public static HintHint getInformationHint() {
        return new HintHint().setFont(getBoldFont()).setAwtTooltip(true);
    }

    public static CompoundBorder createHintBorder() {
        //noinspection UseJBColor
        return BorderFactory.createCompoundBorder(new ColoredSideBorder(Color.white, Color.white, Color.gray, Color.gray, 1), BorderFactory.createEmptyBorder(2, 2, 2, 2));
    }

    public static JComponent createInformationLabel(SimpleColoredText text) {
        return createInformationLabel(text, null);
    }

    public static JComponent createQuestionLabel(String text) {
        return createQuestionLabel(text, null);
    }

    public static JComponent createQuestionLabel(String text, @Nullable Image icon) {
        Color bg = TargetAWT.to(HintColorUtil.getQuestionColor());
        HintHint hintHint = new HintHint().setTextBg(bg).setTextFg(JBColor.foreground()).setFont(getBoldFont()).setAwtTooltip(true);

        return createLabel(text, icon, bg, hintHint);
    }

    public static @Nullable String getHintLabel(JComponent hintComponent) {
        if (hintComponent instanceof HintLabel hintLabel) {
            return hintLabel.getText();
        }
        return null;
    }

    public static @Nullable Icon getHintIcon(JComponent hintComponent) {
        if (hintComponent instanceof HintLabel hintLabel) {
            return hintLabel.getIcon();
        }
        return null;
    }

    public static SimpleColoredComponent createInformationComponent() {
        SimpleColoredComponent component = new SimpleColoredComponent();
        component.setBackground(TargetAWT.to(HintColorUtil.getInformationColor()));
        component.setForeground(JBColor.foreground());
        component.setFont(getBoldFont());
        return component;
    }

    public static JComponent createInformationLabel(SimpleColoredText text, @Nullable Image icon) {
        SimpleColoredComponent component = createInformationComponent();
        component.setIcon(icon);
        text.appendToComponent(component);
        return new HintLabel(component);
    }

    public static JComponent createErrorLabel(
        String text,
        @Nullable HyperlinkListener hyperlinkListener,
        @Nullable MouseListener mouseListener,
        @Nullable SimpleReference<? super Consumer<? super String>> updatedTextConsumer
    ) {
        Color bg = TargetAWT.to(HintColorUtil.getErrorColor());
        HintHint hintHint = new HintHint().setTextBg(bg).setTextFg(JBColor.foreground()).setFont(getBoldFont()).setAwtTooltip(true);

        HintLabel label = createLabel(text, null, bg, hintHint);
        configureLabel(label, hyperlinkListener, mouseListener, updatedTextConsumer);
        return label;
    }

    public static JComponent createErrorLabel(String text) {
        return createErrorLabel(text, null, null, null);
    }

    private static HintLabel createLabel(String text, @Nullable Image icon, Color color, HintHint hintHint) {
        HintLabel label = new HintLabel();
        label.setText(text, hintHint);
        label.setIcon(TargetAWT.to(icon));

        if (!hintHint.isAwtTooltip()) {
            label.setBorder(createHintBorder());
            label.setForeground(JBColor.foreground());
            label.setFont(getBoldFont());
            label.setBackground(color);
            label.setOpaque(true);
        }
        return label;
    }

    private static Font getBoldFont() {
        return UIUtil.getLabelFont().deriveFont(Font.BOLD);
    }

    public static JLabel createAdComponent(String bottomText, Border border, @AWTConstants.HorizontalAlignment int alignment) {
        JLabel label = new JLabel();
        label.setText(bottomText);
        label.setHorizontalAlignment(alignment);
        label.setOpaque(true);
        label.setFont(label.getFont().deriveFont((float) (label.getFont().getSize() - 2)));
        if (bottomText != null) {
            label.setBorder(border);
        }
        return label;
    }

    public static String prepareHintText(String text, HintHint hintHint) {
        return prepareHintText(new Html(text), hintHint);
    }

    public static String prepareHintText(Html text, HintHint hintHint) {
        String htmlBody = UIUtil.getHtmlBody(text);
        return String.format("<html><head>%s</head><body>%s</body></html>",
            UIUtil.getCssFontDeclaration(hintHint.getTextFont(), hintHint.getTextForeground(), hintHint.getLinkForeground(), hintHint.getUlImg()), htmlBody);
    }

    private static void configureLabel(
        HintLabel label,
        @Nullable HyperlinkListener hyperlinkListener,
        @Nullable MouseListener mouseListener,
        @Nullable SimpleReference<? super Consumer<? super String>> updatedTextConsumer
    ) {
        if (hyperlinkListener != null) {
            label.myPane.addHyperlinkListener(hyperlinkListener);
        }
        if (mouseListener != null) {
            label.myPane.addMouseListener(mouseListener);
        }
        if (updatedTextConsumer != null) {
            Consumer<? super String> consumer = s -> {
                label.myPane.setText(s);

                // Force preferred size recalculation.
                label.setPreferredSize(null);
                label.myPane.setPreferredSize(null);
            };
            updatedTextConsumer.set(consumer);
        }
    }

    public static class HintLabel extends JPanel {
        private JEditorPane myPane;
        private SimpleColoredComponent myColored;
        private JLabel myIcon;
        private String myHtml = "";

        private HintLabel() {
            setLayout(new BorderLayout());
        }

        private HintLabel(SimpleColoredComponent component) {
            this();
            setText(component);
        }

        public JEditorPane getPane() {
            return myPane;
        }

        /**
         * @return what the label was given to show, with HTML markup. For the frontends which can't show the label itself
         */
        public String getHtml() {
            return myHtml;
        }

        /**
         * Tells the listeners of the label about a click on a link of {@link #getHtml()}, wherever the text is shown.
         */
        public void activateLink(String href) {
            if (myPane != null) {
                myPane.fireHyperlinkUpdate(new HyperlinkEvent(myPane, HyperlinkEvent.EventType.ACTIVATED, null, href));
            }
        }

        @Override
        public boolean requestFocusInWindow() {
            // Forward the focus to the tooltip contents so that screen readers announce
            // the tooltip contents right away.
            if (myPane != null) {
                return myPane.requestFocusInWindow();
            }
            if (myColored != null) {
                return myColored.requestFocusInWindow();
            }
            if (myIcon != null) {
                return myIcon.requestFocusInWindow();
            }
            return super.requestFocusInWindow();
        }

        public void setText(SimpleColoredComponent colored) {
            clearText();

            myColored = colored;
            myHtml = XmlStringUtil.escapeText(colored.getCharSequence(false));
            add(myColored, BorderLayout.CENTER);

            setOpaque(true);
            setBackground(colored.getBackground());

            revalidate();
            repaint();
        }

        public void setText(String s, HintHint hintHint) {
            clearText();

            if (s != null) {
                myPane = IdeTooltipManager.getInstance().initEditorPane(s, hintHint, null);
                myHtml = s;
                add(myPane, BorderLayout.CENTER);
            }

            setOpaque(true);
            setBackground(hintHint.getTextBackground());

            revalidate();
            repaint();
        }

        private void clearText() {
            myHtml = "";

            if (myPane != null) {
                remove(myPane);
                myPane = null;
            }

            if (myColored != null) {
                remove(myColored);
                myColored = null;
            }
        }

        public void setIcon(Icon icon) {
            if (myIcon != null) {
                remove(myIcon);
            }

            if (icon == null) {
                return;
            }

            myIcon = new JLabel(icon, SwingConstants.CENTER);
            myIcon.setVerticalAlignment(SwingConstants.TOP);

            add(myIcon, BorderLayout.WEST);

            revalidate();
            repaint();
        }

        @Override
        public String toString() {
            return "Hint: text='" + getText() + "'";
        }

        public String getText() {
            return myPane != null ? myPane.getText() : "";
        }

        public @Nullable Icon getIcon() {
            return myIcon != null ? myIcon.getIcon() : null;
        }
    }
}
