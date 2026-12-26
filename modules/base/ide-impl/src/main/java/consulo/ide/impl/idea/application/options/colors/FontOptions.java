/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.ide.impl.idea.application.options.colors;

import consulo.application.localize.ApplicationLocalize;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.internal.FontPreferences;
import consulo.colorScheme.internal.ModifiableFontPreferences;
import consulo.ide.impl.idea.application.options.OptionsConstants;
import consulo.proxy.EventDispatcher;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.FontBox;
import consulo.ui.Hyperlink;
import consulo.ui.IntBox;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.style.ComponentColors;
import consulo.ui.util.FormBuilder;
import consulo.webBrowser.BrowserUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class FontOptions implements OptionsPanel {
    private static final String HELP_URL = "https://confluence.jetbrains.com/display/IDEADEV/Support+for+Ligatures+in+Editor";

    private final EventDispatcher<ColorAndFontSettingsListener> myDispatcher = EventDispatcher.create(ColorAndFontSettingsListener.class);

    private final ColorAndFontOptions myOptions;

    private final CheckBox myOnlyMonospacedCheckBox;
    private final FontBox myPrimaryCombo;
    private final IntBox myEditorFontSizeField;
    private final TextBox myLineSpacingField;
    private final CheckBox myUseSecondaryFontCheckbox;
    private final FontBox mySecondaryCombo;
    private final CheckBox myEnableLigaturesCheckbox;

    private final VerticalLayout myLayout;

    private boolean myIsInSchemeChange;

    @RequiredUIAccess
    public FontOptions(ColorAndFontOptions options) {
        myOptions = options;

        boolean onlyMonospaced = EditorColorsManager.getInstance().isUseOnlyMonospacedFonts();
        myOnlyMonospacedCheckBox = CheckBox.create(ApplicationLocalize.checkboxShowOnlyMonospacedFonts());
        myOnlyMonospacedCheckBox.setValue(onlyMonospaced, false);
        myPrimaryCombo = FontBox.create().withMonospacedOnly(onlyMonospaced);
        mySecondaryCombo = FontBox.create().withMonospacedOnly(onlyMonospaced);
        myEditorFontSizeField = IntBox.create(OptionsConstants.DEFAULT_EDITOR_FONT_SIZE)
            .withRange(OptionsConstants.MIN_EDITOR_FONT_SIZE, OptionsConstants.MAX_EDITOR_FONT_SIZE);
        myLineSpacingField = TextBox.create();
        myUseSecondaryFontCheckbox = CheckBox.create(ApplicationLocalize.secondaryFont());
        myEnableLigaturesCheckbox = CheckBox.create(ApplicationLocalize.useLigatures());
        Hyperlink ligaturesInfoLink = Hyperlink.create(ApplicationLocalize.ligaturesMoreInfo(), event -> BrowserUtil.browse(HELP_URL));

        Label fallbackLabel = Label.create(ApplicationLocalize.labelFallbackFontsListDescription());
        fallbackLabel.setForegroundColor(ComponentColors.DISABLED_TEXT);

        HorizontalLayout ligaturesLayout = HorizontalLayout.create();
        ligaturesLayout.add(myEnableLigaturesCheckbox);
        ligaturesLayout.add(ligaturesInfoLink);

        FormBuilder form = FormBuilder.create();
        form.addLabeled(ApplicationLocalize.primaryFont(), myPrimaryCombo);
        form.addLabeled(ApplicationLocalize.editboxFontSize(), myEditorFontSizeField);
        form.addLabeled(ApplicationLocalize.editboxLineSpacing(), myLineSpacingField);
        form.addLabeled(myUseSecondaryFontCheckbox, mySecondaryCombo);

        myLayout = VerticalLayout.create(Space.SMALL);
        myLayout.paddingBuilder().horizontalSet(Space.MEDIUM).bottomSet(Space.MEDIUM).apply();
        myLayout.add(myOnlyMonospacedCheckBox);
        myLayout.add(form.build());
        myLayout.add(fallbackLabel);
        myLayout.add(ligaturesLayout);

        myOnlyMonospacedCheckBox.addValueListener(event -> {
            boolean value = myOnlyMonospacedCheckBox.getValueOrError();
            EditorColorsManager.getInstance().setUseOnlyMonospacedFonts(value);
            myPrimaryCombo.setMonospacedOnly(value);
            mySecondaryCombo.setMonospacedOnly(value);
        });

        myUseSecondaryFontCheckbox.addValueListener(event -> {
            if (!myIsInSchemeChange) {
                mySecondaryCombo.setEnabled(myUseSecondaryFontCheckbox.getValueOrError());
                syncFontFamilies();
            }
        });
        myPrimaryCombo.addValueListener(event -> syncFontFamilies());
        mySecondaryCombo.addValueListener(event -> syncFontFamilies());

        myEditorFontSizeField.addValueListener(event -> {
            String selectedFont = myPrimaryCombo.getValue();
            if (myIsInSchemeChange) {
                return;
            }

            if (selectedFont != null) {
                getFontPreferences().register(selectedFont, getFontSizeFromField());
            }
            fireFontChanged();
        });

        myLineSpacingField.addValueListener(event -> {
            if (myIsInSchemeChange) {
                return;
            }

            setCurrentLineSpacing(getLineSpacingFromField());
            fireFontChanged();
        });

        myEnableLigaturesCheckbox.addValueListener(event -> {
            if (!myIsInSchemeChange) {
                getFontPreferences().setUseLigatures(myEnableLigaturesCheckbox.getValueOrError());
                fireFontChanged();
            }
        });
    }

    @RequiredUIAccess
    protected void addComponent(Component component) {
        myLayout.add(component);
    }

    private int getFontSizeFromField() {
        Integer size = myEditorFontSizeField.getValue();
        if (size == null) {
            return OptionsConstants.DEFAULT_EDITOR_FONT_SIZE;
        }
        return Math.clamp(size, OptionsConstants.MIN_EDITOR_FONT_SIZE, OptionsConstants.MAX_EDITOR_FONT_SIZE);
    }

    private float getLineSpacingFromField() {
        String text = myLineSpacingField.getValue();
        try {
            return Math.clamp(
                Float.parseFloat(text == null ? "" : text.trim()),
                OptionsConstants.MIN_EDITOR_LINE_SPACING,
                OptionsConstants.MAX_EDITOR_LINE_SPACING
            );
        }
        catch (NumberFormatException e) {
            return OptionsConstants.DEFAULT_EDITOR_LINE_SPACING;
        }
    }

    @RequiredUIAccess
    private void syncFontFamilies() {
        if (myIsInSchemeChange) {
            return;
        }

        ModifiableFontPreferences fontPreferences = getFontPreferences();
        fontPreferences.clearFonts();
        registerFont(fontPreferences, myPrimaryCombo.getValue());
        if (myUseSecondaryFontCheckbox.getValueOrError()) {
            registerFont(fontPreferences, mySecondaryCombo.getValue());
        }
        fireFontChanged();
    }

    private void registerFont(ModifiableFontPreferences fontPreferences, @Nullable String fontFamily) {
        if (fontFamily == null) {
            return;
        }

        if (!FontPreferences.DEFAULT_FONT_NAME.equals(fontFamily)) {
            fontPreferences.addFontFamily(fontFamily);
        }
        fontPreferences.register(fontFamily, getFontSizeFromField());
    }

    @Override
    @RequiredUIAccess
    public void updateOptionsList() {
        myIsInSchemeChange = true;
        try {
            myLineSpacingField.setValue(Float.toString(getLineSpacing()), false);

            FontPreferences fontPreferences = getFontPreferences();
            List<String> fontFamilies = fontPreferences.getEffectiveFontFamilies();
            boolean isThereSecondaryFont = fontFamilies.size() > 1;
            myPrimaryCombo.setValue(fontPreferences.getFontFamily(), false);
            myUseSecondaryFontCheckbox.setValue(isThereSecondaryFont, false);
            mySecondaryCombo.setValue(isThereSecondaryFont ? fontFamilies.get(1) : null, false);
            myEditorFontSizeField.setValue(fontPreferences.getSize(fontPreferences.getFontFamily()), false);
            myEnableLigaturesCheckbox.setValue(fontPreferences.useLigatures(), false);

            boolean canModify = !ColorAndFontOptions.isReadOnly(getCurrentScheme());
            myPrimaryCombo.setEnabled(canModify);
            mySecondaryCombo.setEnabled(isThereSecondaryFont && canModify);
            myOnlyMonospacedCheckBox.setEnabled(canModify);
            myLineSpacingField.setEnabled(canModify);
            myEditorFontSizeField.setEnabled(canModify);
            myUseSecondaryFontCheckbox.setEnabled(canModify);
            myEnableLigaturesCheckbox.setEnabled(canModify);
        }
        finally {
            myIsInSchemeChange = false;
        }
    }

    protected ModifiableFontPreferences getFontPreferences() {
        return (ModifiableFontPreferences) getCurrentScheme().getFontPreferences();
    }

    protected float getLineSpacing() {
        return getCurrentScheme().getLineSpacing();
    }

    protected void setCurrentLineSpacing(float lineSpacing) {
        getCurrentScheme().setLineSpacing(lineSpacing);
    }

    @Override
    public @Nullable Runnable showOption(String option) {
        return null;
    }

    @Override
    public void applyChangesToScheme() {
    }

    @Override
    public void selectOption(String typeToSelect) {
    }

    protected EditorColorsScheme getCurrentScheme() {
        return myOptions.getSelectedScheme();
    }

    @RequiredUIAccess
    protected void fireFontChanged() {
        if (!ColorAndFontOptions.isReadOnly(getCurrentScheme())) {
            myDispatcher.getMulticaster().fontChanged();
        }
    }

    @Override
    public void addListener(ColorAndFontSettingsListener listener) {
        myDispatcher.addListener(listener);
    }

    @Override
    public Component getComponent() {
        return myLayout;
    }

    @Override
    public boolean isResizable() {
        return false;
    }
}
