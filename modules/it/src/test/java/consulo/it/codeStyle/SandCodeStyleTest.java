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

import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.application.internal.TransferredWriteActionService;
import consulo.document.Document;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.language.codeStyle.BraceStyle;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.codeStyle.CommonCodeStyleSettings;
import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.impl.internal.ui.CodeStylePreview;
import consulo.language.codeStyle.internal.state.CodeStyleSchemeState;
import consulo.language.codeStyle.internal.state.CodeStyleXml;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.Sand2FileType;
import consulo.sandboxPlugin.lang.SandLanguage;
import consulo.sandboxPlugin.lang.codeStyle.SandCodeStyle;
import consulo.undoRedo.CommandProcessor;
import consulo.util.jdom.JDOMUtil;
import org.jdom.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.StringReader;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A language described by properties, from the saved state to the formatted text.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
@ExtendWith(HeadlessProjectExtension.class)
public class SandCodeStyleTest {
    private static final String TEXT = """
        class Dune:Desert{"ridge" "slope"}
        class Oasis{}
        """;

    private int myFileCount;

    @Test
    public void valuesAreLookedUpByLayers() {
        CodeStyleSettings settings = new CodeStyleSettings();
        CodeStyleValues values = settings.getValues(SandLanguage.INSTANCE);

        assertThat(values.get(StandardCodeStyle.INDENT_SIZE)).as("default of the property").isEqualTo(4);
        assertThat(values.getSource(StandardCodeStyle.INDENT_SIZE)).isEqualTo(CodeStyleValues.Source.DEFAULT);
        assertThat(values.get(StandardCodeStyle.SPACE_WITHIN_BRACES)).as("default of the language").isTrue();
        assertThat(values.getSource(StandardCodeStyle.SPACE_WITHIN_BRACES)).isEqualTo(CodeStyleValues.Source.LANGUAGE_DEFAULT);

        values.set(StandardCodeStyle.INDENT_SIZE, 2);
        assertThat(values.get(SandCodeStyle.STRING_INDENT_SIZE)).as("follows the indent").isEqualTo(2);
        assertThat(values.getSource(SandCodeStyle.STRING_INDENT_SIZE)).isEqualTo(CodeStyleValues.Source.INHERITED);
        values.set(SandCodeStyle.STRING_INDENT_SIZE, 6);
        assertThat(values.get(SandCodeStyle.STRING_INDENT_SIZE)).isEqualTo(6);
        values.reset(SandCodeStyle.STRING_INDENT_SIZE);
        assertThat(values.get(SandCodeStyle.STRING_INDENT_SIZE)).isEqualTo(2);

        settings.setDefaultRightMargin(90);
        assertThat(values.get(StandardCodeStyle.RIGHT_MARGIN)).as("follows the general one").isEqualTo(90);
        assertThat(settings.getRightMargin(SandLanguage.INSTANCE)).isEqualTo(90);
        values.set(StandardCodeStyle.RIGHT_MARGIN, 70);
        assertThat(settings.getRightMargin(SandLanguage.INSTANCE)).isEqualTo(70);
    }

    @Test
    public void disabledPropertyHasNoEffectAndIsKept() {
        CodeStyleValues values = new CodeStyleSettings().getValues(SandLanguage.INSTANCE);
        values.set(StandardCodeStyle.SMART_TABS, true);
        assertThat(values.get(StandardCodeStyle.SMART_TABS)).as("needs the tab character").isFalse();
        assertThat(values.isEnabled(StandardCodeStyle.SMART_TABS)).isFalse();

        values.set(StandardCodeStyle.USE_TAB_CHARACTER, true);
        assertThat(values.get(StandardCodeStyle.SMART_TABS)).isTrue();

        values.set(StandardCodeStyle.INDENT_SIZE, 3);
        assertThat(values.get(StandardCodeStyle.SMART_TABS)).as("3 is not a multiple of 4").isFalse();
        assertThat(values.isSet(StandardCodeStyle.SMART_TABS)).isTrue();
    }

