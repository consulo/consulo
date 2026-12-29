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
import consulo.execution.impl.internal.console.ConsoleConfigurable;
import consulo.execution.impl.internal.console.ConsoleFoldingSettings;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.language.editor.impl.internal.postfixTemplate.PostfixTemplatesChildConfigurable;
import consulo.language.editor.postfixTemplate.PostfixTemplate;
import consulo.language.editor.postfixTemplate.PostfixTemplateProvider;
import consulo.language.editor.postfixTemplate.PostfixTemplatesSettings;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.sandboxPlugin.ide.codeInsight.template.postfix.templates.SandPostfixTemplateProvider;
import consulo.ui.CheckBoxTree;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.layout.Layout;
import consulo.virtualFileSystem.encoding.ApplicationEncodingManager;
import consulo.virtualFileSystem.encoding.EncodingReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Settings pages are opened, changed, applied and opened again.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
@ExtendWith(HeadlessProjectExtension.class)
public class SmallSettingsPagesTest {
    private Disposable myPage;

    @BeforeEach
    public void setUp() {
        myPage = Disposable.newDisposable();
    }

    @AfterEach
    public void tearDown(CodeInsightTestFixture fixture) throws Exception {
        onUIThread(fixture, () -> {
            Disposer.dispose(myPage);
            return null;
        });
    }

    @Test
    public void consoleFolding(CodeInsightTestFixture fixture) throws Exception {
        ConsoleFoldingSettings settings = ConsoleFoldingSettings.getSettings();
        List<String> oldPatterns = List.copyOf(settings.getPositivePatterns());
        onUIThread(fixture, () -> {
            ConsoleConfigurable page = createConsolePage(fixture);
            settings.getPositivePatterns().clear();
            settings.getPositivePatterns().addAll(List.of("one", "two", "one"));

            open(page);
            assertThat(page.isModified()).as("a pattern which is stored twice").isFalse();

            page.addRule("two");
            assertThat(page.isModified()).as("a pattern which is there already").isFalse();

            page.addRule("three");
            assertThat(page.isModified()).isTrue();

            page.apply();
            assertThat(settings.getPositivePatterns()).containsExactly("one", "two", "three");
            assertThat(page.isModified()).isFalse();

            page.addRule("four");
            page.reset();
            assertThat(page.isModified()).isFalse();

            page.disposeUIResources();
            assertThat(page.isModified()).as("a closed page").isFalse();
            page.apply();
            assertThat(settings.getPositivePatterns()).containsExactly("one", "two", "three");

            settings.getPositivePatterns().clear();
            settings.getPositivePatterns().addAll(oldPatterns);
            return null;
        });
    }

    @Test
    public void consoleEncoding(CodeInsightTestFixture fixture) throws Exception {
        ApplicationEncodingManager manager = fixture.getProject().getApplication().getInstance(ApplicationEncodingManager.class);
        EncodingReference oldEncoding = manager.getDefaultConsoleEncodingReference();
        onUIThread(fixture, () -> {
            for (EncodingReference encoding : List.of(EncodingReference.DEFAULT, new EncodingReference(StandardCharsets.UTF_16BE))) {
                manager.setDefaultConsoleEncodingReference(encoding);

                ConsoleConfigurable page = createConsolePage(fixture);
                open(page);
                assertThat(page.isModified()).as("%s", encoding).isFalse();
                page.apply();
                assertThat(manager.getDefaultConsoleEncodingReference()).isEqualTo(encoding);
                page.disposeUIResources();
            }
            manager.setDefaultConsoleEncodingReference(oldEncoding);
            return null;
        });
    }

    @Test
    public void postfixTemplates(CodeInsightTestFixture fixture) throws Exception {
        PostfixTemplatesSettings settings = PostfixTemplatesSettings.getInstance();
        SandPostfixTemplateProvider provider = fixture.getProject()
            .getApplication()
            .getExtensionPoint(PostfixTemplateProvider.class)
            .findExtensionOrFail(SandPostfixTemplateProvider.class);
        PostfixTemplate template = provider.getTemplates().iterator().next();

        onUIThread(fixture, () -> {
            settings.disableTemplate(template, provider);

            PostfixTemplatesChildConfigurable page = new PostfixTemplatesChildConfigurable(
                provider,
                fixture.getProject().getApplication().getInstance(EditorBoxBuilderFactory.class)
            );
            CheckBoxTree<PostfixTemplate> tree = findTree(page.createUIComponent(myPage));
            page.reset();
            assertThat(page.isModified()).isFalse();
            assertThat(tree.isChecked(template)).isFalse();

            tree.setChecked(template, true);
            assertThat(page.isModified()).isTrue();

            page.apply();
            assertThat(settings.isTemplateEnabled(template, provider)).isTrue();
            assertThat(page.isModified()).isFalse();

            page.disposeUIResources();
            assertThat(page.isModified()).as("a closed page").isFalse();
            return null;
        });
    }

    private static ConsoleConfigurable createConsolePage(CodeInsightTestFixture fixture) {
        return new ConsoleConfigurable(
            ConsoleFoldingSettings::getSettings,
            fixture.getProject().getApplication().getInstance(ApplicationEncodingManager.class),
            ToolbarDecoratorBuilderFactory.getInstance()
        );
    }

    @RequiredUIAccess
    private void open(ConsoleConfigurable page) throws ConfigurationException {
        page.createUIComponent(myPage);
        page.reset();
    }

    @SuppressWarnings("unchecked")
    private static CheckBoxTree<PostfixTemplate> findTree(Component component) {
        CheckBoxTree<PostfixTemplate>[] result = new CheckBoxTree[1];
        collectTree(component, result);
        assertThat(result[0]).isNotNull();
        return result[0];
    }

    @SuppressWarnings("unchecked")
    private static void collectTree(Component component, CheckBoxTree<PostfixTemplate>[] result) {
        if (component instanceof CheckBoxTree<?> tree) {
            result[0] = (CheckBoxTree<PostfixTemplate>) tree;
        }
        else if (component instanceof Layout<?> layout) {
            layout.forEachChild(child -> collectTree(child, result));
        }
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
