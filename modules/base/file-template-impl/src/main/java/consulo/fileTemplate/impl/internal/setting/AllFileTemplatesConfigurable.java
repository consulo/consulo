/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.fileTemplate.impl.internal.setting;

import consulo.fileTemplate.impl.internal.FileTemplateManagerImpl;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.application.ApplicationPropertiesComponent;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.ProjectConfigurable;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.fileTemplate.FileTemplateGroupDescriptor;
import consulo.fileTemplate.FileTemplateManager;
import consulo.fileTemplate.FileTemplatesScheme;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.Tab;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.impl.internal.scheme.SchemeBar;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.TabbedLayout;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * @author MYakovlev
 * @since 2022-07-26
 */
@ExtensionImpl
public class AllFileTemplatesConfigurable implements SearchableConfigurable, Configurable.NoScroll, ProjectConfigurable {
    private static final String CURRENT_TAB = "FileTemplates.CurrentTab";

    private final class UI {
        /**
         * Only the schemes which were shown.
         */
        private final Map<FileTemplatesScheme, FileTemplateDrafts> myDrafts = new LinkedHashMap<>();
        private final Map<Tab, FileTemplateTab> myTabs = new LinkedHashMap<>();
        private final TabbedLayout myTabbedLayout = TabbedLayout.create();
        private final DockLayout myLayout = DockLayout.create(Space.MEDIUM);
        private final SchemeBar<FileTemplatesScheme> mySchemeBar;

        private FileTemplatesScheme myScheme = myManager.getCurrentScheme();

        @RequiredUIAccess
        private UI(Disposable uiDisposable) {
            mySchemeBar = SchemeBar.<FileTemplatesScheme>builder(
                AllFileTemplatesConfigurable.this::getSchemes,
                () -> myScheme,
                AllFileTemplatesConfigurable::getSchemeText,
                this::showScheme
            ).build();
            myLayout.top(mySchemeBar);

            for (FileTemplateCategory category : FileTemplateCategory.values()) {
                FileTemplateTab templateTab = createTab(category, uiDisposable);
                if (templateTab != null) {
                    myTabs.put(myTabbedLayout.addTab(category.getTitle(), templateTab), templateTab);
                }
            }
            myLayout.center(myTabbedLayout);

            selectTab(getStoredCategory());
            myTabbedLayout.addSelectListener(event -> {
                FileTemplateTab templateTab = myTabs.get(event.getTab());
                if (templateTab != null) {
                    tabShown(templateTab);
                }
            });
        }

        @RequiredUIAccess
        private @Nullable FileTemplateTab createTab(FileTemplateCategory category, Disposable uiDisposable) {
            if (category != FileTemplateCategory.OTHER) {
                return new FileTemplateListTab(category, myProject, myEditorBoxBuilderFactory, uiDisposable);
            }

            List<FileTemplateGroupDescriptor> groups = FileTemplateTreeTab.collectGroups(myApplication);
            return groups.isEmpty()
                ? null
                : new FileTemplateTreeTab(category, myProject, myEditorBoxBuilderFactory, groups, uiDisposable);
        }

        @RequiredUIAccess
        private void tabShown(FileTemplateTab templateTab) {
            templateTab.activate();
            ApplicationPropertiesComponent.getInstance()
                .setValue(CURRENT_TAB, templateTab.getCategory().name(), FileTemplateCategory.TEMPLATES.name());
        }

        @RequiredUIAccess
        private @Nullable FileTemplateTab selectTab(FileTemplateCategory category) {
            for (Map.Entry<Tab, FileTemplateTab> entry : myTabs.entrySet()) {
                if (entry.getValue().getCategory() == category) {
                    entry.getKey().select();
                    tabShown(entry.getValue());
                    return entry.getValue();
                }
            }
            return null;
        }

        private FileTemplateCategory getSelectedCategory() {
            FileTemplateTab templateTab = myTabs.get(myTabbedLayout.getSelectedTab());
            return templateTab == null ? FileTemplateCategory.TEMPLATES : templateTab.getCategory();
        }

        @RequiredUIAccess
        private void showScheme(FileTemplatesScheme scheme) {
            myScheme = scheme;
            FileTemplateDrafts drafts = myDrafts.computeIfAbsent(scheme, s -> new FileTemplateDrafts(myManager, s));
            myTabs.values().forEach(templateTab -> templateTab.setDrafts(drafts));
        }

