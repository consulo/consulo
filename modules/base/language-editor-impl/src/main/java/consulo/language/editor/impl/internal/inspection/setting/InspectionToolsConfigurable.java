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
package consulo.language.editor.impl.internal.inspection.setting;

import consulo.application.Application;
import consulo.codeEditor.CodeInsightColors;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.component.persist.StateJsonSerializer;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.SearchableConfigurable;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.fileChooser.FileChooser;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.language.Language;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileImpl;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionToolRegistrar;
import consulo.language.editor.impl.internal.inspection.state.InspectionProfileState;
import consulo.language.editor.impl.internal.inspection.state.InspectionScopeState;
import consulo.language.editor.impl.internal.inspection.state.InspectionToolSettingsState;
import consulo.language.editor.impl.internal.inspection.state.InspectionXml;
import consulo.language.editor.impl.internal.rawHighlight.SeverityRegistrarImpl;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.scheme.BaseInspectionProfileManager;
import consulo.language.editor.inspection.scheme.InspectionProfile;
import consulo.language.editor.inspection.scheme.InspectionProfileManager;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.inspection.scheme.ModifiableModel;
import consulo.language.editor.rawHighlight.HighlightInfoTypeImpl;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.InputBoxBuilder;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.impl.internal.scheme.SchemeBar;
import consulo.ui.layout.DockLayout;
import consulo.util.io.FileUtil;
import consulo.util.jdom.JDOMUtil;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jdom.JDOMException;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * @author Anna.Kozlova
 * @since 2006-07-31
 */
public abstract class InspectionToolsConfigurable implements SearchableConfigurable, Configurable.NoMargin, Configurable.NoScroll {
    private static final Logger LOG = Logger.getInstance(InspectionToolsConfigurable.class);

    public static final String ID = "editor.code.inspections";

    protected final Application myApplication;
    protected final InspectionProfileManager myProfileManager;
    protected final InspectionProjectProfileManager myProjectProfileManager;

    private final List<InspectionProfilePanel> myPanels = new ArrayList<>();
    private final Set<InspectionProfilePanel> myDeletedPanels = new HashSet<>();
    private final Set<Language> myFilterLanguages = new LinkedHashSet<>();

    private @Nullable Disposable myUIDisposable;
    private @Nullable SchemeBar<InspectionProfilePanel> myProfilesBar;
    private @Nullable InspectionProfilePanel mySelectedPanel;
    private @Nullable Label myDescriptionLabel;
    private @Nullable DockLayout myContent;
    private @Nullable DockLayout myRoot;

    private @Nullable InspectionProfile myPendingProfile;
    private @Nullable String myPendingTool;

    protected InspectionToolsConfigurable(
        Application application,
        InspectionProjectProfileManager projectProfileManager,
        InspectionProfileManager profileManager
    ) {
        myApplication = application;
        myProjectProfileManager = projectProfileManager;
        myProfileManager = profileManager;
    }

    protected abstract InspectionProfileImpl getCurrentProfile();

    protected abstract void applyRootProfile(String name, boolean isShared);

    protected boolean acceptTool(InspectionToolWrapper entry) {
        return true;
    }

    private Project getProject() {
        return myProjectProfileManager.getProject();
    }

