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
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.language.editor.impl.internal.template.TemplateGroup;
import consulo.language.editor.impl.internal.template.TemplateImpl;
import consulo.language.editor.impl.internal.template.TemplateSettingsImpl;
import consulo.language.editor.impl.internal.template.setting.LiveTemplatesConfigurable;
import consulo.language.editor.template.context.TemplateContext;
import consulo.language.editor.template.context.TemplateContextType;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.project.Project;
import consulo.ui.ex.dialog.DialogService;
import org.jdom.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * @author VISTALL
 * @since 2026-12-28
 */
@ExtendWith(HeadlessProjectExtension.class)
public class LiveTemplatesConfigurableTest {
    private Disposable myUIDisposable;
    /**
     * The templates belong to the application, which other tests use too.
     */
    private List<TemplateGroup> myGroups;

    @BeforeEach
    public void setUp() {
        myUIDisposable = Disposable.newDisposable();
        myGroups = copyGroups();
    }

    @AfterEach
    public void tearDown(CodeInsightTestFixture fixture) throws Exception {
        onUIThread(fixture, () -> {
            Disposer.dispose(myUIDisposable);
            return null;
        });
        TemplateSettingsImpl.getInstanceImpl().setTemplates(myGroups);
    }

    private static List<TemplateGroup> copyGroups() {
        List<TemplateGroup> groups = new ArrayList<>();
        for (TemplateGroup group : TemplateSettingsImpl.getInstanceImpl().getTemplateGroups()) {
            groups.add((TemplateGroup) group.copy());
        }
        return groups;
    }

    @Test
    public void newTemplateIsStoredOnlyWhenApplied(CodeInsightTestFixture fixture) throws Exception {
        onUIThread(fixture, () -> {
            TemplateSettingsImpl settings = TemplateSettingsImpl.getInstanceImpl();
            LiveTemplatesConfigurable page = open(fixture);
            assertThat(page.isModified()).isFalse();

            page.addTemplate(new TemplateImpl("note", "note $NAME$", "user"));
            assertThat(page.isModified()).isTrue();
            assertThat(settings.getTemplate("note", "user")).isNull();

            page.apply();
            assertThat(page.isModified()).isFalse();
            assertThat(settings.getTemplate("note", "user").getString()).isEqualTo("note $NAME$");
            return null;
        });
    }

    @Test
    public void applyDoesNotMakeOtherTemplatesDiffer(CodeInsightTestFixture fixture) throws Exception {
        onUIThread(fixture, () -> {
            TemplateSettingsImpl settings = TemplateSettingsImpl.getInstanceImpl();
            LiveTemplatesConfigurable page = open(fixture);
            page.addTemplate(new TemplateImpl("note", "note", "user"));
            page.apply();

            assertThat(settings.getDefaultTemplates()).isNotEmpty();
            for (TemplateImpl defaultTemplate : settings.getDefaultTemplates()) {
                TemplateImpl template = settings.getTemplate(defaultTemplate.getKey(), defaultTemplate.getGroupName());
                assertThat(template.contentEquals(defaultTemplate)).as(template.toString()).isTrue();
                assertThat(template.contextsEqual(defaultTemplate)).as(template.toString()).isTrue();
            }
            return null;
        });
    }

    @Test
    public void wrongTemplateIsNotStored(CodeInsightTestFixture fixture) throws Exception {
        onUIThread(fixture, () -> {
            LiveTemplatesConfigurable page = open(fixture);
            page.addTemplate(new TemplateImpl("note", "", "user"));
            assertThatThrownBy(page::apply).isInstanceOf(ConfigurationException.class);

            page.reset();
            assertThat(page.isModified()).isFalse();

            page.addTemplate(new TemplateImpl("note", "one", "user"));
            page.addTemplate(new TemplateImpl("note", "two", "user"));
            assertThatThrownBy(page::apply).as("the same abbreviation twice").isInstanceOf(ConfigurationException.class);
            assertThat(TemplateSettingsImpl.getInstanceImpl().getTemplate("note", "user")).isNull();
            return null;
        });
    }

    /**
     * Plugins insert their own templates by id, also after the user has changed them.
     */
    @Test
    public void changedTemplateIsFoundById() {
        TemplateSettingsImpl settings = TemplateSettingsImpl.getInstanceImpl();
        TemplateImpl defaultTemplate = getDefaultTemplate(settings);

        List<TemplateGroup> groups = copyGroups();
        TemplateImpl changed = find(groups, defaultTemplate);
        changed.setString("changed");
        settings.setTemplates(groups);

        assertThat(settings.getTemplateById(defaultTemplate.getId())).isSameAs(changed);
        assertThat(changed.contentEquals(settings.getDefaultTemplate(changed))).isFalse();
    }

