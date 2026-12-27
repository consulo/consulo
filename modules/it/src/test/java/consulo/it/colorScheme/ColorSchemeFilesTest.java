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

import consulo.application.Application;
import consulo.codeEditor.DefaultLanguageHighlighterColors;
import consulo.colorScheme.EditorColorKey;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.EffectType;
import consulo.colorScheme.FontSize;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.colorScheme.impl.internal.EditorColorsManagerImpl;
import consulo.colorScheme.internal.FontPreferencesManager;
import consulo.component.persist.RoamingType;
import consulo.component.persist.scheme.ExternalizableScheme;
import consulo.component.persist.scheme.SchemeManager;
import consulo.component.persist.scheme.SchemeManagerFactory;
import consulo.component.persist.scheme.SchemeProcessor;
import consulo.component.store.impl.internal.json.StateJsonBinder;
import consulo.component.store.impl.internal.scheme.SchemeManagerImpl;
import consulo.it.AllowLogError;
import consulo.it.HeadlessApplicationExtension;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import consulo.ui.font.Font;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.internal.VirtualFileTracker;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The files of color schemes, the ones older versions wrote too.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class ColorSchemeFilesTest {
    private static final String OLD = """
        <scheme name="Mine" version="124" parent_scheme="Darcula">
          <option name="LINE_SPACING" value="1.4" />
          <font>
            <option name="EDITOR_FONT_NAME" value="JetBrains Mono" />
            <option name="EDITOR_FONT_SIZE" value="15" />
          </font>
          <font>
            <option name="EDITOR_FONT_NAME" value="Monospaced" />
            <option name="EDITOR_FONT_SIZE" value="17" />
          </font>
          <option name="CONSOLE_FONT_NAME" value="Monospaced" />
          <option name="CONSOLE_FONT_SIZE" value="11" />
          <option name="CONSOLE_LINE_SPACING" value="1.1" />
          <option name="EDITOR_QUICK_DOC_FONT_SIZE" value="LARGE" />
          <colors>
            <option name="CARET_ROW_COLOR" value="0" />
            <option name="INDENT_GUIDE" value="ff" />
            <option name="WHITESPACES" value="" />
            <option name="IT_NOT_INSTALLED_COLOR" value="abcdef" />
          </colors>
          <attributes>
            <option name="DEFAULT_KEYWORD">
              <value>
                <option name="FOREGROUND" value="b30000" />
                <option name="FONT_TYPE" value="3" />
                <option name="EFFECT_COLOR" value="ff00" />
                <option name="EFFECT_TYPE" value="2" />
                <option name="ERROR_STRIPE_COLOR" value="123" />
              </value>
            </option>
            <option name="DEFAULT_COMMA">
              <value />
            </option>
            <option name="IT_NOT_INSTALLED_KEY" baseAttributes="IT_NOT_INSTALLED_BASE" />
          </attributes>
        </scheme>
        """;

    private static final TextAttributesKey COMMA = TextAttributesKey.find("DEFAULT_COMMA");

    @TempDir
    private Path myDirectory;

    @Test
    public void oldFileIsRead(Application application, FontPreferencesManager fonts) throws Exception {
        Files.writeString(myDirectory.resolve("Mine.icls"), OLD);
        checkMine(load(application, fonts).getScheme("Mine"));
    }

    /**
     * It has values which are the same in the parent scheme, they are no reason to write the file again.
     */
    @Test
    public void oldFileStaysUntilTheSchemeChanges(Application application, FontPreferencesManager fonts) throws Exception {
        Path oldFile = myDirectory.resolve("Mine.icls");
        Path file = myDirectory.resolve("Mine.json");
        Files.writeString(oldFile, OLD);

        EditorColorsManagerImpl manager = load(application, fonts);
        manager.getSchemeManager().save();
        assertThat(Files.readString(oldFile)).isEqualTo(OLD);
        assertThat(file).doesNotExist();

        manager.getScheme("Mine").setColor(color("GUTTER_BACKGROUND"), RGBColor.fromRGBValue(0x102030));
        manager.getSchemeManager().save();
        assertThat(oldFile).doesNotExist();
        assertThat(Files.readString(file)).contains("\"GUTTER_BACKGROUND\": \"102030\"").contains("\"inherit\": \"IT_NOT_INSTALLED_BASE\"");

        String written = Files.readString(file);
        EditorColorsManagerImpl again = load(application, fonts);
        EditorColorsScheme scheme = again.getScheme("Mine");
        checkMine(scheme);
        assertThat(rgb(scheme.getColor(color("GUTTER_BACKGROUND")))).isEqualTo(0x102030);
        again.getSchemeManager().save();
        assertThat(Files.readString(file)).isEqualTo(written);
    }

    /**
     * Files of the oldest versions, there may be some which were never changed since.
     */
    @Test
    public void xmlExtensionIsReadToo(Application application, FontPreferencesManager fonts) throws Exception {
        Files.writeString(myDirectory.resolve("Mine.xml"), OLD);
        checkMine(load(application, fonts).getScheme("Mine"));
    }

    @Test
    public void onlyWhatDiffersFromTheParentIsWritten(Application application, FontPreferencesManager fonts) throws Exception {
        EditorColorsManagerImpl manager = load(application, fonts);
        EditorColorsScheme scheme = (EditorColorsScheme) manager.getScheme(EditorColorsScheme.DARCULA_SCHEME_NAME).clone();
        scheme.setName("Copy");
        manager.addColorsScheme(scheme);
        manager.getSchemeManager().save();
        assertThat(Files.readString(myDirectory.resolve("Copy.json"))).isEqualToIgnoringWhitespace("{\"name\": \"Copy\", \"parent\": \"Darcula\"}");

        scheme.setUseLigatures(false);
        manager.getSchemeManager().save();
        assertThat(Files.readString(myDirectory.resolve("Copy.json"))).contains("\"ligatures\": false").doesNotContain("families", "console");
        assertThat(load(application, fonts).getScheme("Copy").isUseLigatures()).isFalse();
    }

    /**
     * XML had no way to say it, the color of the parent scheme came back with a restart.
     */
    @Test
    public void noColorIsKept(Application application, FontPreferencesManager fonts) throws Exception {
        EditorColorsManagerImpl manager = load(application, fonts);
        EditorColorsScheme scheme = manager.getScheme(EditorColorsScheme.DEFAULT_SCHEME_NAME);
        assertThat(scheme.getColor(color("CARET_ROW_COLOR"))).isNotNull();
        scheme.setColor(color("CARET_ROW_COLOR"), null);
        manager.getSchemeManager().save();

        assertThat(Files.readString(myDirectory.resolve("Default.json"))).contains("\"CARET_ROW_COLOR\": \"\"");
        assertThat(load(application, fonts).getScheme(EditorColorsScheme.DEFAULT_SCHEME_NAME).getColor(color("CARET_ROW_COLOR"))).isNull();
    }

    /**
     * Its bundled scheme came with a plugin which is not installed any more.
     */
    @Test
    public void parentWhichIsMissing(Application application, FontPreferencesManager fonts) throws Exception {
        Path file = myDirectory.resolve("Lost.json");
        Files.writeString(file, "{\"name\": \"Lost\", \"parent\": \"Not Installed\"}");
        EditorColorsManagerImpl manager = load(application, fonts);
        EditorColorsScheme scheme = manager.getScheme("Lost");
        assertThat(scheme.getAttributes(DefaultLanguageHighlighterColors.KEYWORD)).isNotNull();

        scheme.setColor(color("CARET_ROW_COLOR"), RGBColor.fromRGBValue(1));
        manager.getSchemeManager().save();
        assertThat(Files.readString(file)).contains("\"parent\": \"Not Installed\"");
    }

    /**
     * The settings are kept in a repository of the user for example.
     */
    @Test
    public void fileChangedBySomebodyElseIsNotDeletedByTheNextSave(Application application, FontPreferencesManager fonts) throws Exception {
        Path file = myDirectory.resolve("Mine.json");
        Files.writeString(file, "{\"name\": \"Mine\", \"parent\": \"Default\", \"quickDocSize\": \"LARGE\"}");
        EditorColorsManagerImpl manager = load(application, fonts);
        refresh();
        String changed = "{\"name\": \"Mine\", \"parent\": \"Default\", \"quickDocSize\": \"MEDIUM\"}";
        Files.writeString(file, changed);
        refresh();
        assertThat(manager.getScheme("Mine").getQuickDocFontSize()).isEqualTo(FontSize.MEDIUM);
        manager.getSchemeManager().save();
        assertThat(Files.readString(file)).isEqualTo(changed);
    }

    @Test
    public void oldFileReplacedBySomebodyElse(Application application, FontPreferencesManager fonts) throws Exception {
        Path oldFile = myDirectory.resolve("Mine.icls");
        Path file = myDirectory.resolve("Mine.json");
        Files.writeString(oldFile, OLD);
        EditorColorsManagerImpl manager = load(application, fonts);
        refresh();
        Files.delete(oldFile);
        String replaced = "{\"name\": \"Mine\", \"parent\": \"Default\", \"quickDocSize\": \"MEDIUM\"}";
        Files.writeString(file, replaced);
        refresh();
        assertThat(manager.getScheme("Mine")).isNotNull();
        assertThat(manager.getScheme("Mine").getQuickDocFontSize()).isEqualTo(FontSize.MEDIUM);
        manager.getSchemeManager().save();
        assertThat(Files.readString(file)).isEqualTo(replaced);

        // it comes back beside the new one, the new one counts
        Files.writeString(oldFile, OLD);
        refresh();
        assertThat(manager.getScheme("Mine").getQuickDocFontSize()).isEqualTo(FontSize.MEDIUM);
    }

    /**
     * It is not the scheme of the user which is written over it.
     */
    @Test
    @AllowLogError("consulo.it.HeadlessAnswers")
    public void unreadableFileStays(Application application, FontPreferencesManager fonts) throws Exception {
        Path file = myDirectory.resolve("Mine.json");
        String broken = "<<<<<<< HEAD {\"name\": \"Mine\"";
        Files.writeString(file, broken);
        EditorColorsManagerImpl manager = load(application, fonts);
        manager.getSchemeManager().save();
        assertThat(Files.readString(file)).isEqualTo(broken);

        EditorColorsScheme scheme = (EditorColorsScheme) manager.getScheme(EditorColorsScheme.DEFAULT_SCHEME_NAME).clone();
        scheme.setName("Mine");
        manager.addColorsScheme(scheme);
        manager.getSchemeManager().save();
        assertThat(Files.readString(file)).isEqualTo(broken);
        assertThat(load(application, fonts).getScheme("Mine")).as("written into another file").isNotNull();
        waitForMessages(application);
    }

    /**
     * The settings set all values of all schemes again.
     */
    @Test
    public void sameValuesAreNotAChange(Application application, FontPreferencesManager fonts) throws Exception {
        Path oldFile = myDirectory.resolve("Mine.icls");
        Files.writeString(oldFile, OLD);
        EditorColorsManagerImpl manager = load(application, fonts);
        List<EditorColorsScheme> schemes = List.of(manager.getAllSchemes());
        for (EditorColorsScheme scheme : schemes) {
            EditorColorsScheme edited = (EditorColorsScheme) scheme.clone();
            scheme.setFontPreferences(edited.getFontPreferences());
            scheme.setLineSpacing(scheme.getLineSpacing());
            scheme.setConsoleFontPreferences(edited.getConsoleFontPreferences());
            scheme.setConsoleLineSpacing(scheme.getConsoleLineSpacing());
            scheme.setQuickDocFontSize(scheme.getQuickDocFontSize());
        }
        manager.setSchemes(schemes);
        manager.getSchemeManager().save();
        assertThat(fileNames()).containsExactly("Mine.icls");

        manager.setSchemes(List.of());
        manager.getSchemeManager().save();
        assertThat(fileNames()).isEmpty();
        assertThat(manager.getScheme(EditorColorsScheme.DEFAULT_SCHEME_NAME)).as("a bundled one stays").isNotNull();
    }

    @Test
    public void schemeReplacedByAnImportedOneKeepsItsFile(Application application, FontPreferencesManager fonts) throws Exception {
        Path file = myDirectory.resolve("Mine.json");
        Files.writeString(file, "{\"name\": \"Mine\", \"parent\": \"Default\", \"quickDocSize\": \"LARGE\"}");
        EditorColorsManagerImpl manager = load(application, fonts);
        EditorColorsScheme imported = (EditorColorsScheme) manager.getScheme(EditorColorsScheme.DEFAULT_SCHEME_NAME).clone();
        imported.setName("Mine");
        imported.setQuickDocFontSize(FontSize.MEDIUM);
        manager.addColorsScheme(imported);
        manager.getSchemeManager().save();
        assertThat(fileNames()).containsExactly("Mine.json");
        assertThat(Files.readString(file)).contains("MEDIUM");
    }

    @Test
    @AllowLogError
    public void failedSaveIsTriedAgain(Application application, FontPreferencesManager fonts) throws Exception {
        Path oldFile = myDirectory.resolve("Mine.icls");
        Path file = myDirectory.resolve("Mine.json");
        Files.writeString(oldFile, OLD);
        EditorColorsManagerImpl manager = load(application, fonts);
        manager.getScheme("Mine").setLineSpacing(1.7f);

        Files.createDirectories(file.resolve("in the way"));
        manager.getSchemeManager().save();
        assertThat(oldFile).as("there is nothing else yet").hasContent(OLD);

        Files.delete(file.resolve("in the way"));
        Files.delete(file);
        manager.getSchemeManager().save();
        assertThat(fileNames()).containsExactly("Mine.json");
        assertThat(load(application, fonts).getScheme("Mine").getLineSpacing()).isEqualTo(1.7f);
        waitForMessages(application);
    }

    /**
     * Two values changed at once in the same way cancel each other out in the hash of a map.
     */
    @Test
    public void hashOfStates() throws Exception {
        byte[] first = "{\"name\": \"X\", \"languages\": {\"JAVA\": {\"INDENT_SIZE\": \"2\", \"TAB_SIZE\": \"2\"}}}".getBytes(StandardCharsets.UTF_8);
        byte[] second = "{\"languages\": {\"JAVA\": {\"TAB_SIZE\": \"8\", \"INDENT_SIZE\": \"8\"}}, \"name\": \"X\"}".getBytes(StandardCharsets.UTF_8);
        byte[] third = "{\"languages\": {\"JAVA\": {\"TAB_SIZE\": \"2\", \"INDENT_SIZE\": \"2\"}}, \"name\": \"X\"}".getBytes(StandardCharsets.UTF_8);
        assertThat(StateJsonBinder.hash(second)).isNotEqualTo(StateJsonBinder.hash(first));
        assertThat(StateJsonBinder.hash(third)).isEqualTo(StateJsonBinder.hash(first));
    }

    /**
     * The user is told what could not be read or written, that is not to be reported in the next test.
     */
    private static void waitForMessages(Application application) {
        application.getLastUIAccess().giveAndWait(() -> {
        });
    }

    private List<String> fileNames() throws IOException {
        if (!Files.exists(myDirectory)) {
            // deleted with its last file
            return List.of();
        }
        try (Stream<Path> files = Files.list(myDirectory)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    private void refresh() {
        VirtualFile directory = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(myDirectory);
        for (VirtualFile child : directory.getChildren()) {
            assertThat(child.isValid()).isTrue();
        }
        directory.refresh(false, true);
    }

    private static void checkMine(EditorColorsScheme scheme) {
        assertThat(scheme.getFontPreferences().getRealFontFamilies()).containsExactly("JetBrains Mono", "Monospaced");
        assertThat(scheme.getFontPreferences().getSize("JetBrains Mono")).isEqualTo(15);
        assertThat(scheme.getFontPreferences().getSize("Monospaced")).isEqualTo(17);
        assertThat(scheme.isUseLigatures()).as("not written means no in this format, whatever the parent has").isFalse();
        assertThat(scheme.getLineSpacing()).isEqualTo(1.4f);
        assertThat(scheme.getConsoleFontName()).isEqualTo("Monospaced");
        assertThat(scheme.getConsoleFontSize(false)).isEqualTo(11);
        assertThat(scheme.getConsoleLineSpacing()).isEqualTo(1.1f);
        assertThat(scheme.getQuickDocFontSize()).isEqualTo(FontSize.LARGE);

        assertThat(rgb(scheme.getColor(color("CARET_ROW_COLOR")))).isZero();
        assertThat(rgb(scheme.getColor(color("INDENT_GUIDE")))).isEqualTo(0xff);
        assertThat(rgb(scheme.getColor(color("IT_NOT_INSTALLED_COLOR")))).isEqualTo(0xabcdef);
        assertThat(scheme.getColor(color("WHITESPACES"))).as("an empty value says nothing").isNotNull();

        TextAttributes keyword = scheme.getAttributes(DefaultLanguageHighlighterColors.KEYWORD);
        assertThat(rgb(keyword.getForegroundColor())).isEqualTo(0xb30000);
        assertThat(keyword.getFontType()).isEqualTo(Font.BOLD | Font.ITALIC);
        assertThat(keyword.getEffectType()).isEqualTo(EffectType.WAVE_UNDERSCORE);
        assertThat(rgb(keyword.getEffectColor())).isEqualTo(0xff00);
        assertThat(rgb(keyword.getErrorStripeColor())).isEqualTo(0x123);
        assertThat(scheme.getAttributes(COMMA).isEmpty()).isTrue();
        assertThat(scheme.getAttributes(COMMA).isFallbackEnabled()).isFalse();
    }

    private static EditorColorKey color(String name) {
        return EditorColorKey.find(name);
    }

    private static int rgb(@Nullable ColorValue color) {
        assertThat(color).isNotNull();
        return RGBColor.toRGBValue(color.toRGB()) & 0xFFFFFF;
    }

    /**
     * @return a manager over the files of the directory, as after a start
     */
    private EditorColorsManagerImpl load(Application application, FontPreferencesManager fonts) {
        VirtualFileTracker tracker = application.getInstance(VirtualFileTracker.class);
        return new EditorColorsManagerImpl(application, new SchemeManagerFactory() {
            @Override
            public <T, E extends ExternalizableScheme> SchemeManager<T, E> createSchemeManager(
                String fileSpec,
                SchemeProcessor<T, E> processor,
                RoamingType roamingType
            ) {
                return new SchemeManagerImpl<>(fileSpec, tracker, processor, roamingType, null, myDirectory.toFile());
            }

            @Override
            public void updateConfigFilesFromStreamProviders() {
            }
        }, fonts);
    }
}
