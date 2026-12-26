/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.language.copyright.impl.internal.ui;

import consulo.configurable.Settings;
import consulo.content.internal.scope.AllScopeHolder;
import consulo.content.internal.scope.CustomScopesProviderEx;
import consulo.content.scope.NamedScope;
import consulo.content.scope.NamedScopesHolder;
import consulo.content.scope.PackageSet;
import consulo.dataContext.DataManager;
import consulo.language.copyright.config.CopyrightManager;
import consulo.language.copyright.config.CopyrightProfile;
import consulo.language.copyright.localize.LanguageCopyrightLocalize;
import consulo.language.editor.packageDependency.DependencyValidationManager;
import consulo.language.editor.wolfAnalyzer.ProblemScopeHolder;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Hyperlink;
import consulo.ui.Space;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextAttribute;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.layout.DockLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.util.LabeledBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The default copyright profile of a project, and the profiles of its scopes.
 */
class ProjectSettingsPanel {
    /**
     * A choice of the default profile, without a profile for no copyright.
     */
    private record ProfileItem(@Nullable CopyrightProfile profile) {
    }

    private static final ProfileItem NO_COPYRIGHT = new ProfileItem(null);

    private final Project myProject;
    private final CopyrightProfilesPanel myProfilesModel;
    private final CopyrightManager myManager;

    private final MutableFlatDataModel<ProfileItem> myDefaultProfiles;
    private final ComboBox<ProfileItem> myDefaultProfileBox;

    private final MutableFlatDataModel<ScopeSetting> myScopeSettings = FlatDataModel.of(List.of());
    private final Table<ScopeSetting> myScopeTable;

    private final DockLayout myRootLayout;

    @RequiredUIAccess
    ProjectSettingsPanel(Project project, CopyrightProfilesPanel profilesModel) {
        myProject = project;
        myProfilesModel = profilesModel;
        myManager = CopyrightManager.getInstance(project);

        myDefaultProfiles = FlatDataModel.of(createProfileItems());
        myDefaultProfileBox = ComboBox.create(myDefaultProfiles);
        myDefaultProfileBox.setTextRenderer(item -> item == null || item.profile() == null
            ? LanguageCopyrightLocalize.copyrightNoText()
            : LocalizeValue.of(item.profile().getName()));

        myScopeTable = Table.create(myScopeSettings);
        myScopeTable.setAllowMultipleSelect(true);
        myScopeTable.addColumn(LanguageCopyrightLocalize.copyrightScopeColumn(), setting -> setting.myScope)
            .setRenderer((presentation, item) -> {
                NamedScope scope = item.getValue();
                if (scope != null) {
                    boolean exists = NamedScopesHolder.getScope(myProject, scope.getScopeId()) != null;
                    presentation.append(scope.getPresentableName(), exists ? TextAttribute.REGULAR : TextAttribute.ERROR);
                }
            })
            .setEditor(new ScopeEditor());
        myScopeTable.addColumn(LanguageCopyrightLocalize.copyrightCopyrightColumn(), ScopeSetting::getProfileName)
            .setRenderer((presentation, item) -> {
                String profileName = StringUtil.notNullize(item.getValue());
                boolean exists = myProfilesModel.getAllProfiles().containsKey(profileName);
                presentation.append(LocalizeValue.of(profileName), exists ? TextAttribute.REGULAR : TextAttribute.ERROR);
            })
            .setEditor(new ProfileEditor());

        myRootLayout = DockLayout.create(Space.LARGE);
        myRootLayout.top(LabeledBuilder.sided(LanguageCopyrightLocalize.copyrightDefaultProjectCopyright(), myDefaultProfileBox));
        myRootLayout.center(
            ToolbarDecoratorBuilderFactory.getInstance()
                .create(myScopeTable)
                .addOrReplaceAction(new AddScopeSettingAction())
                .disableAction(EditAction.class)
                .build()
        );
        if (!project.isDefault()) {
            myRootLayout.bottom(Hyperlink.create(LanguageCopyrightLocalize.copyrightSelectScopesLabel(), event -> {
                Settings settings = DataManager.getInstance().getDataContext(myScopeTable).getData(Settings.KEY);
                if (settings != null) {
                    settings.select("project.scopes");
                }
            }));
        }
    }