    @Test
    public void textsOfValues() {
        assertThat(SandCodeStyle.STRINGS_WRAP.toText(WrapType.ALWAYS)).isEqualTo("split_into_lines");
        assertThat(SandCodeStyle.STRINGS_WRAP.fromText("split_into_lines")).isEqualTo(WrapType.ALWAYS);
        assertThat(SandCodeStyle.STRINGS_WRAP.fromText("5")).as("number of older versions").isEqualTo(WrapType.CHOP_DOWN_IF_LONG);
        assertThat(SandCodeStyle.STRINGS_WRAP.fromText("nonsense")).isNull();
        assertThat(StandardCodeStyle.RIGHT_MARGIN.fromText("-1")).as("not set in older versions").isNull();

        CodeStyleValues values = new CodeStyleSettings().getValues(SandLanguage.INSTANCE);
        assertThat(StandardCodeStyle.TAB_SIZE.setFromText(values, "0")).as("too small").isFalse();
        assertThat(StandardCodeStyle.TAB_SIZE.setFromText(values, "8")).isTrue();
        assertThat(values.get(StandardCodeStyle.TAB_SIZE)).isEqualTo(8);
    }

    @Test
    public void propertiesAreFoundByName() {
        CodeStyleDescription description = CodeStyleDescription.forLanguage(SandLanguage.INSTANCE);
        assertThat(description.getGroups()).containsExactly(StandardCodeStyle.GROUP, SandCodeStyle.GROUP);
        assertThat(SandCodeStyle.GROUP.findProperty("STRINGS_WRAP")).isSameAs(SandCodeStyle.STRINGS_WRAP);
        assertThat(description.findByExternalName("spaces_within_braces")).isSameAs(StandardCodeStyle.SPACE_WITHIN_BRACES);
        assertThat(description.findByExternalName("strings_wrap")).isSameAs(SandCodeStyle.STRINGS_WRAP);
        assertThat(description.findByExternalName("max_line_length")).isSameAs(StandardCodeStyle.RIGHT_MARGIN);
        assertThat(description.getExternalId()).isEqualTo("sand");
    }

    @Test
    public void xmlOfOlderVersionIsReadAndWordsAreSaved() throws Exception {
        Element element = JDOMUtil.load(new StringReader("""
            <value version="173">
              <SandCodeStyleSettings>
                <option name="STRINGS_WRAP" value="2" />
                <option name="OF_A_NEWER_VERSION" value="x" />
              </SandCodeStyleSettings>
              <codeStyleSettings language="SAND">
                <option name="RIGHT_MARGIN" value="-1" />
                <option name="CLASS_BRACE_STYLE" value="2" />
                <option name="WRAP_ON_TYPING" value="1" />
                <option name="KEEP_BLANK_LINES_IN_DECLARATIONS" value="1" />
                <indentOptions>
                  <option name="INDENT_SIZE" value="2" />
                </indentOptions>
              </codeStyleSettings>
            </value>
            """));
        CodeStyleSettings settings = new CodeStyleSettings();
        settings.loadState(CodeStyleXml.readScheme(element));

        CodeStyleValues values = settings.getValues(SandLanguage.INSTANCE);
        assertThat(values.get(SandCodeStyle.STRINGS_WRAP)).isEqualTo(WrapType.ALWAYS);
        assertThat(values.get(StandardCodeStyle.CLASS_BRACE_STYLE)).isEqualTo(BraceStyle.NextLine);
        assertThat(values.get(StandardCodeStyle.WRAP_ON_TYPING)).isTrue();
        assertThat(values.get(StandardCodeStyle.INDENT_SIZE)).isEqualTo(2);
        assertThat(values.isSet(StandardCodeStyle.RIGHT_MARGIN)).isFalse();

        CodeStyleSchemeState state = settings.getState();
        assertThat(state.getGroup("SandCodeStyleSettings")).containsOnly(
            Map.entry("STRINGS_WRAP", "split_into_lines"),
            Map.entry("OF_A_NEWER_VERSION", "x")
        );
        assertThat(state.getLanguage("SAND")).as("the default of the language is left out").containsOnly(
            Map.entry("CLASS_BRACE_STYLE", "next_line"),
            Map.entry("WRAP_ON_TYPING", "true"),
            Map.entry("INDENT_SIZE", "2"),
            Map.entry("RIGHT_MARGIN", "-1")
        );

        CodeStyleSettings again = new CodeStyleSettings();
        again.loadState(state);
        assertThat(again).isEqualTo(settings);
        assertThat(again.getState()).isEqualTo(state);
    }

