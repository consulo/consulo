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
package consulo.it.codeStyle;

import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.language.codeStyle.CodeStyleScheme;
import consulo.language.codeStyle.CodeStyleSchemes;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.codeStyle.impl.internal.CodeStyleSchemesModelImpl;
import consulo.language.codeStyle.property.GeneralCodeStyle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.jspecify.annotations.Nullable;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the settings of the code style store when they are applied.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
@ExtendWith(HeadlessProjectExtension.class)
public class CodeStyleSchemesModelTest {
    private CodeStyleSettingsManager myManager;
    private @Nullable CodeStyleSettings myProjectSettings;
    private boolean myUseProjectSettings;
    private int myRightMargin;

    @BeforeEach
    public void setUp(CodeInsightTestFixture fixture) {
        myManager = CodeStyleSettingsManager.getInstance(fixture.getProject());
        myProjectSettings = myManager.PER_PROJECT_SETTINGS;
        myUseProjectSettings = myManager.USE_PER_PROJECT_SETTINGS;
        myManager.PER_PROJECT_SETTINGS = null;
        myManager.USE_PER_PROJECT_SETTINGS = false;

        // the changed scheme of the IDE must not get into the project
        CodeStyleSettings defaultSettings = getDefaultScheme().getCodeStyleSettings();
        myRightMargin = defaultSettings.getDefaultRightMargin();
        defaultSettings.setDefaultRightMargin(77);
    }

    @AfterEach
    public void tearDown() {
        getDefaultScheme().getCodeStyleSettings().setDefaultRightMargin(myRightMargin);
        myManager.PER_PROJECT_SETTINGS = myProjectSettings;
        myManager.USE_PER_PROJECT_SETTINGS = myUseProjectSettings;
    }

    private static CodeStyleScheme getDefaultScheme() {
        return CodeStyleSchemes.getInstance().getDefaultScheme();
    }

    @Test
    public void projectWithSchemeOfIdeGetsNoSettings(CodeInsightTestFixture fixture) {
        new CodeStyleSchemesModelImpl(fixture.getProject()).apply();
        assertThat(myManager.PER_PROJECT_SETTINGS).isNull();
    }

    @Test
    public void projectSchemeIsStoredWhenItIsUsed(CodeInsightTestFixture fixture) {
        CodeStyleSchemesModelImpl model = new CodeStyleSchemesModelImpl(fixture.getProject());
        model.setUsePerProjectSettings(true);
        model.apply();
        assertThat(myManager.PER_PROJECT_SETTINGS).isNotNull();
        assertThat(myManager.USE_PER_PROJECT_SETTINGS).isTrue();
    }

    /**
     * The changes are not lost when another scheme is chosen before they are applied.
     */
    @Test
    public void changedProjectSchemeIsStoredWithoutBeingUsed(CodeInsightTestFixture fixture) {
        CodeStyleSchemesModelImpl model = new CodeStyleSchemesModelImpl(fixture.getProject());
        // as a page does it
        model.getProjectScheme().getCodeStyleSettings().setDefaultRightMargin(55);
        model.apply();
        assertThat(myManager.PER_PROJECT_SETTINGS).isNotNull();
        assertThat(myManager.PER_PROJECT_SETTINGS.getDefaultRightMargin()).isEqualTo(55);
        assertThat(myManager.USE_PER_PROJECT_SETTINGS).isFalse();
    }

    @Test
    public void wrongVisualGuidesAreNoValue() {
        assertThat(GeneralCodeStyle.VISUAL_GUIDES.parseInput("120, 80")).containsExactly(80, 120);
        assertThat(GeneralCodeStyle.VISUAL_GUIDES.parseInput("80, 120x")).isNull();
        assertThat(GeneralCodeStyle.VISUAL_GUIDES.parseInput("80, 5000")).isNull();
        assertThat(GeneralCodeStyle.VISUAL_GUIDES.fromText("80, 5000")).as("a stored one is taken as it is").containsExactly(80, 5000);
    }
}