    Component getComponent() {
        return myRootLayout;
    }

    private List<ProfileItem> createProfileItems() {
        List<ProfileItem> items = new ArrayList<>();
        items.add(NO_COPYRIGHT);
        for (CopyrightProfile profile : myProfilesModel.getAllProfiles().values()) {
            items.add(new ProfileItem(profile));
        }
        return items;
    }

    /**
     * Takes over the profiles as they are edited now: the default one stays chosen, and the scopes of a removed profile are dropped.
     */
    @RequiredUIAccess
    void profilesChanged() {
        CopyrightProfile selected = getDefaultProfile();
        myDefaultProfiles.replaceAll(createProfileItems());
        selectDefaultProfile(selected);

        List<ScopeSetting> settings = new ArrayList<>();
        for (ScopeSetting setting : myScopeSettings) {
            if (setting.updateProfile()) {
                settings.add(setting);
            }
        }
        myScopeSettings.replaceAll(settings);
    }

    private @Nullable CopyrightProfile getDefaultProfile() {
        ProfileItem item = myDefaultProfileBox.getValue();
        return item == null ? null : item.profile();
    }

    @RequiredUIAccess
    private void selectDefaultProfile(@Nullable CopyrightProfile profile) {
        ProfileItem toSelect = NO_COPYRIGHT;
        for (ProfileItem item : myDefaultProfiles) {
            // a renamed profile is the same object, a stored one is found by its name
            if (profile != null && profile.equals(item.profile())) {
                toSelect = item;
                break;
            }
        }
        myDefaultProfileBox.setValue(toSelect);
    }

    private Map<String, String> getMapping() {
        Map<String, String> mapping = new LinkedHashMap<>();
        for (ScopeSetting setting : myScopeSettings) {
            mapping.put(setting.myScope.getScopeId(), setting.getProfileName());
        }
        return mapping;
    }

    @RequiredUIAccess
    boolean isModified() {
        if (!Objects.equals(myManager.getDefaultCopyright(), getDefaultProfile())) {
            return true;
        }

        // the first scope which has a file wins, so their order matters
        return !List.copyOf(myManager.getCopyrightsMapping().entrySet()).equals(List.copyOf(getMapping().entrySet()));
    }

    @RequiredUIAccess
    void apply() {
        Map<String, CopyrightProfile> profiles = new HashMap<>();
        for (CopyrightProfile profile : myManager.getCopyrights()) {
            profiles.put(profile.getName(), profile);
        }

        myManager.clearCopyrights();
        for (CopyrightProfile profile : profiles.values()) {
            myManager.addCopyright(profile);
        }

        for (Map.Entry<String, String> entry : getMapping().entrySet()) {
            myManager.mapCopyright(entry.getKey(), entry.getValue());
        }

        CopyrightProfile defaultProfile = getDefaultProfile();
        myManager.setDefaultCopyright(defaultProfile == null ? null : profiles.getOrDefault(defaultProfile.getName(), defaultProfile));
    }

    @RequiredUIAccess
    void reset() {
        myDefaultProfiles.replaceAll(createProfileItems());
        selectDefaultProfile(myManager.getDefaultCopyright());

        DependencyValidationManager scopesManager = DependencyValidationManager.getInstance(myProject);
        List<ScopeSetting> settings = new ArrayList<>();
        for (Map.Entry<String, String> entry : new LinkedHashMap<>(myManager.getCopyrightsMapping()).entrySet()) {
            NamedScope scope = scopesManager.getScope(entry.getKey());
            if (scope == null) {
                myManager.unmapCopyright(entry.getKey());
                continue;
            }

            ScopeSetting setting = new ScopeSetting(scope, entry.getValue());
            setting.updateProfile();
            settings.add(setting);
        }
        myScopeSettings.replaceAll(settings);
    }

