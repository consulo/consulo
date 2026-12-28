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
package consulo.it.setting;

import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateManager;
import consulo.fileTemplate.FileTemplatesScheme;
import consulo.fileTemplate.impl.internal.FileTemplateManagerImpl;
import consulo.fileTemplate.impl.internal.setting.AllFileTemplatesConfigurable;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.project.Project;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * @author VISTALL
 * @since 2026-12-28
 */
@ExtendWith(HeadlessProjectExtension.class)
public class FileTemplatesConfigurableTest {
    private Disposable myUIDisposable;

    @BeforeEach
    public void setUp() {
        myUIDisposable = Disposable.newDisposable();
    }

    @AfterEach
    public void tearDown() {
        Disposer.dispose(myUIDisposable);
    }

    @Test
    public void newTemplateIsStoredOnlyWhenApplied(CodeInsightTestFixture fixture) throws Exception {
        onUIThread(fixture, () -> {
            FileTemplateManagerImpl manager = getManager(fixture);
            useProjectScheme(manager);

            AllFileTemplatesConfigurable page = open(fixture);
            assertThat(page.isModified()).isFalse();

            page.createNewTemplate("My Notes", "sand", "class ${NAME} {}");
            assertThat(page.isModified()).isTrue();
            assertThat(manager.getTemplate("My Notes")).isNull();

            page.apply();
            assertThat(page.isModified()).isFalse();
            FileTemplate template = manager.getTemplate("My Notes");
            assertThat(template.getText()).isEqualTo("class ${NAME} {}");
            assertThat(template.getExtension()).isEqualTo("sand");
            return null;
        });
    }

    /**
     * They were stored next to the working directory once.
     */
    @Test
    public void templatesOfProjectAreStoredInProject(CodeInsightTestFixture fixture) throws Exception {
        onUIThread(fixture, () -> {
            FileTemplateManagerImpl manager = getManager(fixture);
            useProjectScheme(manager);

            AllFileTemplatesConfigurable page = open(fixture);
            page.createNewTemplate("My Notes", "sand", "class ${NAME} {}");
            page.apply();

            Path directory = Path.of(fixture.getProject().getBasePath(), Project.DIRECTORY_STORE_FOLDER, FileTemplatesScheme.TEMPLATES_DIR);
            assertThat(directory.resolve("My Notes.sand")).hasContent("class ${NAME} {}");
            assertThat(Path.of(manager.getProjectScheme().getTemplatesDir())).isEqualTo(directory);
            assertThat(Files.exists(Path.of("file:"))).isFalse();

            assertThat(getNames(manager, FileTemplatesScheme.DEFAULT)).doesNotContain("My Notes");
            assertThat(getNames(manager, manager.getProjectScheme())).contains("My Notes");
            return null;
        });
    }

    @Test
    public void wrongNameIsNotStored(CodeInsightTestFixture fixture) throws Exception {
        onUIThread(fixture, () -> {
            FileTemplateManagerImpl manager = getManager(fixture);
            useProjectScheme(manager);

            AllFileTemplatesConfigurable page = open(fixture);
            page.createNewTemplate("../notes", "sand", "");
            assertThatThrownBy(page::apply).isInstanceOf(ConfigurationException.class);
            assertThat(getNames(manager, manager.getProjectScheme())).doesNotContain("../notes");

            page.reset();
            assertThat(page.isModified()).isFalse();
            return null;
        });
    }

    @Test
    public void newTemplateGetsFreeName(CodeInsightTestFixture fixture) throws Exception {
        onUIThread(fixture, () -> {
            FileTemplateManagerImpl manager = getManager(fixture);
            useProjectScheme(manager);

            AllFileTemplatesConfigurable page = open(fixture);
            page.createNewTemplate("Notes", "sand", "one");
            page.createNewTemplate("Notes", "sand", "two");
            page.apply();
            assertThat(getNames(manager, manager.getProjectScheme())).contains("Notes", "Notes (1)");
            return null;
        });
    }

    private static void useProjectScheme(FileTemplateManagerImpl manager) {
        manager.setCurrentScheme(manager.getProjectScheme());
    }

    private static List<String> getNames(FileTemplateManagerImpl manager, FileTemplatesScheme scheme) {
        return Stream.of(manager.getTemplates(scheme, FileTemplateManager.DEFAULT_TEMPLATES_CATEGORY)).map(FileTemplate::getName).toList();
    }

    private static FileTemplateManagerImpl getManager(CodeInsightTestFixture fixture) {
        return FileTemplateManagerImpl.getInstanceImpl(fixture.getProject());
    }

    private AllFileTemplatesConfigurable open(CodeInsightTestFixture fixture) {
        Project project = fixture.getProject();
        AllFileTemplatesConfigurable page = new AllFileTemplatesConfigurable(
            project.getApplication(),
            project,
            getManager(fixture),
            project.getApplication().getInstance(EditorBoxBuilderFactory.class)
        );
        page.createUIComponent(myUIDisposable);
        page.reset();
        return page;
    }

    private static void onUIThread(CodeInsightTestFixture fixture, Callable<Void> action) throws Exception {
        fixture.getProject().getUIAccess().giveAsync(() -> {
            try {
                return action.call();
            }
            catch (Exception e) {
                throw new RuntimeException(e);
            }
        }).get(1, TimeUnit.MINUTES);
    }
}
