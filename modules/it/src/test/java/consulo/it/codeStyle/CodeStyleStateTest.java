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

import consulo.application.Application;
import consulo.component.persist.StateJsonSerializer;
import consulo.it.HeadlessApplicationExtension;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.internal.state.CodeStyleManagerState;
import consulo.language.codeStyle.internal.state.CodeStyleSchemeState;
import consulo.language.codeStyle.internal.state.CodeStyleXml;
import consulo.language.codeStyle.internal.state.LoadedSchemeState;
import consulo.util.jdom.JDOMUtil;
import org.jdom.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The state of the code style and the reader of the XML written by older versions: both give the same settings as the old
 * loader, and nothing of the file is lost.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class CodeStyleStateTest {
    /**
     * Everything the XML may have: options of the root, nested ones, indents, languages and groups of plugins which are not here.
     */
    private static final String SCHEME = """
        <code_scheme name="Team" parent="Default" version="173">
          <option name="OTHER_INDENT_OPTIONS">
            <value>
              <option name="INDENT_SIZE" value="2" />
              <option name="CONTINUATION_INDENT_SIZE" value="4" />
              <option name="TAB_SIZE" value="8" />
            </value>
          </option>
          <option name="LINE_SEPARATOR" value="&#10;" />
          <option name="FIELD_NAME_PREFIX" value="my" />
          <option name="IMPORT_LAYOUT_TABLE">
            <value>
              <package name="javax" withSubpackages="true" static="false" />
              <emptyLine />
              <package name="" withSubpackages="true" static="true" />
            </value>
          </option>
          <option name="RIGHT_MARGIN" value="160" />
          <option name="WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN" value="true" />
          <option name="SOFT_MARGINS" value="80,120" />
          <option name="METHOD_PARAMETERS_WRAP" value="5" />
          <option name="DO_NOT_FORMAT">
            <list>
              <fileSet type="pattern" pattern="*.min.js" />
            </list>
          </option>
          <JavaCodeStyleSettings>
            <option name="FIELD_NAME_PREFIX" value="my" />
          </JavaCodeStyleSettings>
          <ScalaCodeStyleSettings>
            <option name="alwaysUsedImports">
              <array>
                <option value="java.util.{List => JList}" />
              </array>
            </option>
            <option name="SPACE_AFTER_COLON" value="false" />
          </ScalaCodeStyleSettings>
          <REPEAT_ANNOTATIONS>
            <ANNO name="com.example.Repeated" />
          </REPEAT_ANNOTATIONS>
          <ADDITIONAL_INDENT_OPTIONS fileType="haml">
            <option name="INDENT_SIZE" value="3" />
          </ADDITIONAL_INDENT_OPTIONS>
          <codeStyleSettings language="NOT_INSTALLED">
            <option name="RIGHT_MARGIN" value="90" />
            <option name="CALL_PARAMETERS_WRAP" value="5" />
            <indentOptions>
              <option name="INDENT_SIZE" value="2" />
              <option name="USE_TAB_CHARACTER" value="true" />
            </indentOptions>
            <arrangement>
              <rules>
                <section>
                  <rule>
                    <match>
                      <FIELD>true</FIELD>
                    </match>
                  </rule>
                </section>
              </rules>
            </arrangement>
          </codeStyleSettings>
        </code_scheme>
        """;

    @Test
    public void schemeIsRead() throws Exception {
        CodeStyleSchemeState state = CodeStyleXml.readScheme(load(SCHEME));

        assertThat(state.name).isEqualTo("Team");
        assertThat(state.parent).isEqualTo("Default");
        assertThat(state.general)
            .containsEntry("RIGHT_MARGIN", "160")
            .containsEntry("LINE_SEPARATOR", "\n")
            .containsEntry("SOFT_MARGINS", "80,120")
            .doesNotContainKeys("OTHER_INDENT_OPTIONS", "IMPORT_LAYOUT_TABLE");
        assertThat(state.otherIndents).containsOnly(
            Map.entry("INDENT_SIZE", "2"),
            Map.entry("CONTINUATION_INDENT_SIZE", "4"),
            Map.entry("TAB_SIZE", "8")
        );
        assertThat(state.fileTypeIndents).containsOnly(Map.entry("haml", Map.of("INDENT_SIZE", "3")));
        assertThat(state.getLanguage("NOT_INSTALLED")).containsOnly(
            Map.entry("RIGHT_MARGIN", "90"),
            Map.entry("CALL_PARAMETERS_WRAP", "5"),
            Map.entry("INDENT_SIZE", "2"),
            Map.entry("USE_TAB_CHARACTER", "true")
        );
        assertThat(state.arrangements).containsOnlyKeys("NOT_INSTALLED");
        assertThat(state.getGroup("JavaCodeStyleSettings")).containsOnly(Map.entry("FIELD_NAME_PREFIX", "my"));
        assertThat(state.getGroup("ScalaCodeStyleSettings")).as("has a value with elements of its own").isNull();
        assertThat(state.xml).hasSize(4);
    }

    @Test
    public void nothingIsLost() throws Exception {
        CodeStyleSchemeState state = CodeStyleXml.readScheme(load(SCHEME));

        assertThat(toSortedText(CodeStyleXml.writeScheme(state))).isEqualTo(toSortedText(load(SCHEME)));
    }

    @Test
    public void jsonGivesTheSameState(Application application) throws Exception {
        CodeStyleSchemeState state = CodeStyleXml.readScheme(load(SCHEME));

        StateJsonSerializer serializer = application.getInstance(StateJsonSerializer.class);
        CodeStyleSchemeState read = serializer.deserialize(CodeStyleSchemeState.class, serializer.serialize(state));
        assertThat(read).isEqualTo(state);
    }

    @Test
    public void settingsAreTheOnesOfTheOldLoader() throws Exception {
        CodeStyleSettings oldSettings = new CodeStyleSettings();
        oldSettings.readExternal(load(SCHEME));

        CodeStyleSettings settings = new CodeStyleSettings();
        settings.loadState(CodeStyleXml.readScheme(load(SCHEME)));

        assertThat(settings).isEqualTo(oldSettings);
        assertThat(settings.getDefaultRightMargin()).isEqualTo(160);
        assertThat(settings.getDefaultSoftMargins()).containsExactly(80, 120);
        assertThat(settings.OTHER_INDENT_OPTIONS.INDENT_SIZE).isEqualTo(2);
        assertThat(settings.getExcludedFiles().getDescriptors()).hasSize(1);
        assertThat(settings.getRepeatAnnotations()).containsExactly("com.example.Repeated");

        Element oldElement = new Element("scheme");
        oldSettings.writeExternal(oldElement);
        Element element = new Element("scheme");
        settings.writeExternal(element);
        assertThat(toSortedText(element)).isEqualTo(toSortedText(oldElement));
    }

    /**
     * Settings of plugins which are not here survive loading, copying and saving.
     */
    @Test
    public void unknownSettingsAreKept() throws Exception {
        CodeStyleSettings settings = new CodeStyleSettings();
        settings.loadState(CodeStyleXml.readScheme(load(SCHEME)));

        CodeStyleSchemeState state = settings.clone().getState();
        CodeStyleSchemeState loaded = CodeStyleXml.readScheme(load(SCHEME));
        assertThat(state.languages).isEqualTo(loaded.languages);
        assertThat(state.groups).isEqualTo(loaded.groups);
        assertThat(state.arrangements).isEqualTo(loaded.arrangements);
        assertThat(state.xml).anyMatch(text -> text.contains("alwaysUsedImports"));
    }

    /**
     * HTML had its options there, a plugin takes them when it is loaded.
     */
    @Test
    public void unknownGeneralOptionsAreKept() throws Exception {
        CodeStyleSettings settings = new CodeStyleSettings();
        settings.loadState(CodeStyleXml.readScheme(load("""
            <value version="173">
              <option name="RIGHT_MARGIN" value="100" />
              <option name="OF_ANOTHER_VERSION" value="x" />
            </value>
            """)));
        settings.setDefaultRightMargin(110);
        assertThat(settings.clone().getState().general)
            .containsOnly(Map.entry("RIGHT_MARGIN", "110"), Map.entry("OF_ANOTHER_VERSION", "x"));

        settings.loadState(new CodeStyleSchemeState());
        assertThat(settings.getState().general).as("those of the state before are gone").doesNotContainKey("OF_ANOTHER_VERSION");
    }

    @Test
    public void unchangedSettingsGiveTheLoadedState() throws Exception {
        // an option which is the default is not needed, saving would leave it out
        CodeStyleSchemeState state = CodeStyleXml.readScheme(load("""
            <value version="173">
              <option name="RIGHT_MARGIN" value="120" />
            </value>
            """));

        CodeStyleSettings settings = new CodeStyleSettings();
        LoadedSchemeState loadedState = new LoadedSchemeState();
        loadedState.load(settings, state);
        assertThat(loadedState.getState(settings)).isSameAs(state);

        settings.setDefaultRightMargin(100);
        assertThat(loadedState.getState(settings).general).containsOnly(Map.entry("RIGHT_MARGIN", "100"));

        settings.setDefaultRightMargin(120);
        assertThat(loadedState.getState(settings)).isSameAs(state);
    }

    @Test
    public void componentOfProjectIsRead() throws Exception {
        CodeStyleManagerState state = CodeStyleXml.readManager(load("""
            <component name="ProjectCodeStyleSettingsManager">
              <option name="PER_PROJECT_SETTINGS">
                <value version="173" />
              </option>
              <option name="USE_PER_PROJECT_SETTINGS" value="true" />
              <option name="PREFERRED_PROJECT_CODE_STYLE" value="IJ4" />
            </component>
            """));

        assertThat(state.hasSameSettings(new CodeStyleSchemeState())).isTrue();
        assertThat(state.hasProjectSettings()).as("empty, but used").isTrue();
        assertThat(state.usePerProjectSettings).isTrue();
        assertThat(state.preferredScheme).isEqualTo("IJ4");
    }

    private static Element load(String text) throws Exception {
        return JDOMUtil.load(new StringReader(text));
    }

    /**
     * The order of the options does not matter.
     */
    private static String toSortedText(Element element) {
        List<String> children = new ArrayList<>();
        boolean list = element.getChildren().stream().anyMatch(it -> it.getAttribute("name") == null);
        for (Element child : element.getChildren()) {
            children.add(toSortedText(child));
        }
        // a list keeps its order, options and settings have names
        if (!list || element.getName().equals("code_scheme") || element.getName().equals("scheme")
            || element.getName().equals("codeStyleSettings")) {
            children.sort(null);
        }

        List<String> attributes = new ArrayList<>();
        element.getAttributes().forEach(attribute -> attributes.add(attribute.getName() + "=" + attribute.getValue()));
        attributes.removeIf(it -> element.getName().equals("code_scheme"));
        return element.getName() + attributes + element.getTextTrim() + children + "\n";
    }
}