    private List<NamedScope> getAvailableScopes() {
        DependencyValidationManager scopesManager = DependencyValidationManager.getInstance(myProject);
        List<NamedScope> scopes = new ArrayList<>(Arrays.asList(scopesManager.getScopes()));
        for (PackageSet unnamedScope : scopesManager.getUnnamedScopes().values()) {
            scopes.add(new NamedScope.UnnamedScope(unnamedScope));
        }
        scopes.remove(myProject.getInstance(ProblemScopeHolder.class).getProblemsScope());
        CustomScopesProviderEx.filterNoSettingsScopes(myProject, scopes);
        return scopes;
    }

    /**
     * A row of the table. It keeps the profile itself, so the row follows a profile which is renamed.
     */
    private class ScopeSetting {
        private NamedScope myScope;
        private String myProfileName;
        private @Nullable CopyrightProfile myProfile;

        private ScopeSetting(NamedScope scope, String profileName) {
            myScope = scope;
            myProfileName = profileName;
        }

        private String getProfileName() {
            CopyrightProfile profile = myProfile;
            return profile == null ? myProfileName : profile.getName();
        }

        /**
         * @return false if the profile is not there anymore
         */
        private boolean updateProfile() {
            CopyrightProfile profile = myProfilesModel.getAllProfiles().get(getProfileName());
            if (profile == null) {
                return false;
            }
            myProfile = profile;
            myProfileName = profile.getName();
            return true;
        }
    }

    private class AddScopeSettingAction extends AddAction<ScopeSetting> {
        @RequiredUIAccess
        @Override
        public void updateAtUI(AnActionEvent e) {
            super.updateAtUI(e);
            if (myProfilesModel.getAllProfiles().isEmpty()) {
                e.getPresentation().setEnabled(false);
            }
        }

        @RequiredUIAccess
        @Override
        protected void doAdd(AnActionEvent e) {
            Map<String, CopyrightProfile> profiles = myProfilesModel.getAllProfiles();
            if (profiles.isEmpty()) {
                return;
            }

            ScopeSetting setting = new ScopeSetting(AllScopeHolder.getInstance().getAllScope(), profiles.keySet().iterator().next());
            setting.updateProfile();
            myScopeSettings.add(setting);
            myScopeTable.deselectAll();
            myScopeTable.select(setting);
        }
    }

    private class ScopeEditor implements TableItemEditor<ScopeSetting, NamedScope> {
        @RequiredUIAccess
        @Override
        public ValueComponent<NamedScope> createComponent(ScopeSetting setting) {
            List<NamedScope> scopes = getAvailableScopes();
            ComboBox<NamedScope> comboBox = ComboBox.create(scopes);
            comboBox.setTextRenderer(scope -> scope == null ? LocalizeValue.empty() : scope.getPresentableName());
            for (NamedScope scope : scopes) {
                if (scope.getScopeId().equals(setting.myScope.getScopeId())) {
                    comboBox.setValue(scope, false);
                    break;
                }
            }
            return comboBox;
        }

        @RequiredUIAccess
        @Override
        public void commit(ScopeSetting setting, @Nullable NamedScope scope) {
            if (scope != null) {
                setting.myScope = scope;
            }
        }
    }

    private class ProfileEditor implements TableItemEditor<ScopeSetting, String> {
        @RequiredUIAccess
        @Override
        public ValueComponent<String> createComponent(ScopeSetting setting) {
            ComboBox<String> comboBox = ComboBox.create(List.copyOf(myProfilesModel.getAllProfiles().keySet()));
            comboBox.setValue(setting.getProfileName(), false);
            return comboBox;
        }

        @RequiredUIAccess
        @Override
        public void commit(ScopeSetting setting, @Nullable String profileName) {
            if (profileName != null) {
                setting.myProfile = null;
                setting.myProfileName = profileName;
                setting.updateProfile();
            }
        }
    }
}