    /**
     * The template is disabled from the lookup without the settings page.
     */
    @Test
    public void disabledTemplateDiffersFromDefault() {
        TemplateSettingsImpl settings = TemplateSettingsImpl.getInstanceImpl();
        TemplateImpl defaultTemplate = getDefaultTemplate(settings);
        TemplateImpl template = settings.getTemplate(defaultTemplate.getKey(), defaultTemplate.getGroupName());

        template.setDeactivated(true);
        assertThat(template.contentEquals(settings.getDefaultTemplate(template))).isFalse();
    }

    @Test
    public void inheritedContextIsNotDifference(CodeInsightTestFixture fixture) {
        TemplateContextType type = getContextTypes(fixture).getFirst();

        TemplateContext defaultContext = new TemplateContext();
        TemplateContext context = new TemplateContext();
        boolean inherited = context.isEnabled(type);

        context.setEnabled(type, inherited);
        assertThat(context.getDifference(defaultContext)).isEmpty();

        context.setEnabled(type, !inherited);
        assertThat(context.getDifference(defaultContext)).containsOnlyKeys(type);
    }

    /**
     * The default would enable the context again when the template is loaded.
     */
    @Test
    public void contextOfDefaultWhichIsNotSetIsDifference(CodeInsightTestFixture fixture) {
        TemplateContextType type = getContextTypes(fixture).getFirst();

        TemplateContext context = new TemplateContext();
        boolean inherited = context.isEnabled(type);
        TemplateContext defaultContext = new TemplateContext();
        defaultContext.setEnabled(type, !inherited);

        assertThat(context.getDifference(defaultContext)).containsEntry(type, inherited);
    }

    @Test
    public void contextOfPluginWhichIsNotLoadedIsKept() throws Exception {
        Element element = new Element("context");
        element.addContent(new Element("option").setAttribute("name", "UNKNOWN").setAttribute("value", "true"));
        TemplateContext context = new TemplateContext();
        context.readTemplateContext(element);
        assertThat(context.isSameAsDefault(new TemplateContext())).isFalse();

        Element written = new Element("context");
        context.writeTemplateContext(written, new TemplateContext());
        assertThat(written.getChildren("option")).hasSize(1);
        assertThat(written.getChild("option").getAttributeValue("name")).isEqualTo("UNKNOWN");
    }

    @Test
    public void deletedTemplateOfPluginWhichIsNotLoadedStaysDeleted() {
        TemplateSettingsImpl settings = TemplateSettingsImpl.getInstanceImpl();
        TemplateSettingsImpl.TemplateKey key =
            TemplateSettingsImpl.TemplateKey.keyOf(new TemplateImpl("gone", "gone", "Not Loaded"));
        settings.getDeletedTemplates().add(key);
        try {
            settings.setTemplates(copyGroups());
            assertThat(settings.getDeletedTemplates()).containsExactly(key);
        }
        finally {
            settings.getDeletedTemplates().remove(key);
        }
    }

    private static List<TemplateContextType> getContextTypes(CodeInsightTestFixture fixture) {
        return fixture.getProject().getApplication().getExtensionPoint(TemplateContextType.class).getExtensionList();
    }

    private static TemplateImpl getDefaultTemplate(TemplateSettingsImpl settings) {
        return settings.getDefaultTemplates().stream().filter(template -> template.getId() != null).findFirst().orElseThrow();
    }

    private static TemplateImpl find(List<TemplateGroup> groups, TemplateImpl wanted) {
        for (TemplateGroup group : groups) {
            for (TemplateImpl template : group.getElements()) {
                if (group.getName().equals(wanted.getGroupName()) && template.getKey().equals(wanted.getKey())) {
                    return template;
                }
            }
        }
        throw new AssertionError(wanted);
    }

    private LiveTemplatesConfigurable open(CodeInsightTestFixture fixture) {
        Project project = fixture.getProject();
        LiveTemplatesConfigurable page = new LiveTemplatesConfigurable(
            project.getApplication(),
            TemplateSettingsImpl.getInstanceImpl(),
            project.getApplication().getInstance(EditorBoxBuilderFactory.class),
            project.getApplication().getInstance(DialogService.class)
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