    @Override
    public LocalizeValue getDisplayName() {
        return InspectionLocalize.inspectionSettingsIdeDisplayName();
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public @Nullable Runnable enableSearch(String option) {
        return () -> {
            InspectionProfilePanel panel = getSelectedPanel();
            if (panel != null) {
                panel.setFilter(option);
            }
        };
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        DockLayout root = myRoot;
        if (root != null) {
            return root;
        }

        Disposable uiDisposable = Disposable.newDisposable();
        Disposer.register(parentDisposable, uiDisposable);
        myUIDisposable = uiDisposable;

        SchemeBar<InspectionProfilePanel> profilesBar = SchemeBar.<InspectionProfilePanel>builder(
                this::getShownPanels,
                this::getSelectedPanel,
                panel -> LocalizeValue.of(panel.getCurrentProfileName()),
                this::select
            )
            .label(InspectionLocalize.inspectionSettingsProfileLabel())
            .project(InspectionProfilePanel::isProfileShared, InspectionLocalize.inspectionSettingsProfileShared())
            .copyToProject((panel, name) -> copy(panel, name, true))
            .copyToIde((panel, name) -> copy(panel, name, false))
            .duplicate(panel -> true, (panel, name) -> copy(panel, name, panel.isProfileShared()))
            .rename(panel -> !panel.getSelectedProfile().isProfileLocked(), (panel, name) -> {
                panel.setCurrentProfileName(name);
                select(panel);
            })
            .delete(this::isDeleteEnabled, this::delete)
            .otherActions(this::createOtherActions)
            .build();
        myProfilesBar = profilesBar;

        Label descriptionLabel = Label.create();
        myDescriptionLabel = descriptionLabel;

        DockLayout header = DockLayout.create(Space.MEDIUM);
        header.left(profilesBar.getComponent());
        header.center(descriptionLabel);
        header.paddingBuilder().leftSet(Space.MEDIUM).rightSet(Space.MEDIUM).topSet(Space.MEDIUM).apply();

        DockLayout content = DockLayout.create(Space.NONE);
        myContent = content;

        root = DockLayout.create(Space.NONE);
        root.top(header);
        root.center(content);
        myRoot = root;
        return root;
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component getPreferredFocusedUIComponent() {
        InspectionProfilePanel panel = getSelectedPanel();
        return panel == null ? null : panel.getPreferredFocusedComponent();
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        if (myRoot == null) {
            return false;
        }

        InspectionProfilePanel selectedPanel = getSelectedPanel();
        if (selectedPanel != null && !Comparing.equal(selectedPanel.getSelectedProfile(), getCurrentProfile())) {
            return true;
        }
        for (InspectionProfilePanel panel : myPanels) {
            if (!myDeletedPanels.contains(panel) && panel.isModified()) {
                return true;
            }
        }
        return getProfiles().size() != myPanels.size() || !myDeletedPanels.isEmpty();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        if (myRoot == null) {
            return;
        }

        // first of all: another one may have got the name of a deleted one
        for (InspectionProfilePanel panel : myDeletedPanels) {
            deleteProfile(panel.getSelectedProfile());
        }

        InspectionProfilePanel selectedPanel = getSelectedPanel();
        for (InspectionProfilePanel panel : myPanels) {
            if (!myDeletedPanels.contains(panel)) {
                panel.apply();
                if (panel == selectedPanel) {
                    applyRootProfile(panel.getCurrentProfileName(), panel.isProfileShared());
                }
            }
        }
        doReset();
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        if (myRoot == null) {
            return;
        }
        doReset();
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        disposePanels();

        Disposable uiDisposable = myUIDisposable;
        if (uiDisposable != null) {
            Disposer.dispose(uiDisposable);
        }

        myUIDisposable = null;
        myProfilesBar = null;
        mySelectedPanel = null;
        myDescriptionLabel = null;
        myContent = null;
        myRoot = null;
    }

    @RequiredUIAccess
    public void selectProfile(InspectionProfile profile) {
        InspectionProfilePanel panel = findPanel(profile);
        if (panel != null) {
            select(panel);
        }
        else {
            myPendingProfile = profile;
        }
    }

    @RequiredUIAccess
    public void selectInspectionTool(String selectedToolShortName) {
        InspectionProfilePanel panel = getSelectedPanel();
        if (panel != null) {
            panel.selectInspectionTool(selectedToolShortName);
        }
        else {
            myPendingTool = selectedToolShortName;
        }
    }

    public void setFilterLanguages(Collection<Language> languages) {
        myFilterLanguages.clear();
        myFilterLanguages.addAll(languages);
        for (InspectionProfilePanel panel : myPanels) {
            panel.getInspectionsFilter().addLanguages(myFilterLanguages);
        }
    }

    public @Nullable InspectionProfileImpl getSelectedObject() {
        InspectionProfilePanel panel = getSelectedPanel();
        return panel == null ? null : panel.getSelectedProfile();
    }

    protected void deleteProfile(InspectionProfile profile) {
        BaseInspectionProfileManager profileManager = ((InspectionProfileImpl) profile).getProfileManager();
        String name = profile.getName();
        // an imported one may have the name of another one, but is in no manager yet
        if (profileManager.getProfile(name, false) == ((InspectionProfileImpl) profile).getParentProfile()) {
            profileManager.deleteProfile(name);
        }
    }

    protected Collection<InspectionProfile> getProfiles() {
        Collection<InspectionProfile> result = new ArrayList<>();
        for (InspectionProfile profile : new TreeSet<>(myProfileManager.getProfiles())) {
            result.add((InspectionProfile) profile);
        }
        for (InspectionProfile profile : myProjectProfileManager.getProfiles()) {
            result.add((InspectionProfile) profile);
        }
        return result;
    }

    @RequiredUIAccess
    private void doReset() {
        disposePanels();

        for (InspectionProfile profile : getProfiles()) {
            InspectionProfileImpl modifiableProfile = (InspectionProfileImpl) profile.getModifiableModel();
            myPanels.add(createPanel(modifiableProfile, profile.getName()));
        }

        InspectionProfile toSelect = myPendingProfile != null ? myPendingProfile : getCurrentProfile();
        myPendingProfile = null;

        InspectionProfilePanel panel = findPanel(toSelect);
        if (panel == null && !myPanels.isEmpty()) {
            panel = myPanels.get(0);
        }

        select(panel);
    }

    @RequiredUIAccess
    private void disposePanels() {
        for (InspectionProfilePanel panel : myPanels) {
            Disposer.dispose(panel);
        }
        myPanels.clear();
        myDeletedPanels.clear();
        mySelectedPanel = null;

        DockLayout content = myContent;
        if (content != null) {
            content.removeAll();
        }
    }

    @RequiredUIAccess
    private void select(@Nullable InspectionProfilePanel panel) {
        mySelectedPanel = panel;
        if (myProfilesBar != null) {
            myProfilesBar.update();
        }
        onProfileChosen(panel);
    }

    @RequiredUIAccess
    private void onProfileChosen(@Nullable InspectionProfilePanel panel) {
        DockLayout content = myContent;
        Label descriptionLabel = myDescriptionLabel;
        if (content == null || descriptionLabel == null) {
            return;
        }

        content.removeAll();
        if (panel == null) {
            descriptionLabel.setText(LocalizeValue.empty());
            return;
        }

        content.center(panel.getComponent());
        descriptionLabel.setText(LocalizeValue.of(StringUtil.notNullize(panel.getSelectedProfile().getDescription())));

        String tool = myPendingTool;
        if (tool != null) {
            myPendingTool = null;
            panel.selectInspectionTool(tool);
        }
    }

    private InspectionProfilePanel createPanel(InspectionProfileImpl profile, String profileName) {
        InspectionProfilePanel panel = new InspectionProfilePanel(
            myApplication,
            myProjectProfileManager,
            profileName,
            profile,
            this::acceptTool
        );
        panel.getInspectionsFilter().addLanguages(myFilterLanguages);

        Disposable uiDisposable = myUIDisposable;
        if (uiDisposable != null) {
            Disposer.register(uiDisposable, panel);
        }
        return panel;
    }

    private @Nullable InspectionProfilePanel getSelectedPanel() {
        return mySelectedPanel;
    }

    private @Nullable InspectionProfilePanel findPanel(InspectionProfile profile) {
        for (InspectionProfilePanel panel : myPanels) {
            if (!myDeletedPanels.contains(panel) && Comparing.equal(panel.getSelectedProfile(), profile)) {
                return panel;
            }
        }
        return null;
    }

    @RequiredUIAccess
    private void addPanel(InspectionProfilePanel panel) {
        myPanels.add(panel);
        select(panel);
    }

    private List<InspectionProfilePanel> getShownPanels() {
        List<InspectionProfilePanel> result = new ArrayList<>(myPanels);
        result.removeAll(myDeletedPanels);
        return result;
    }

    private List<AnAction> createOtherActions(InspectionProfilePanel panel) {
        boolean hasDescription = !StringUtil.isEmpty(panel.getSelectedProfile().getDescription());
        return List.of(
            DumbAwareAction.create(
                hasDescription
                    ? InspectionLocalize.inspectionSettingsEditDescription()
                    : InspectionLocalize.inspectionSettingsAddDescription(),
                e -> editDescription(panel)
            ),
            DumbAwareAction.create(InspectionLocalize.inspectionSettingsExport(), e -> export(panel)),
            DumbAwareAction.create(InspectionLocalize.inspectionSettingsImport(), e -> doImport())
        );
    }

    @RequiredUIAccess
    private void copy(InspectionProfilePanel panel, String profileName, boolean shared) {
        InspectionProfileImpl selectedProfile = panel.getSelectedProfile();
        BaseInspectionProfileManager profileManager = selectedProfile.getProfileManager();
        InspectionProfileImpl inspectionProfile =
            new InspectionProfileImpl(profileName, InspectionToolRegistrar.fromApplication(myApplication), profileManager);
        inspectionProfile.copyFrom(selectedProfile);
        inspectionProfile.setName(profileName);
        inspectionProfile.initInspectionTools(getProject());
        inspectionProfile.setModified(true);

        InspectionProfileImpl modifiableModel = (InspectionProfileImpl) inspectionProfile.getModifiableModel();
        modifiableModel.setModified(true);
        modifiableModel.setProjectLevel(false);
        InspectionProfilePanel copyPanel = createPanel(modifiableModel, profileName);
        copyPanel.setProfileShared(shared);
        addPanel(copyPanel);
    }

    /**
     * The last profile of its kind stays, unless it is a copy which is not saved yet.
     */
    private boolean isDeleteEnabled(InspectionProfilePanel selectedPanel) {
        boolean shared = selectedPanel.isProfileShared();
        if (shared && selectedPanel.getSelectedProfile().getProfileManager() != myProjectProfileManager) {
            return true;
        }

        for (InspectionProfilePanel panel : getShownPanels()) {
            if (panel != selectedPanel && panel.isProfileShared() == shared) {
                return true;
            }
        }
        return false;
    }

    @RequiredUIAccess
    private void delete(InspectionProfilePanel panel) {
        List<InspectionProfilePanel> panels = getShownPanels();
        int index = panels.indexOf(panel);
        myDeletedPanels.add(panel);
        select(panels.get(index == 0 ? 1 : index - 1));
    }

    @RequiredUIAccess
    private void editDescription(InspectionProfilePanel panel) {
        InspectionProfileImpl profile = panel.getSelectedProfile();
        UIAccess uiAccess = UIAccess.current();
        InputBoxBuilder.text()
            .title(InspectionLocalize.inspectionSettingsDescriptionTitle())
            .text(InspectionLocalize.inspectionSettingsDescriptionText())
            .value(StringUtil.notNullize(profile.getDescription()))
            .showAsync(myRoot)
            .whenCompleteAsync((description, error) -> {
                if (description != null && !Comparing.strEqual(description, profile.getDescription())) {
                    profile.setDescription(description);
                    profile.setModified(true);
                }
                Label descriptionLabel = myDescriptionLabel;
                if (descriptionLabel != null && getSelectedPanel() == panel) {
                    descriptionLabel.setText(LocalizeValue.of(StringUtil.notNullize(profile.getDescription())));
                }
            }, uiAccess);
    }

    @RequiredUIAccess
    private void export(InspectionProfilePanel panel) {
        FileChooserDescriptor descriptor = FileChooserDescriptorFactory.createSingleFolderDescriptor()
            .withDescription(InspectionLocalize.inspectionSettingsExportDescription());

        UIAccess uiAccess = UIAccess.current();
        FileChooser.chooseFile(descriptor, getProject(), (VirtualFile) null).whenCompleteAsync((file, error) -> {
            if (file == null) {
                return;
            }

            InspectionProfileImpl profile = panel.getSelectedProfile();
            String filePath = FileUtil.toSystemDependentName(file.getPath()) + File.separator + FileUtil.sanitizeFileName(profile.getName()) + ".json";
            if (new File(filePath).isFile()) {
                MessageBoxes.okCancel()
                    .asWarning()
                    .text(InspectionLocalize.inspectionSettingsExportOverwrite(filePath))
                    .showAsync(myRoot)
                    .whenCompleteAsync((ok, e) -> {
                        if (Boolean.TRUE.equals(ok)) {
                            writeProfile(profile, filePath);
                        }
                    }, uiAccess);
            }
            else {
                writeProfile(profile, filePath);
            }
        }, uiAccess);
    }

    private void writeProfile(InspectionProfileImpl profile, String filePath) {
        try {
            StateJsonSerializer serializer = myApplication.getInstance(StateJsonSerializer.class);
            Files.write(Path.of(filePath), serializer.prettyPrint(serializer.serialize(profile.writeState())));
        }
        catch (IOException e) {
            LOG.error(e);
        }
    }

    @RequiredUIAccess
    private void doImport() {
        FileChooserDescriptor descriptor = new FileChooserDescriptor(true, false, false, false, false, false)
            .withFileFilter(file -> "json".equals(file.getExtension()) || "xml".equals(file.getExtension()))
            .withDescription(InspectionLocalize.inspectionSettingsImportDescription());

        UIAccess uiAccess = UIAccess.current();
        FileChooser.chooseFile(descriptor, getProject(), (VirtualFile) null).whenCompleteAsync((file, error) -> {
            if (file != null) {
                importProfile(file, uiAccess);
            }
        }, uiAccess);
    }

    @RequiredUIAccess
    private void importProfile(VirtualFile file, UIAccess uiAccess) {
        InspectionProfileState state;
        try {
            byte[] content = file.contentsToByteArray();
            state = "json".equals(file.getExtension())
                ? myApplication.getInstance(StateJsonSerializer.class).deserialize(InspectionProfileState.class, content)
                : InspectionXml.readProfile(JDOMUtil.load(new ByteArrayInputStream(content)));
        }
        catch (IOException | JDOMException | RuntimeException e) {
            LOG.warn(e);
            state = null;
        }
        if (state == null || state.name == null) {
            MessageBoxes.okError(InspectionLocalize.inspectionSettingsImportNotAProfile(file.getName())).showAsync(myRoot);
            return;
        }

        Set<String> levels = new LinkedHashSet<>();
        if (state.tools != null) {
            for (InspectionToolSettingsState tool : state.tools.values()) {
                levels.add(tool.level);
                if (tool.scopes != null) {
                    for (InspectionScopeState scope : tool.scopes) {
                        levels.add(scope.level);
                    }
                }
            }
        }
        levels.remove(null);
        for (Iterator<String> iterator = levels.iterator(); iterator.hasNext(); ) {
            String level = iterator.next();
            if (myProfileManager.getOwnSeverityRegistrar().getSeverity(level) != null) {
                iterator.remove();
            }
        }

        InspectionProfileState profileState = state;
        if (levels.isEmpty()) {
            readProfile(profileState, uiAccess);
            return;
        }

        MessageBoxes.yesNo()
            .asWarning()
            .text(InspectionLocalize.inspectionSettingsImportUndefinedSeverities(StringUtil.join(levels, ", ")))
            .showAsync(myRoot)
            .whenCompleteAsync((yes, error) -> {
                if (Boolean.TRUE.equals(yes)) {
                    TextAttributes textAttributes = Objects.requireNonNull(CodeInsightColors.WARNINGS_ATTRIBUTES.getDefaultAttributes());
                    for (String level : levels) {
                        HighlightInfoTypeImpl info = new HighlightInfoTypeImpl(new HighlightSeverity(level, 50), TextAttributesKey.of(level));
                        ((SeverityRegistrarImpl) myProfileManager.getOwnSeverityRegistrar()).registerSeverity(
                            new SeverityRegistrarImpl.SeverityBasedTextAttributes(textAttributes.clone(), info),
                            textAttributes.getErrorStripeColor()
                        );
                    }
                }
                readProfile(profileState, uiAccess);
            }, uiAccess);
    }

    @RequiredUIAccess
    private void readProfile(InspectionProfileState state, UIAccess uiAccess) {
        InspectionProfileImpl profile =
            new InspectionProfileImpl("TempProfile", InspectionToolRegistrar.fromApplication(myApplication), myProfileManager);
        profile.readState(state);
        profile.setProjectLevel(false);
        profile.initInspectionTools(getProject());

        if (findPanel(profile) == null) {
            addImportedProfile(profile);
            return;
        }

        MessageBoxes.okCancel()
            .asInfo()
            .text(InspectionLocalize.inspectionSettingsImportOverwrite(profile.getName()))
            .showAsync(myRoot)
            .whenCompleteAsync((ok, error) -> {
                if (Boolean.TRUE.equals(ok)) {
                    addImportedProfile(profile);
                }
            }, uiAccess);
    }

    @RequiredUIAccess
    private void addImportedProfile(InspectionProfileImpl profile) {
        ModifiableModel model = profile.getModifiableModel();
        model.setModified(true);
        addPanel(createPanel((InspectionProfileImpl) model, model.getName()));
    }
}
