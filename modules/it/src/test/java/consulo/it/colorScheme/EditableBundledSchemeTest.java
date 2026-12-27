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
package consulo.it.colorScheme;

import consulo.codeEditor.DefaultLanguageHighlighterColors;
import consulo.codeEditor.EditorColors;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.colorScheme.impl.internal.DefaultColorsScheme;
import consulo.colorScheme.impl.internal.EditorColorsSchemeImpl;
import consulo.colorScheme.internal.EditorColorsManagerInternal;
import consulo.colorScheme.internal.FontPreferencesManager;
import consulo.it.HeadlessApplicationExtension;
import consulo.ui.color.RGBColor;
import org.jdom.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class EditableBundledSchemeTest {
    private static final RGBColor RED = new RGBColor(255, 0, 0);
    private static final RGBColor BLUE = new RGBColor(0, 0, 255);

    private static final TextAttributesKey BASE = TextAttributesKey.of("IT_BASE");
    private static final TextAttributesKey WITH_VALUE = TextAttributesKey.of("IT_WITH_VALUE", BASE);
    private static final TextAttributesKey WITHOUT_VALUE = TextAttributesKey.of("IT_WITHOUT_VALUE", BASE);

    @Test
    public void schemesAreEditableCopiesOfBundledOnes(EditorColorsManager manager) {
        assertThat(manager.getBundledSchemes()).containsKeys(EditorColorsScheme.DEFAULT_SCHEME_NAME, EditorColorsScheme.DARCULA_SCHEME_NAME);
        manager.getBundledSchemes().forEach((name, bundled) -> {
            EditorColorsScheme scheme = manager.getScheme(name);
            assertThat(scheme).isInstanceOf(EditorColorsSchemeImpl.class).isNotSameAs(bundled);
            assertThat(manager.isDefaultScheme(scheme)).isTrue();
            assertThat(((EditorColorsManagerInternal) manager).differsFromBundled(scheme)).as(name).isFalse();
            assertThat(scheme.getAttributes(DefaultLanguageHighlighterColors.KEYWORD))
                .isEqualTo(bundled.getAttributes(DefaultLanguageHighlighterColors.KEYWORD));
            assertThat(scheme.getEditorFontName()).isEqualTo(bundled.getEditorFontName());
        });
    }

    @Test
    public void changedCopyDiffersAndBundledOneStays(EditorColorsManager manager) {
        EditorColorsManagerInternal internal = (EditorColorsManagerInternal) manager;
        EditorColorsScheme scheme = internal.createBundledCopy(EditorColorsScheme.DEFAULT_SCHEME_NAME);
        assertThat(internal.differsFromBundled(scheme)).isFalse();

        scheme.setColor(EditorColors.WHITESPACES_COLOR, RED);
        assertThat(internal.differsFromBundled(scheme)).isTrue();
        assertThat(manager.getBundledSchemes().get(scheme.getName()).getColor(EditorColors.WHITESPACES_COLOR)).isNotEqualTo(RED);

        EditorColorsScheme otherFont = internal.createBundledCopy(EditorColorsScheme.DEFAULT_SCHEME_NAME);
        otherFont.setEditorFontSize(otherFont.getEditorFontSize(false) + 3);
        assertThat(internal.differsFromBundled(otherFont)).isTrue();
    }

    @Test
    public void valueOfTheParentGoesBeforeAFallbackChangedHere(EditorColorsManager manager, FontPreferencesManager fonts) {
        EditorColorsSchemeImpl scheme = bundledWithValues(manager, fonts).createEditableCopy();
        scheme.setAttributes(BASE, foreground(RED));

        assertThat(scheme.getAttributes(WITH_VALUE)).isEqualTo(foreground(BLUE));
        assertThat(scheme.getAttributes(WITHOUT_VALUE)).isEqualTo(foreground(RED));
    }

    @Test
    public void keyFollowsItsFallbackAgain(EditorColorsManager manager, FontPreferencesManager fonts) {
        DefaultColorsScheme bundled = bundledWithValues(manager, fonts);
        EditorColorsSchemeImpl scheme = bundled.createEditableCopy();
        scheme.setAttributes(BASE, foreground(RED));
        scheme.setAttributes(WITH_VALUE, new TextAttributes());
        assertThat(scheme.getAttributes(WITH_VALUE)).isEqualTo(foreground(RED));
        assertThat(scheme.differsFrom(bundled)).isTrue();

        assertThat(attributesOf(scheme, "IT_WITH_VALUE").getAttributeValue("baseAttributes")).isEqualTo("IT_BASE");
    }

    @Test
    public void valueEqualToTheOneOfTheParentIsKeptWhenItsFallbackChanges(EditorColorsManager manager, FontPreferencesManager fonts) {
        EditorColorsSchemeImpl scheme = bundledWithValues(manager, fonts).createEditableCopy();
        TextAttributes old = scheme.getAttributes(BASE);
        scheme.setAttributes(WITHOUT_VALUE, old.clone());
        scheme.setAttributes(BASE, foreground(RED));

        assertThat(scheme.getAttributes(WITHOUT_VALUE)).isEqualTo(old);
        assertThat(attributesOf(scheme, "IT_WITHOUT_VALUE")).isNotNull();
    }

    /**
     * The parent is found by its name when a scheme is read.
     */
    @Test
    public void changesAreReadBack(EditorColorsManager manager, FontPreferencesManager fonts) {
        EditorColorsScheme changed = ((EditorColorsManagerInternal) manager).createBundledCopy(EditorColorsScheme.DARCULA_SCHEME_NAME);
        changed.setAttributes(DefaultLanguageHighlighterColors.KEYWORD, foreground(RED));
        Element element = new Element("scheme");
        ((EditorColorsSchemeImpl) changed).writeExternal(element);

        EditorColorsSchemeImpl read = new EditorColorsSchemeImpl(null, manager, fonts);
        read.readExternal(element);
        assertThat(read.getName()).isEqualTo(EditorColorsScheme.DARCULA_SCHEME_NAME);
        assertThat(read.getAttributes(DefaultLanguageHighlighterColors.KEYWORD)).isEqualTo(foreground(RED));
        assertThat(((EditorColorsManagerInternal) manager).differsFromBundled(read)).isTrue();

        read.setAttributes(
            DefaultLanguageHighlighterColors.KEYWORD,
            manager.getBundledSchemes().get(read.getName()).getAttributes(DefaultLanguageHighlighterColors.KEYWORD).clone()
        );
        assertThat(((EditorColorsManagerInternal) manager).differsFromBundled(read)).isFalse();
    }

    private static DefaultColorsScheme bundledWithValues(EditorColorsManager manager, FontPreferencesManager fonts) {
        Element element = new Element("scheme");
        element.setAttribute("name", "IT bundled");
        element.setAttribute("version", "124");
        element.setAttribute("parent_scheme", EditorColorsScheme.DEFAULT_SCHEME_NAME);
        DefaultColorsScheme scheme = new DefaultColorsScheme(manager, fonts);
        scheme.readExternal(element);
        assertThat(scheme.setTextAttributesIfNew(BASE, foreground(new RGBColor(0, 255, 0)))).isTrue();
        assertThat(scheme.setTextAttributesIfNew(WITH_VALUE, foreground(BLUE))).isTrue();
        return scheme;
    }

    private static Element attributesOf(EditorColorsSchemeImpl scheme, String key) {
        Element element = new Element("scheme");
        scheme.writeExternal(element);
        for (Element option : element.getChild("attributes").getChildren()) {
            if (key.equals(option.getAttributeValue("name"))) {
                return option;
            }
        }
        return null;
    }

    private static TextAttributes foreground(RGBColor color) {
        return new TextAttributes(color, null, null, null, 0);
    }
}