        private boolean isModified() {
            return myScheme != myManager.getCurrentScheme() || myDrafts.values().stream().anyMatch(FileTemplateDrafts::isModified);
        }

        @RequiredUIAccess
        private void apply() throws ConfigurationException {
            for (FileTemplateDrafts drafts : myDrafts.values()) {
                FileTemplateDrafts.Problem problem = drafts.findProblem();
                if (problem != null) {
                    showProblem(drafts, problem);
                    throw problem.toException();
                }
            }

            myDrafts.values().forEach(FileTemplateDrafts::apply);
            if (myScheme != myManager.getCurrentScheme()) {
                myManager.setCurrentScheme(myScheme);
            }
        }

        @RequiredUIAccess
        private void showProblem(FileTemplateDrafts drafts, FileTemplateDrafts.Problem problem) {
            if (drafts.getScheme() != myScheme) {
                showScheme(drafts.getScheme());
                mySchemeBar.update();
            }
            FileTemplateTab templateTab = selectTab(problem.category());
            if (templateTab != null) {
                templateTab.editName(problem.draft());
            }
        }

        @RequiredUIAccess
        private void reset() {
            myDrafts.clear();
            showScheme(myManager.getCurrentScheme());
            mySchemeBar.update();
        }
    }

    private final Application myApplication;
    private final Project myProject;
    private final FileTemplateManagerImpl myManager;
    private final EditorBoxBuilderFactory myEditorBoxBuilderFactory;

    private @Nullable UI myUI;

    @Inject
    public AllFileTemplatesConfigurable(
        Application application,
        Project project,
        FileTemplateManager manager,
        EditorBoxBuilderFactory editorBoxBuilderFactory
    ) {
        myApplication = application;
        myProject = project;
        myManager = (FileTemplateManagerImpl) manager;
        myEditorBoxBuilderFactory = editorBoxBuilderFactory;
    }

    private List<FileTemplatesScheme> getSchemes() {
        List<FileTemplatesScheme> schemes = new ArrayList<>();
        schemes.add(FileTemplatesScheme.DEFAULT);
        FileTemplatesScheme projectScheme = myManager.getProjectScheme();
        if (projectScheme != null) {
            schemes.add(projectScheme);
        }
        return schemes;
    }

    private static LocalizeValue getSchemeText(FileTemplatesScheme scheme) {
        return scheme == FileTemplatesScheme.DEFAULT ? IdeLocalize.fileTemplatesSchemeDefault() : IdeLocalize.fileTemplatesSchemeProject();
    }

    private static FileTemplateCategory getStoredCategory() {
        String name = ApplicationPropertiesComponent.getInstance().getValue(CURRENT_TAB);
        for (FileTemplateCategory category : FileTemplateCategory.values()) {
            if (category.name().equals(name)) {
                return category;
            }
        }
        return FileTemplateCategory.TEMPLATES;
    }

    /**
     * Adds a template to the opened page. It is stored when the page is applied.
     */
    @RequiredUIAccess
    public void createNewTemplate(String preferredName, String extension, String text) {
        UI ui = myUI;
        FileTemplateTab templateTab = ui == null ? null : ui.selectTab(FileTemplateCategory.TEMPLATES);
        if (templateTab != null) {
            templateTab.addTemplate(preferredName, extension, text);
        }
    }

    @Override
    public LocalizeValue getDisplayName() {
        return IdeLocalize.titleFileTemplates();
    }

    @Override
    public String getId() {
        return "fileTemplates";
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EDITOR_GROUP;
    }

    @Override
    public String getHelpTopic() {
        UI ui = myUI;
        return (ui == null ? FileTemplateCategory.TEMPLATES : ui.getSelectedCategory()).getHelpTopic();
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable uiDisposable) {
        UI ui = new UI(uiDisposable);
        myUI = ui;
        return ui.myLayout;
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        UI ui = myUI;
        return ui != null && ui.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        UI ui = myUI;
        if (ui != null) {
            ui.apply();
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        UI ui = myUI;
        if (ui != null) {
            ui.reset();
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myUI = null;
    }
}
