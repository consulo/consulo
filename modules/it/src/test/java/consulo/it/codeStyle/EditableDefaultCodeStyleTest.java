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
import consulo.component.persist.RoamingType;
import consulo.component.persist.scheme.ExternalizableScheme;
import consulo.component.persist.scheme.SchemeManager;
import consulo.component.persist.scheme.SchemeManagerFactory;
import consulo.component.persist.scheme.SchemeProcessor;
import consulo.component.store.impl.internal.scheme.SchemeManagerImpl;
import consulo.it.HeadlessProjectExtension;
import consulo.language.codeStyle.CodeStyleScheme;
import consulo.language.codeStyle.CodeStyleSchemes;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.codeStyle.impl.internal.CodeStyleSchemesImpl;
import consulo.language.codeStyle.impl.internal.CodeStyleSchemesModelImpl;
import consulo.project.Project;
import consulo.virtualFileSystem.internal.VirtualFileTracker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The default scheme is changed as any other one, it only can't be deleted.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtendWith(HeadlessProjectExtension.class)
public class EditableDefaultCodeStyleTest {
    private static final class Schemes extends CodeStyleSchemesImpl {
        private Schemes(Application application, Path directory) {
            super(new SchemeManagerFactory() {
                @Override
                public <T, E extends ExternalizableScheme> SchemeManager<T, E> createSchemeManager(
                    String fileSpec,
                    SchemeProcessor<T, E> processor,
                    RoamingType roamingType
                ) {
                    VirtualFileTracker tracker = application.getInstance(VirtualFileTracker.class);
                    return new SchemeManagerImpl<>(fileSpec, tracker, processor, roamingType, null, directory.toFile());
                }

                @Override
                public void updateConfigFilesFromStreamProviders() {
                }
            });
        }
    }

    @Test
    public void changedDefaultSchemeIsSaved(Application application) throws Exception {
        Path directory = Files.createTempDirectory("consulo-it-default-code-style");
        Path file = directory.resolve("Default.json");

        Schemes schemes = new Schemes(application, directory);
        schemes.getSchemeManager().save();
        assertThat(file).doesNotExist();

        schemes.getDefaultScheme().getCodeStyleSettings().setDefaultRightMargin(90);
        schemes.getSchemeManager().save();
        assertThat(Files.readString(file)).contains("\"RIGHT_MARGIN\": \"90\"");

        Schemes loaded = new Schemes(application, directory);
        assertThat(loaded.getSchemes()).hasSize(1);
        CodeStyleScheme scheme = loaded.getDefaultScheme();
        assertThat(scheme.isDefault()).isTrue();
        assertThat(loaded.getCurrentScheme()).isSameAs(scheme);
        assertThat(scheme.getCodeStyleSettings().getDefaultRightMargin()).isEqualTo(90);

        // nothing to keep anymore
        scheme.getCodeStyleSettings().copyFrom(CodeStyleSettings.getDefaults());
        loaded.getSchemeManager().save();
        assertThat(file).doesNotExist();
        assertThat(loaded.getDefaultScheme()).isSameAs(scheme);

        // the same as was in the deleted file
        scheme.getCodeStyleSettings().setDefaultRightMargin(90);
        loaded.getSchemeManager().save();
        assertThat(Files.readString(file)).contains("\"RIGHT_MARGIN\": \"90\"");
    }

    @Test
    public void otherSchemesDoNotTakeChangesOfTheDefaultOne(Application application) throws Exception {
        Path directory = Files.createTempDirectory("consulo-it-default-code-style");
        Files.writeString(directory.resolve("Default.json"), "{\"name\": \"Default\", \"general\": {\"RIGHT_MARGIN\": \"90\"}}");
        Files.writeString(directory.resolve("Own.xml"), """
            <code_scheme name="Own" parent="Default" version="173">
              <option name="AUTODETECT_INDENTS" value="false" />
            </code_scheme>
            """);

        Schemes schemes = new Schemes(application, directory);
        assertThat(schemes.getDefaultScheme().getCodeStyleSettings().getDefaultRightMargin()).isEqualTo(90);
        CodeStyleSettings own = schemes.findSchemeByName("Own").getCodeStyleSettings();
        assertThat(own.AUTODETECT_INDENTS).isFalse();
        assertThat(own.getDefaultRightMargin()).isEqualTo(CodeStyleSettings.getDefaults().getDefaultRightMargin());
    }

    @Test
    public void changesOfThePagesAreCopiedAndOnlyAppliedTogether(Project project) {
        CodeStyleScheme scheme = CodeStyleSchemes.getInstance().getDefaultScheme();
        CodeStyleSettings settings = scheme.getCodeStyleSettings();
        CodeStyleSettings before = settings.clone();
        CodeStyleSchemesModelImpl model = new CodeStyleSchemesModelImpl(project);
        try {
            CodeStyleSettings edited = model.getCloneSettings(scheme);
            assertThat(model.differsFromDefaults(scheme)).isFalse();

            // as a page does it when it is asked to
            model.setPagesSaver(() -> edited.setDefaultRightMargin(77));
            assertThat(model.differsFromDefaults(scheme)).isTrue();
            assertThat(settings.getDefaultRightMargin()).isEqualTo(before.getDefaultRightMargin());

            CodeStyleScheme copy = model.createNewScheme("IT copy", scheme);
            assertThat(copy.getCodeStyleSettings().getDefaultRightMargin()).isEqualTo(77);
            model.addScheme(copy, true);
            assertThat(model.getSelectedScheme()).isSameAs(copy);

            CodeStyleScheme renamed = model.renameScheme(copy, "IT renamed");
            assertThat(model.getSelectedScheme()).isSameAs(renamed);
            assertThat(model.getSchemes()).contains(renamed).doesNotContain(copy);

            model.removeScheme(renamed);
            assertThat(model.getSelectedScheme()).isSameAs(scheme);
            assertThat(model.isSchemeListModified()).isFalse();

            model.copyToProject(scheme);
            assertThat(model.isSchemeListModified()).isTrue();
            assertThat(model.getProjectScheme().getCodeStyleSettings().getDefaultRightMargin()).isNotEqualTo(77);
            model.applyReplacedSchemes();
            model.apply();
            assertThat(model.getProjectScheme().getCodeStyleSettings().getDefaultRightMargin()).isEqualTo(77);
            assertThat(model.isSchemeListModified()).isFalse();

            model.setPagesSaver(() -> {
            });
            model.restoreDefaults(model.getProjectScheme());
            assertThat(model.isSchemeListModified()).isTrue();
            model.reset();
            assertThat(model.isSchemeListModified()).isFalse();
            assertThat(model.getCloneSettings(model.getProjectScheme()).getDefaultRightMargin()).isEqualTo(77);
        }
        finally {
            settings.copyFrom(before);
            CodeStyleSettingsManager.getInstance(project).PER_PROJECT_SETTINGS = null;
        }
    }
}