    /**
     * Older versions have written lists as elements of their own.
     */
    @Test
    public void optionWithElementsIsReadAsItsXml() throws Exception {
        Element group = JDOMUtil.load(new StringReader("""
            <SandCodeStyleSettings>
              <option name="PLAIN" value="x" />
              <option name="TABLE">
                <value>
                  <package name="com.example" />
                </value>
              </option>
              <NAMES>
                <NAME name="Dune" />
              </NAMES>
            </SandCodeStyleSettings>
            """));
        Map<String, String> values = CodeStyleXml.readGroup(group);
        assertThat(values).containsOnlyKeys("PLAIN", "TABLE", "NAMES").containsEntry("PLAIN", "x");
        assertThat(CodeStyleXml.parse(values.get("TABLE")).getChild("value").getChild("package").getAttributeValue("name"))
            .isEqualTo("com.example");
        assertThat(CodeStyleXml.parse(values.get("NAMES")).getChild("NAME").getAttributeValue("name")).isEqualTo("Dune");
    }

    /**
     * Some code turns an option off for the time of a change, this must not get into the saved settings.
     */
    @Test
    public void overriddenValueIsNotSaved() {
        CodeStyleSettings settings = new CodeStyleSettings();
        CodeStyleValues values = settings.getValues(SandLanguage.INSTANCE);
        values.set(StandardCodeStyle.INDENT_SIZE, 2);
        CodeStyleSchemeState state = settings.getState();

        values.override(StandardCodeStyle.INDENT_SIZE, 7);
        assertThat(values.get(StandardCodeStyle.INDENT_SIZE)).isEqualTo(7);
        assertThat(settings.getState()).isEqualTo(state);
        values.override(StandardCodeStyle.INDENT_SIZE, null);
        assertThat(values.get(StandardCodeStyle.INDENT_SIZE)).isEqualTo(2);
    }

    /**
     * From 50 changes on the formatter puts the document into the bulk mode, which is for the UI thread only when others see the document.
     */
    @Test
    public void longSampleIsFormattedInBackground(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        String sample = "class Dune:Desert{\"ridge\" \"slope\"}\n".repeat(60);
        String result = CompletableFuture.supplyAsync(() -> ReadAction.compute(() -> CodeStylePreview.format(
            project,
            Sand2FileType.INSTANCE,
            sample,
            new CodeStyleSettings(),
            SandLanguage.INSTANCE
        ))).get(1, TimeUnit.MINUTES);
        assertThat(result.split("class Dune : Desert \\{", -1)).hasSize(61);
    }

    /**
     * The formatter of the platform still reads the old settings.
     */
    @Test
    public void oldSettingsFollowTheValues() {
        CodeStyleSettings settings = new CodeStyleSettings();
        assertThat(settings.getLanguageIndentOptions(SandLanguage.INSTANCE).INDENT_SIZE).isEqualTo(4);

        CodeStyleValues values = settings.getValues(SandLanguage.INSTANCE);
        values.set(StandardCodeStyle.INDENT_SIZE, 2);
        values.set(StandardCodeStyle.CLASS_BRACE_STYLE, BraceStyle.NextLine);
        values.set(StandardCodeStyle.WRAP_ON_TYPING, true);
        CommonCodeStyleSettings common = settings.getCommonSettings(SandLanguage.INSTANCE);
        assertThat(settings.getLanguageIndentOptions(SandLanguage.INSTANCE).INDENT_SIZE).isEqualTo(2);
        assertThat(common.CLASS_BRACE_STYLE).isEqualTo(CommonCodeStyleSettings.NEXT_LINE);
        assertThat(settings.isWrapOnTyping(SandLanguage.INSTANCE)).isTrue();

        CodeStyleSettings clone = settings.clone();
        assertThat(clone).isEqualTo(settings);
        assertThat(clone.getLanguageIndentOptions(SandLanguage.INSTANCE).INDENT_SIZE).isEqualTo(2);

        clone.getValues(SandLanguage.INSTANCE).set(StandardCodeStyle.INDENT_SIZE, 8);
        assertThat(clone).isNotEqualTo(settings);
        assertThat(values.get(StandardCodeStyle.INDENT_SIZE)).as("a copy is on its own").isEqualTo(2);
    }

    @Test
    public void defaultsAreUsed(CodeInsightTestFixture fixture) throws Exception {
        assertThat(format(fixture, TEXT, values -> {
        })).isEqualTo("""
            class Dune : Desert { "ridge" "slope" }

            class Oasis {}
            """);
    }

