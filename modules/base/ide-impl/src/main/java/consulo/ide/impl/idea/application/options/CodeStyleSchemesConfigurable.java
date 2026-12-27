/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.ide.impl.idea.application.options;

import consulo.annotation.DeprecationInfo;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.localize.ApplicationLocalize;
import consulo.codeEditor.EditorFactory;
import consulo.configurable.*;
import consulo.configurable.internal.ConfigurableWeight;
import consulo.disposer.Disposable;
import consulo.ide.impl.idea.application.options.codeStyle.CodeStyleMainPanel;
import consulo.ide.impl.idea.application.options.codeStyle.CodeStyleSettingsPanelFactory;
import consulo.ide.impl.idea.application.options.codeStyle.LanguageCodeStylePanel;
import consulo.ide.impl.idea.application.options.codeStyle.NewCodeStyleSettingsPanel;
import consulo.ide.impl.idea.application.options.codeStyle.OtherFileTypesCodeStylePanel;
import consulo.ide.impl.idea.application.options.codeStyle.SchemeCodeStylePanel;
import consulo.language.codeStyle.CodeStyleScheme;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.codeStyle.impl.internal.CodeStyleSchemeImpl;
import consulo.language.codeStyle.impl.internal.CodeStyleSchemesModelImpl;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.language.Language;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStylePage;
import consulo.language.codeStyle.setting.CodeStyleSettingsBase;
import consulo.language.codeStyle.setting.CodeStyleSettingsProvider;
import consulo.language.codeStyle.setting.LanguageCodeStyleSettingsProvider;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@ExtensionImpl
public class CodeStyleSchemesConfigurable extends SearchableConfigurable.Parent.Abstract
    implements OptionsContainingConfigurable, ProjectConfigurable, Configurable.NoScroll, Configurable.NoMargin {

    public static final String CONFIGURABLE_ID = "preferences.sourceCode";

    private CodeStyleSchemesModelImpl myModel;
    private List<SchemePanelConfigurable> myPanels;

    private SchemePanelConfigurable myRootConfigurable;

    private boolean myResetCompleted = false;
    private boolean myInitResetInvoked = false;
    private boolean myRevertCompleted = false;

    private boolean myApplyCompleted = false;
    private final Project myProject;

    @Inject
    public CodeStyleSchemesConfigurable(Project project) {
        myProject = project;
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EDITOR_GROUP;
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component createUIComponent(Disposable uiDisposable) {
        myModel = ensureModel();

        if (myRootConfigurable != null) {
            return myRootConfigurable.createUIComponent(uiDisposable);
        }
        return null;
    }

    @Override
    public boolean hasOwnContent() {
        return true;
    }

    @Override
    @RequiredUIAccess
    public void disposeUIResources() {
        if (myPanels != null) {
            try {
                super.disposeUIResources();
                for (SchemePanelConfigurable panel : myPanels) {
                    panel.disposeUIResources();
                }

                if (myRootConfigurable != null) {
                    myRootConfigurable.disposeUIResources();
                }
            }
            finally {
                myPanels = null;
                myModel = null;
                myRootConfigurable = null;
                myResetCompleted = false;
                myRevertCompleted = false;
                myApplyCompleted = false;
                myInitResetInvoked = false;
            }
        }
    }

    @Override
    @RequiredUIAccess
    public synchronized void reset() {
        if (!myInitResetInvoked) {
            try {
                if (!myResetCompleted) {
                    try {
                        resetImpl();
                    }
                    finally {
                        myResetCompleted = true;
                    }
                }
            }
            finally {
                myInitResetInvoked = true;
            }
        }
        else {
            revert();
        }

    }

    @RequiredUIAccess
    private void resetImpl() {
        if (myModel != null) {
            myModel.reset();
        }

        if (myPanels != null) {
            for (SchemePanelConfigurable panel : myPanels) {
                panel.resetPanel();
            }
        }
    }

    @RequiredUIAccess
    public synchronized void resetFromChild() {
        if (!myResetCompleted) {
            try {
                resetImpl();
            }
            finally {
                myResetCompleted = true;
            }
        }
    }

    @RequiredUIAccess
    public void revert() {
        if (myModel.isSchemeListModified() || isSomeSchemeModified()) {
            myRevertCompleted = false;
        }
        if (!myRevertCompleted) {
            try {
                resetImpl();
            }
            finally {
                myRevertCompleted = true;
            }
        }
    }

    @RequiredUIAccess
    private boolean isSomeSchemeModified() {
        if (myPanels != null) {
            for (SchemePanelConfigurable panel : myPanels) {
                if (panel.isPanelModified()) {
                    return true;
                }
            }
        }

        return false;
    }

    @Override
    @RequiredUIAccess
    public void apply() throws ConfigurationException {
        if (!myApplyCompleted) {
            for (SchemePanelConfigurable panel : myPanels) {
                panel.checkPanel();
            }

            try {
                super.apply();

                List<CodeStyleScheme> replacedSchemes = new ArrayList<>();
                for (CodeStyleScheme scheme : new ArrayList<>(myModel.getSchemes())) {
                    boolean isDefaultModified = CodeStyleSchemesModelImpl.cannotBeModified(scheme) && isSchemeModified(scheme);
                    if (isDefaultModified) {
                        CodeStyleScheme newScheme = myModel.createNewScheme(null, scheme);
                        CodeStyleSettings settingsWillBeModified = scheme.getCodeStyleSettings();
                        CodeStyleSettings notModifiedSettings = settingsWillBeModified.clone();
                        // the panel writes into the settings it was created for, so these go to the new scheme
                        ((CodeStyleSchemeImpl) scheme).setCodeStyleSettings(notModifiedSettings);
                        ((CodeStyleSchemeImpl) newScheme).setCodeStyleSettings(settingsWillBeModified);
                        replacedSchemes.add(scheme);
                        myModel.addScheme(newScheme, false);

                        if (myModel.getSelectedScheme() == scheme) {
                            myModel.selectScheme(newScheme, this);
                        }
                    }
                }

                for (SchemePanelConfigurable panel : myPanels) {
                    panel.applyPanel();
                    for (CodeStyleScheme scheme : replacedSchemes) {
                        panel.forgetScheme(scheme);
                    }
                }

                myModel.apply();
                EditorFactory.getInstance().refreshAllEditors();

                CodeStyleSettingsManager.getInstance(myProject).fireCodeStyleSettingsChanged(null);
            }
            finally {
                myApplyCompleted = true;
            }
        }
    }

    public @Nullable SearchableConfigurable findSubConfigurable(LocalizeValue name) {
        return findSubConfigurable(this, name);
    }

    @Deprecated
    @DeprecationInfo("Use variant with LocalizeValue")
    public @Nullable SearchableConfigurable findSubConfigurable(String name) {
        return findSubConfigurable(this, LocalizeValue.of(name));
    }

    private static SearchableConfigurable findSubConfigurable(SearchableConfigurable.Parent topConfigurable, LocalizeValue name) {
        for (Configurable configurable : topConfigurable.getConfigurables()) {
            if (configurable instanceof SearchableConfigurable searchableConfigurable) {
                if (name.equals(searchableConfigurable.getDisplayName())) {
                    return searchableConfigurable;
                }
                if (searchableConfigurable instanceof SearchableConfigurable.Parent parentConfigurable) {
                    SearchableConfigurable child = findSubConfigurable(parentConfigurable, name);
                    if (child != null) {
                        return child;
                    }
                }
            }
        }
        return null;
    }

    @RequiredUIAccess
    private boolean isSchemeModified(CodeStyleScheme scheme) {
        for (SchemePanelConfigurable panel : myPanels) {
            if (panel.isPanelModified(scheme)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected Configurable[] buildConfigurables() {
        myPanels = new ArrayList<>();

        List<Configurable> result = new ArrayList<>();

        myRootConfigurable = new GeneralConfigurable();
        myPanels.add(myRootConfigurable);

        myProject.getApplication().getExtensionPoint(CodeStyleSettingsProvider.class).forEach(provider -> {
            if (provider.hasSettingsPage()) {
                CodeStyleConfigurableWrapper wrapper = buildWrapper(provider);
                myPanels.add(wrapper);
                result.add(wrapper);
            }
        });

        // a language provider's own page, unless a CodeStyleSettingsProvider already has one for its language
        Set<Language> languagesWithPages = new HashSet<>();
        myProject.getApplication().getExtensionPoint(CodeStyleSettingsProvider.class).forEach(provider -> {
            if (provider.hasSettingsPage() && provider.getLanguage() != null) {
                languagesWithPages.add(provider.getLanguage());
            }
        });
        for (LanguageCodeStyleSettingsProvider provider : LanguageCodeStyleSettingsProvider.getSettingsPagesProviders()) {
            if (provider.hasSettingsPage() && languagesWithPages.add(provider.getLanguage())) {
                CodeStyleConfigurableWrapper wrapper = buildWrapper(provider);
                myPanels.add(wrapper);
                result.add(wrapper);
            }
        }

        for (CodeStyleDescription description : CodeStyleDescription.getAll()) {
            if (!description.getPages().isEmpty() && languagesWithPages.add(description.getLanguage())) {
                DescribedLanguageConfigurable configurable = new DescribedLanguageConfigurable(description);
                myPanels.add(configurable);
                result.add(configurable);
            }
        }

        OtherFileTypesConfigurable otherFileTypes = new OtherFileTypesConfigurable();
        myPanels.add(otherFileTypes);
        result.add(otherFileTypes);
        return result.toArray(new Configurable[result.size()]);
    }

    private CodeStyleConfigurableWrapper buildWrapper(CodeStyleSettingsBase provider) {
        return new CodeStyleConfigurableWrapper(
            provider,
            new CodeStyleSettingsPanelFactory() {
                @Override
                public NewCodeStyleSettingsPanel createPanel(CodeStyleScheme scheme) {
                    return new NewCodeStyleSettingsPanel(provider.createSettingsPage(
                        scheme.getCodeStyleSettings(),
                        ensureModel().getCloneSettings(scheme)
                    ));
                }
            }
        );
    }

    private CodeStyleSchemesModelImpl ensureModel() {
        if (myModel == null) {
            myModel = new CodeStyleSchemesModelImpl(myProject);
        }
        return myModel;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return CodeStyleLocalize.configurableSchemesDisplayName();
    }

    @Override
    @RequiredUIAccess
    public boolean isModified() {
        if (myModel != null) {
            boolean schemeListModified = myModel.isSchemeListModified() || myRootConfigurable != null && myRootConfigurable.isModified();
            if (schemeListModified) {
                myApplyCompleted = false;
                myRevertCompleted = false;
            }
            return schemeListModified;
        }

        return false;
    }

    @Override
    public String getId() {
        return CONFIGURABLE_ID;
    }

    @Override
    @RequiredUIAccess
    public Set<String> processListOptions() {
        Set<String> result = new HashSet<>();
        for (SchemePanelConfigurable panel : myPanels) {
            result.addAll(panel.processListOptions());
        }
        return result;
    }

    /**
     * A page which edits the schemes of the model.
     */
    interface SchemePanelConfigurable extends SearchableConfigurable, NoScroll, NoMargin, OptionsContainingConfigurable {
        /**
         * The page has to be shown already.
         */
        @RequiredUIAccess
        void selectTab(LocalizeValue tabName);

        @RequiredUIAccess
        default void checkPanel() throws ConfigurationException {
        }

        @RequiredUIAccess
        void resetPanel();

        @RequiredUIAccess
        void applyPanel();

        @RequiredUIAccess
        boolean isPanelModified();

        @RequiredUIAccess
        boolean isPanelModified(CodeStyleScheme scheme);

        @RequiredUIAccess
        void forgetScheme(CodeStyleScheme scheme);
    }

    /**
     * A page on the unified ui.
     */
    private abstract class PageConfigurable implements SchemePanelConfigurable {
        private boolean myInitialResetInvoked;
        private @Nullable SchemeCodeStylePanel myPanel;

        @RequiredUIAccess
        protected abstract SchemeCodeStylePanel createPanel(CodeStyleSchemesModelImpl model, Disposable uiDisposable);

        @Override
        @RequiredUIAccess
        public Component createUIComponent(Disposable uiDisposable) {
            if (myPanel == null) {
                myPanel = createPanel(ensureModel(), uiDisposable);
            }
            return myPanel.getComponent();
        }

        @Override
        @RequiredUIAccess
        public void selectTab(LocalizeValue tabName) {
            if (myPanel != null) {
                myPanel.selectTab(tabName);
            }
        }

        @Override
        @RequiredUIAccess
        public boolean isModified() {
            boolean modified = isPanelModified();
            if (modified) {
                myApplyCompleted = false;
                myRevertCompleted = false;
            }
            return modified;
        }

        @Override
        @RequiredUIAccess
        public void apply() throws ConfigurationException {
            CodeStyleSchemesConfigurable.this.apply();
        }

        @Override
        @RequiredUIAccess
        public void reset() {
            if (myInitialResetInvoked) {
                revert();
            }
            else {
                myInitialResetInvoked = true;
                resetFromChild();
            }
        }

        @Override
        @RequiredUIAccess
        public void disposeUIResources() {
            myPanel = null;
        }

        @Override
        @RequiredUIAccess
        public void resetPanel() {
            if (myPanel != null) {
                myPanel.reset();
            }
        }

        @Override
        @RequiredUIAccess
        public void checkPanel() throws ConfigurationException {
            if (myPanel != null) {
                myPanel.check();
            }
        }

        @Override
        @RequiredUIAccess
        public void applyPanel() {
            if (myPanel != null) {
                myPanel.apply();
            }
        }

        @Override
        @RequiredUIAccess
        public boolean isPanelModified() {
            return myPanel != null && myPanel.isModified();
        }

        @Override
        @RequiredUIAccess
        public boolean isPanelModified(CodeStyleScheme scheme) {
            return myPanel != null && myPanel.isModified(scheme);
        }

        @Override
        @RequiredUIAccess
        public void forgetScheme(CodeStyleScheme scheme) {
            if (myPanel != null) {
                myPanel.forgetScheme(scheme);
            }
        }
    }

    /**
     * What does not belong to a language, it is the page of the whole group.
     */
    private class GeneralConfigurable extends PageConfigurable {
        @Override
        public LocalizeValue getDisplayName() {
            return ApplicationLocalize.titleGeneral();
        }

        @Override
        public String getId() {
            return CONFIGURABLE_ID + ".general";
        }

        @Override
        @RequiredUIAccess
        protected SchemeCodeStylePanel createPanel(CodeStyleSchemesModelImpl model, Disposable uiDisposable) {
            return new GeneralCodeStylePanel(model, uiDisposable);
        }

        @Override
        public Set<String> processListOptions() {
            return Set.of(
                ApplicationLocalize.comboboxLineSeparatorForNewFiles().get(),
                ApplicationLocalize.editboxRightMarginColumns().get(),
                CodeStyleLocalize.wrappingWrapOnTyping().get(),
                ApplicationLocalize.settingsCodeStyleVisualGuides().get(),
                ApplicationLocalize.settingsCodeStyleGeneralAutodetectIndents().get(),
                ApplicationLocalize.settingsCodeStyleGeneralExcludedFiles().get(),
                ApplicationLocalize.settingsCodeStyleGeneralEnableFormatterTags().get()
            );
        }
    }

    /**
     * Stays below the languages.
     */
    private class OtherFileTypesConfigurable extends PageConfigurable implements ConfigurableWeight {
        @Override
        public LocalizeValue getDisplayName() {
            return ApplicationLocalize.codeStyleOtherFileTypes();
        }

        @Override
        public String getId() {
            return CONFIGURABLE_ID + ".other";
        }

        @Override
        public int getConfigurableWeight() {
            return -1;
        }

        @Override
        @RequiredUIAccess
        protected SchemeCodeStylePanel createPanel(CodeStyleSchemesModelImpl model, Disposable uiDisposable) {
            return new OtherFileTypesCodeStylePanel(model);
        }

        @Override
        public Set<String> processListOptions() {
            return Set.of(
                CodeStyleLocalize.checkboxIndentUseTabCharacter().get(),
                CodeStyleLocalize.checkboxIndentSmartTabs().get(),
                CodeStyleLocalize.editboxIndentTabSize().get(),
                CodeStyleLocalize.editboxIndentIndent().get()
            );
        }
    }

    /**
     * The page of a language described by its properties.
     */
    private class DescribedLanguageConfigurable extends PageConfigurable {
        private final CodeStyleDescription myDescription;

        private DescribedLanguageConfigurable(CodeStyleDescription description) {
            myDescription = description;
        }

        @Override
        public LocalizeValue getDisplayName() {
            return myDescription.getLanguage().getDisplayName();
        }

        @Override
        public String getId() {
            return CONFIGURABLE_ID + "." + myDescription.getLanguage().getID();
        }

        @Override
        @RequiredUIAccess
        protected SchemeCodeStylePanel createPanel(CodeStyleSchemesModelImpl model, Disposable uiDisposable) {
            return new LanguageCodeStylePanel(model, myDescription, uiDisposable);
        }

        @Override
        public Set<String> processListOptions() {
            Set<String> options = new HashSet<>();
            for (CodeStylePage page : myDescription.getPages()) {
                for (CodeStylePage.Section section : page.getSections()) {
                    for (CodeStylePage.Row row : section.getRows()) {
                        options.add(row.title().get());
                    }
                }
            }
            return options;
        }
    }

    private class CodeStyleConfigurableWrapper implements SchemePanelConfigurable {
        private boolean myInitialResetInvoked;
        private CodeStyleMainPanel myPanel;
        private final CodeStyleSettingsBase myProvider;
        private final CodeStyleSettingsPanelFactory myFactory;

        public CodeStyleConfigurableWrapper(CodeStyleSettingsBase provider, CodeStyleSettingsPanelFactory factory) {
            myProvider = provider;
            myFactory = factory;
            myInitialResetInvoked = false;
        }

        @Override
        @RequiredUIAccess
        public LocalizeValue getDisplayName() {
            return myProvider.getConfigurableDisplayName().orIfEmpty(() -> ensurePanel().getDisplayName());
        }

        @Override
        @RequiredUIAccess
        public String getHelpTopic() {
            return ensurePanel().getHelpTopic();
        }

        @RequiredUIAccess
        private CodeStyleMainPanel ensurePanel() {
            if (myPanel == null) {
                myPanel = new CodeStyleMainPanel(ensureModel(), myFactory);
            }
            return myPanel;
        }

        @Override
        @RequiredUIAccess
        public Component createUIComponent(Disposable uiDisposable) {
            return TargetAWT.wrap(ensurePanel());
        }

        @Override
        @RequiredUIAccess
        public boolean isModified() {
            boolean someSchemeModified = myPanel != null && myPanel.isModified();
            if (someSchemeModified) {
                myApplyCompleted = false;
                myRevertCompleted = false;
            }
            return someSchemeModified;
        }

        @Override
        @RequiredUIAccess
        public void apply() throws ConfigurationException {
            CodeStyleSchemesConfigurable.this.apply();
        }

        @Override
        @RequiredUIAccess
        public void resetPanel() {
            if (myPanel != null) {
                myPanel.reset();
            }
        }

        @Override
        public String toString() {
            return myProvider.getClass().getName();
        }

        @Override
        @RequiredUIAccess
        public void reset() {
            if (!myInitialResetInvoked) {
                try {
                    resetFromChild();
                }
                finally {
                    myInitialResetInvoked = true;
                }
            }
            else {
                revert();
            }
        }

        @Override
        @RequiredUIAccess
        public String getId() {
            return "preferences.sourceCode." + getDisplayName().getId();
        }

        @Override
        @RequiredUIAccess
        public void disposeUIResources() {
            if (myPanel != null) {
                myPanel.disposeUIResources();
                myPanel = null;
            }
        }

        @Override
        @RequiredUIAccess
        public void selectTab(LocalizeValue tabName) {
            assert myPanel != null;
            myPanel.showTabOnCurrentPanel(tabName.get());
        }

        @Override
        @RequiredUIAccess
        public boolean isPanelModified(CodeStyleScheme scheme) {
            return myPanel != null && myPanel.isModified(scheme);
        }

        @Override
        @RequiredUIAccess
        public boolean isPanelModified() {
            return myPanel != null && myPanel.isModified();
        }

        @Override
        @RequiredUIAccess
        public void forgetScheme(CodeStyleScheme scheme) {
            if (myPanel != null) {
                myPanel.forgetScheme(scheme);
            }
        }

        @Override
        @RequiredUIAccess
        public void applyPanel() {
            if (myPanel != null) {
                myPanel.apply();
            }
        }

        @Override
        @RequiredUIAccess
        public Set<String> processListOptions() {
            return ensurePanel().processListOptions();
        }
    }
}
