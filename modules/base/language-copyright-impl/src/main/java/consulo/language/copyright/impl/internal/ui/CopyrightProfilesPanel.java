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

import consulo.application.concurrent.ApplicationConcurrency;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.MasterDetailsConfigurable;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.UnifiedMasterDetailsComponent;
import consulo.fileChooser.FileChooser;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.language.copyright.config.CopyrightManager;
import consulo.language.copyright.config.CopyrightProfile;
import consulo.language.copyright.impl.internal.ExternalOptionHelper;
import consulo.language.copyright.localize.LanguageCopyrightLocalize;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.InputBoxBuilder;
import consulo.ui.InputProblem;
import consulo.ui.MessageBoxes;
import consulo.ui.TextItemPresentation;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

/**
 * The copyright profiles of a project. They are edited as copies, which replace the stored ones on apply.
 */
class CopyrightProfilesPanel extends UnifiedMasterDetailsComponent
    implements SearchableConfigurable, Configurable.NoScroll, Configurable.NoMargin {
    private static final Logger LOG = Logger.getInstance(CopyrightProfilesPanel.class);

    private final Project myProject;
    private final CopyrightManager myManager;

    private final Set<CopyrightProfile> myAddedProfiles = Collections.newSetFromMap(new IdentityHashMap<>());

    private boolean myLoaded;

    private @RequiredUIAccess Runnable myProfilesListener = () -> {
    };

    CopyrightProfilesPanel(Project project) {
        myProject = project;
        myManager = CopyrightManager.getInstance(project);
    }

    /**
     * Called when a profile was added, removed or renamed, before that is applied.
     */
    void setProfilesListener(@RequiredUIAccess Runnable profilesListener) {
        myProfilesListener = profilesListener;
    }

    @Override
    public String getId() {
        return "copyright.profiles";
    }

    @Override
    public LocalizeValue getDisplayName() {
        return LanguageCopyrightLocalize.configurableCopyrightprofilespanelDisplayName();
    }

    @Override
    protected LocalizeValue getEmptySelectionText() {
        return LanguageCopyrightLocalize.copyrightProfilesSelectProfile();
    }

    @Override
    protected Comparator<Object> getValueComparator() {
        return Comparator.comparing(this::getValueText, String.CASE_INSENSITIVE_ORDER);
    }

    @Override
    protected String getValueText(Object value) {
        return StringUtil.notNullize(((CopyrightProfile) value).getName());
    }

    @Override
    protected void renderValue(Object value, TextItemPresentation presentation) {
        presentation.append(getValueText(value));
    }

    @RequiredUIAccess
    @Override
    protected MasterDetailsConfigurable<?> createConfigurable(Object value) {
        return new CopyrightConfigurable(myProject, (CopyrightProfile) value, () -> {
            refreshValue(value);
            myProfilesListener.run();
        });
    }

    @RequiredUIAccess
    @Override
    protected void loadTree() {
        myAddedProfiles.clear();
        for (CopyrightProfile profile : myManager.getCopyrights()) {
            CopyrightProfile clone = new CopyrightProfile();
            clone.copyFrom(profile);
            addValue(null, clone);
        }
        myLoaded = true;
        myProfilesListener.run();
    }

    private List<CopyrightProfile> getProfiles() {
        List<CopyrightProfile> profiles = new ArrayList<>();
        for (Object value : getChildren(null)) {
            profiles.add((CopyrightProfile) value);
        }
        return profiles;
    }

    /**
     * The profiles as they are edited, or the stored ones while the page is not shown, by their names.
     */
    Map<String, CopyrightProfile> getAllProfiles() {
        List<CopyrightProfile> profiles = new ArrayList<>(myLoaded ? getProfiles() : myManager.getCopyrights());
        Collections.sort(profiles);

        Map<String, CopyrightProfile> result = new LinkedHashMap<>();
        for (CopyrightProfile profile : profiles) {
            result.put(profile.getName(), profile);
        }
        return result;
    }

    @Override
    protected boolean wasObjectStored(Object value) {
        return !myAddedProfiles.contains((CopyrightProfile) value);
    }

    @RequiredUIAccess
    @Override
    protected void onItemDeleted(Object value) {
        myAddedProfiles.remove((CopyrightProfile) value);
        myProfilesListener.run();
    }

    @Override
    protected void processRemovedItems() {
        Set<String> names = getAllProfiles().keySet();
        for (CopyrightProfile profile : List.copyOf(myManager.getCopyrights())) {
            if (!names.contains(profile.getName())) {
                myManager.removeCopyright(profile);
            }
        }
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        return !myAddedProfiles.isEmpty() || super.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        Set<String> names = new HashSet<>();
        for (CopyrightProfile profile : getProfiles()) {
            if (!names.add(profile.getName())) {
                select(profile);
                throw new ConfigurationException(
                    LanguageCopyrightLocalize.dialogMessageDuplicateCopyrightProfileName(profile.getName())
                );
            }
        }

        super.apply();

        for (CopyrightProfile profile : myAddedProfiles) {
            myManager.addCopyright(profile);
        }
        myAddedProfiles.clear();
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        super.disposeUIResources();
        myAddedProfiles.clear();
        myLoaded = false;
    }

    @Override
    protected List<AnAction> createActions() {
        return List.of(new AddProfileAction(), new RemoveProfileAction(), new CopyProfileAction(), new ImportProfileAction());
    }

    @RequiredUIAccess
    private void addProfile(CopyrightProfile profile) {
        myAddedProfiles.add(profile);
        addValue(null, profile);
        refreshTree(profile);
        myProfilesListener.run();
    }

    @RequiredUIAccess
    private void askForProfileName(LocalizeValue title, String initialName, @RequiredUIAccess Consumer<String> consumer) {
        InputBoxBuilder.text()
            .title(title)
            .text(LanguageCopyrightLocalize.dialogMessageNewCopyrightProfileName())
            .value(initialName)
            .validator(name -> {
                if (StringUtil.isEmptyOrSpaces(name)) {
                    return InputProblem.error(LocalizeValue.empty());
                }
                if (getAllProfiles().containsKey(name.trim())) {
                    return InputProblem.error(LanguageCopyrightLocalize.dialogMessageDuplicateCopyrightProfileName(name.trim()));
                }
                return null;
            })
            .showAsync(getTree())
            .whenCompleteAsync((name, error) -> {
                if (error == null && !StringUtil.isEmptyOrSpaces(name) && getTree() != null) {
                    consumer.accept(name.trim());
                }
            }, UIAccess.current());
    }

    private class AddProfileAction extends DumbAwareAction {
        private AddProfileAction() {
            super(LanguageCopyrightLocalize.copyrightProfilesAddProfile(), LocalizeValue.empty(), PlatformIconGroup.generalAdd());
            setShortcutSet(CommonShortcuts.getInsert());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            askForProfileName(
                LanguageCopyrightLocalize.createCopyrightProfile(),
                "",
                name -> addProfile(new CopyrightProfile(name))
            );
        }
    }

    private class RemoveProfileAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private RemoveProfileAction() {
            super(CommonLocalize.buttonDelete(), LocalizeValue.empty(), PlatformIconGroup.generalRemove());
            setShortcutSet(CommonShortcuts.getDelete());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            removeSelected();
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(getSelectedValue() != null);
        }
    }

    private class CopyProfileAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private CopyProfileAction() {
            super(
                LanguageCopyrightLocalize.actionDumbawareCopyrightprofilespanelTextCopy(),
                LocalizeValue.empty(),
                PlatformIconGroup.actionsCopy()
            );
            setShortcutSet(CommonShortcuts.getDuplicate());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            if (!(getSelectedValue() instanceof CopyrightProfile selected)) {
                return;
            }

            askForProfileName(LanguageCopyrightLocalize.copyCopyrightProfile(), "", name -> {
                CopyrightProfile clone = new CopyrightProfile();
                clone.copyFrom(selected);
                clone.setName(name);
                addProfile(clone);
            });
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(getSelectedValue() != null);
        }
    }

    private class ImportProfileAction extends DumbAwareAction {
        private ImportProfileAction() {
            super(
                LanguageCopyrightLocalize.actionDumbawareCopyrightprofilespanelTextImport(),
                LocalizeValue.empty(),
                PlatformIconGroup.actionsImport()
            );
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            FileChooserDescriptor descriptor = FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                .withExtensionFilter(LanguageCopyrightLocalize.copyrightFileChooserLabel(), "xml", "iml")
                .withTitle(LanguageCopyrightLocalize.copyrightFileChooserTitle());

            UIAccess uiAccess = UIAccess.current();
            FileChooser.chooseFile(descriptor, myProject, null).whenCompleteAsync((file, error) -> {
                if (file != null) {
                    load(file, e, uiAccess);
                }
            }, uiAccess);
        }

        @RequiredUIAccess
        private void load(VirtualFile virtualFile, AnActionEvent e, UIAccess uiAccess) {
            File file = VirtualFileUtil.virtualToIoFile(virtualFile);
            CompletableFuture
                .supplyAsync(() -> {
                    try {
                        return ExternalOptionHelper.loadOptions(file);
                    }
                    catch (Exception ex) {
                        throw new CompletionException(ex);
                    }
                }, myProject.getApplication().getInstance(ApplicationConcurrency.class).executor())
                .whenCompleteAsync((profiles, error) -> {
                    if (getTree() == null) {
                        return;
                    }
                    if (error != null) {
                        LOG.info(error);
                        Throwable cause = error.getCause() == null ? error : error.getCause();
                        MessageBoxes.okError(LocalizeValue.of(StringUtil.notNullize(cause.getMessage())))
                            .title(LanguageCopyrightLocalize.dialogTitleImportFailure())
                            .showAsync(getTree());
                    }
                    else {
                        importProfiles(profiles, e);
                    }
                }, uiAccess);
        }

        @RequiredUIAccess
        private void importProfiles(List<CopyrightProfile> profiles, AnActionEvent e) {
            if (profiles.isEmpty()) {
                MessageBoxes.okWarning(LanguageCopyrightLocalize.dialogMessageTheSelectedFileCopyrightSettings())
                    .title(LanguageCopyrightLocalize.dialogTitleImportFailure())
                    .showAsync(getTree());
                return;
            }

            if (profiles.size() == 1) {
                importProfile(profiles.getFirst());
                return;
            }

            ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
            for (CopyrightProfile profile : profiles) {
                group.add(new DumbAwareAction(LocalizeValue.of(StringUtil.notNullize(profile.getName()))) {
                    @RequiredUIAccess
                    @Override
                    public void actionPerformed(AnActionEvent event) {
                        importProfile(profile);
                    }
                });
            }
            JBPopupFactory.getInstance().createActionGroupPopup(
                LanguageCopyrightLocalize.popupTitleChooseProfileToImport().get(),
                group.build(),
                e.getDataContext(),
                JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
                false
            ).showUnderneathOf(e);
        }

        @RequiredUIAccess
        private void importProfile(CopyrightProfile profile) {
            askForProfileName(LanguageCopyrightLocalize.importCopyrightProfile(), StringUtil.notNullize(profile.getName()), name -> {
                profile.setName(name);
                addProfile(profile);
            });
        }
    }
}