    @Test
    public void spacesAndBlankLines(CodeInsightTestFixture fixture) throws Exception {
        assertThat(format(fixture, TEXT, values -> {
            values.set(StandardCodeStyle.SPACE_WITHIN_BRACES, false);
            values.set(StandardCodeStyle.SPACE_BEFORE_CLASS_LBRACE, false);
            values.set(StandardCodeStyle.SPACE_BEFORE_COLON, false);
            values.set(StandardCodeStyle.BLANK_LINES_AROUND_CLASS, 2);
        })).isEqualTo("""
            class Dune: Desert{"ridge" "slope"}


            class Oasis{}
            """);
    }

    @Test
    public void wrapsAndIndents(CodeInsightTestFixture fixture) throws Exception {
        assertThat(format(fixture, TEXT, values -> {
            values.set(SandCodeStyle.STRINGS_WRAP, WrapType.ALWAYS);
            values.set(StandardCodeStyle.INDENT_SIZE, 2);
        })).isEqualTo("""
            class Dune : Desert {
              "ridge"
              "slope"
            }

            class Oasis {}
            """);
    }

    @Test
    public void singleStringIsWrappedWithItsBrace(CodeInsightTestFixture fixture) throws Exception {
        assertThat(format(fixture, "class Oasis { \"palms\" }\n", values -> values.set(SandCodeStyle.STRINGS_WRAP, WrapType.ALWAYS)))
            .isEqualTo("""
                class Oasis {
                    "palms"
                }
                """);
    }

    @Test
    public void rightMarginOfTheLanguage(CodeInsightTestFixture fixture) throws Exception {
        assertThat(format(fixture, TEXT, values -> values.set(StandardCodeStyle.RIGHT_MARGIN, 30))).isEqualTo("""
            class Dune : Desert {
                "ridge"
                "slope"
            }

            class Oasis {}
            """);
    }

    @Test
    public void bracesAndOwnIndent(CodeInsightTestFixture fixture) throws Exception {
        assertThat(format(fixture, TEXT, values -> {
            values.set(SandCodeStyle.STRINGS_WRAP, WrapType.ALWAYS);
            values.set(SandCodeStyle.STRING_INDENT_SIZE, 1);
            values.set(StandardCodeStyle.CLASS_BRACE_STYLE, BraceStyle.NextLine);
        })).isEqualTo("""
            class Dune : Desert
            {
             "ridge"
             "slope"
            }

            class Oasis
            {}
            """);
    }

    /**
     * The sample of a page is formatted with the values given to it, the ones of the project do not matter. Definitions are only
     * known to the version of the language the type of the file stands for.
     */
    @Test
    public void sampleOfPageIsFormatted(CodeInsightTestFixture fixture) {
        CodeStyleSettings settings = new CodeStyleSettings();
        settings.getValues(SandLanguage.INSTANCE).set(SandCodeStyle.BLANK_LINES_AROUND_DEFINITION, 2);

        String text = ReadAction.compute(() -> CodeStylePreview.format(
            fixture.getProject(),
            Sand2FileType.INSTANCE,
            """
                // sand
                class Desert {
                    "dunes"
                }
                def storm{
                "wind"
                }
                class Oasis{}
                """,
            settings,
            SandLanguage.INSTANCE
        ));
        assertThat(text).isEqualTo("""
            // sand
            class Desert {
                "dunes"
            }


            def storm {
                "wind"
            }


            class Oasis {}
            """);
    }

    private String format(CodeInsightTestFixture fixture, String text, Consumer<CodeStyleValues> change) throws Exception {
        Project project = fixture.getProject();
        PsiFile file = fixture.addFileToProject("src/format" + myFileCount++ + System.nanoTime() + ".sand", text);

        CodeStyleSettings settings = new CodeStyleSettings();
        change.accept(settings.getValues(SandLanguage.INSTANCE));
        CodeStyleSettingsManager manager = CodeStyleSettingsManager.getInstance(project);
        manager.setTemporarySettings(settings);
        try {
            WriteAction.run(() -> project.getApplication().getInstance(TransferredWriteActionService.class)
                .runOnEdtWithTransferredWriteActionAndWait(() -> CommandProcessor.getInstance().newCommand()
                    .project(project)
                    .run(() -> CodeStyleManager.getInstance(project).reformatText(file, 0, file.getTextLength()))));
        }
        finally {
            manager.dropTemporarySettings();
        }
        return ReadAction.compute(() -> {
            Document document = PsiDocumentManager.getInstance(project).getDocument(file);
            return document.getText();
        });
    }
}
