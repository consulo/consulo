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
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.project.Project;
import consulo.project.StoreReloadManager;
import consulo.sandboxPlugin.lang.SandLanguage;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The code style file of a project: the XML of an older version stays until a setting changes, then it is JSON.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
@ExtendWith(HeadlessProjectExtension.class)
public class ProjectCodeStyleStoreTest {
    private static final String OLD_FILE = """
        <?xml version="1.0" encoding="UTF-8"?>
        <project>
          <component name="ProjectCodeStyleSettingsManager">
            <option name="PER_PROJECT_SETTINGS">
              <value version="173">
                <option name="RIGHT_MARGIN" value="110" />
                <NotInstalledCodeStyleSettings>
                  <option name="ANYTHING" value="1" />
                </NotInstalledCodeStyleSettings>
                <codeStyleSettings language="SAND">
                  <indentOptions>
                    <option name="INDENT_SIZE" value="2" />
                  </indentOptions>
                </codeStyleSettings>
              </value>
            </option>
            <option name="USE_PER_PROJECT_SETTINGS" value="true" />
          </component>
        </project>
        """;

    @Test
    public void oldFileIsReplacedWhenASettingChanges(Application application, HeadlessProjects projects) throws Exception {
        Path directory = Files.createTempDirectory("consulo-it-code-style");
        Path settingsDirectory = Files.createDirectories(directory.resolve(Project.DIRECTORY_STORE_FOLDER));
        Path xmlFile = settingsDirectory.resolve("codeStyleSettings.xml");
        Path jsonFile = settingsDirectory.resolve("codeStyleSettings.json");
        Files.writeString(xmlFile, OLD_FILE);

        Project project = projects.open(directory);
        CodeStyleSettings settings = CodeStyleSettingsManager.getInstance(project).getCurrentSettings();
        assertThat(settings.getDefaultRightMargin()).isEqualTo(110);
        assertThat(settings.getValues(SandLanguage.INSTANCE).get(StandardCodeStyle.INDENT_SIZE)).isEqualTo(2);

        save(project, application);
        assertThat(Files.readString(xmlFile)).isEqualTo(OLD_FILE);
        assertThat(jsonFile).doesNotExist();

        settings.getValues(SandLanguage.INSTANCE).set(StandardCodeStyle.INDENT_SIZE, 3);
        save(project, application);
        assertThat(xmlFile).doesNotExist();
        assertThat(Files.readString(jsonFile)).isEqualToIgnoringWhitespace("""
            {
              "ProjectCodeStyleSettingsManager": {
                "usePerProjectSettings": true,
                "general": {
                  "RIGHT_MARGIN": "110"
                },
                "languages": {
                  "SAND": {
                    "INDENT_SIZE": "3"
                  }
                },
                "groups": {
                  "NotInstalledCodeStyleSettings": {
                    "ANYTHING": "1"
                  }
                }
              }
            }
            """);
    }

    /**
     * The file is shared through a version control system, so it changes under the running application.
     */
    @Test
    public void jsonChangedOnDiskIsLoaded(Application application, HeadlessProjects projects) throws Exception {
        Path directory = Files.createTempDirectory("consulo-it-code-style");
        Path settingsDirectory = Files.createDirectories(directory.resolve(Project.DIRECTORY_STORE_FOLDER));
        Path jsonFile = settingsDirectory.resolve("codeStyleSettings.json");
        Files.writeString(jsonFile, """
            {
              "ProjectCodeStyleSettingsManager": {
                "usePerProjectSettings": true,
                "languages": { "SAND": { "INDENT_SIZE": "2" } }
              }
            }
            """);

        Project project = projects.open(directory);
        // makes the manager register its listener before anything is changed
        StoreReloadManager.getInstance(project);
        assertThat(getIndent(project)).isEqualTo(2);
        VirtualFile virtualFile = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(jsonFile);
        assertThat(virtualFile).isNotNull();

        Files.writeString(jsonFile, Files.readString(jsonFile).replace("\"2\"", "\"3\" "));
        virtualFile.refresh(false, false);

        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(30);
        while (getIndent(project) != 3 && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        assertThat(getIndent(project)).isEqualTo(3);
    }

    private static int getIndent(Project project) {
        CodeStyleSettings settings = CodeStyleSettingsManager.getInstance(project).getCurrentSettings();
        return settings.getValues(SandLanguage.INSTANCE).get(StandardCodeStyle.INDENT_SIZE);
    }

    private static void save(Project project, Application application) throws Exception {
        project.saveAsync(application.getLastUIAccess())
            .runAsync(CoroutineScope.of(project.coroutineContext()), null)
            .toFuture()
            .get(30, TimeUnit.SECONDS);
    }
}
