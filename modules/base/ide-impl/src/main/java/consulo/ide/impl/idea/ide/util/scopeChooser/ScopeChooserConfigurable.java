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
package consulo.ide.impl.idea.ide.util.scopeChooser;

import consulo.annotation.component.ExtensionImpl;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.MasterDetailsConfigurable;
import consulo.configurable.ProjectConfigurable;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.configurable.UnifiedMasterDetailsComponent;
import consulo.content.internal.scope.CustomScopesProvider;
import consulo.content.scope.NamedScope;
import consulo.content.scope.NamedScopesHolder;
import consulo.content.scope.PackageSet;
import consulo.execution.localize.ExecutionLocalize;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.packageDependency.DependencyValidationManager;
import consulo.language.editor.scope.NamedScopeManager;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.project.localize.ProjectLocalize;
import consulo.ui.InputBoxBuilder;
import consulo.ui.InputProblem;
import consulo.ui.TextItemPresentation;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.awt.MasterDetailsState;
import consulo.ui.ex.awt.MasterDetailsStateService;
import consulo.ui.ex.localize.UILocalize;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.image.Image;
import consulo.util.lang.StringUtil;
import consulo.util.xml.serializer.annotation.AbstractCollection;
import consulo.util.xml.serializer.annotation.Tag;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The scopes of a project, the ones of the user and the ones shared with the project, in one list which keeps its order.
 *
 * @author anna
 * @since 2006-07-01
 */
@ExtensionImpl
public class ScopeChooserConfigurable extends UnifiedMasterDetailsComponent
    implements SearchableConfigurable, ProjectConfigurable, Configurable.NoMargin, Configurable.NoScroll {

    public static final String SCOPE_CHOOSER_CONFIGURABLE_UI_KEY = "ScopeChooserConfigurable.UI";
    public static final String PROJECT_SCOPES = "project.scopes";

    private final Project myProject;
    private final NamedScopesHolder myLocalScopesManager;
    private final NamedScopesHolder mySharedScopesManager;

    private List<String> myStoredOrder = List.of();
    private @Nullable String myNameToSelect;

    @Inject
    public ScopeChooserConfigurable(Project project) {
        myProject = project;
        myLocalScopesManager = NamedScopeManager.getInstance(project);
        mySharedScopesManager = DependencyValidationManager.getInstance(project);
    }

    @Override
    public String getId() {
        return PROJECT_SCOPES;
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.GENERAL_GROUP;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return IdeLocalize.scopesDisplayName();
    }

    @Override
    protected LocalizeValue getEmptySelectionText() {
        return IdeLocalize.scopesSelectScopeText();
    }

    @Override
    protected String getValueText(Object value) {
        return ((ScopeDraft) value).getName();
    }

    @Override
    protected void renderValue(Object value, TextItemPresentation presentation) {
        ScopeDraft draft = (ScopeDraft) value;
        presentation.withIcon(getHolder(draft).getIcon());
        presentation.append(draft.getName());
    }

    private NamedScopesHolder getHolder(ScopeDraft draft) {
        return draft.isShared() ? mySharedScopesManager : myLocalScopesManager;
    }

    @RequiredUIAccess
    @Override
    protected MasterDetailsConfigurable<?> createConfigurable(Object value) {
        return new ScopeConfigurable(myProject, (ScopeDraft) value, this::getHolder, () -> {
            refreshValue(value);
            updateActions();
        });
    }

    private List<ScopeDraft> getDrafts() {
        List<ScopeDraft> drafts = new ArrayList<>();
        for (Object value : getChildren(null)) {
            drafts.add((ScopeDraft) value);
        }
        return drafts;
    }

    private List<String> getNames() {
        List<String> names = new ArrayList<>();
        for (ScopeDraft draft : getDrafts()) {
            names.add(draft.getName());
        }
        return names;
    }

    private @Nullable ScopeDraft getSelectedDraft() {
        return (ScopeDraft) getSelectedValue();
    }

    /**
     * The selected scope, as it is edited.
     */
    public @Nullable NamedScope getSelectedScope() {
        ScopeDraft draft = getSelectedDraft();
        return draft == null ? null : draft.toScope();
    }

    /**
     * Selects the scope, at once or when the page is loaded.
     */
    @RequiredUIAccess
    public void selectScope(String name) {
        myNameToSelect = name;
        selectScopeByName();
    }

    @RequiredUIAccess
    private void selectScopeByName() {
        String name = myNameToSelect;
        Object value = name == null || getTree() == null ? null : findValue(draft -> getValueText(draft).equals(name));
        if (value != null) {
            myNameToSelect = null;
            refreshTree(value);
        }
    }

    @RequiredUIAccess
    @Override
    protected void loadTree() {
        List<ScopeDraft> drafts = new ArrayList<>();
        collectScopes(mySharedScopesManager, true, drafts);
        collectScopes(myLocalScopesManager, false, drafts);

        List<String> order = getState().myOrder;
        drafts.sort(Comparator.comparingInt(draft -> {
            int index = order.indexOf(draft.getName());
            return index < 0 ? Integer.MAX_VALUE : index;
        }));

        for (ScopeDraft draft : drafts) {
            addValue(null, draft);
        }
        myStoredOrder = getNames();
    }

    private static void collectScopes(NamedScopesHolder holder, boolean shared, List<ScopeDraft> drafts) {
        List<NamedScope> predefinedScopes = holder.getPredefinedScopes();
        for (NamedScope scope : holder.getScopes()) {
            if (!predefinedScopes.contains(scope)) {
                drafts.add(new ScopeDraft(scope, shared));
            }
        }
    }

    private ScopeChooserConfigurableState getState() {
        MasterDetailsState state = MasterDetailsStateService.getInstance(myProject)
            .getComponentState(SCOPE_CHOOSER_CONFIGURABLE_UI_KEY, ScopeChooserConfigurableState.class);
        return state instanceof ScopeChooserConfigurableState scopesState ? scopesState : new ScopeChooserConfigurableState();
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        super.reset();
        selectScopeByName();
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        // an added, removed, moved or renamed scope is a change of the names
        if (!myStoredOrder.equals(getNames())) {
            return true;
        }
        for (ScopeDraft draft : getDrafts()) {
            if (draft.isModified()) {
                return true;
            }
        }
        return super.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        checkNames();

        super.apply();

        List<NamedScope> localScopes = new ArrayList<>();
        List<NamedScope> sharedScopes = new ArrayList<>();
        for (ScopeDraft draft : getDrafts()) {
            (draft.isShared() ? sharedScopes : localScopes).add(draft.apply());
        }
        myLocalScopesManager.setScopes(localScopes.toArray(NamedScope[]::new));
        mySharedScopesManager.setScopes(sharedScopes.toArray(NamedScope[]::new));

        myStoredOrder = getNames();
        ScopeChooserConfigurableState state = getState();
        state.myOrder = new ArrayList<>(myStoredOrder);
        MasterDetailsStateService.getInstance(myProject).setComponentState(SCOPE_CHOOSER_CONFIGURABLE_UI_KEY, state);
    }

    @RequiredUIAccess
    private void checkNames() throws ConfigurationException {
        Set<String> predefinedNames = new HashSet<>();
        myProject.getExtensionPoint(CustomScopesProvider.class)
            .forEach(provider -> provider.acceptScopes(scope -> predefinedNames.add(scope.getScopeId())));

        Set<String> names = new HashSet<>();
        for (ScopeDraft draft : getDrafts()) {
            String name = draft.getName();
            LocalizeValue error = LocalizeValue.empty();
            if (StringUtil.isEmptyOrSpaces(name)) {
                error = UILocalize.masterDetailErrEmptyName();
            }
            else if (!names.add(name)) {
                error = CommonLocalize.smthAlreadyExistErrorMessage(ProjectLocalize.renameMessagePrefixScope(), name);
            }
            else if (predefinedNames.contains(name)) {
                error = IdeLocalize.scopeNameEqualsToPredefinedError();
            }

            if (error.isNotEmpty()) {
                select(draft);
                throw new ConfigurationException(error, ProjectLocalize.renameScopeTitle());
            }
        }
    }

    @Override
    protected List<AnAction> createActions() {
        return List.of(
            new AddScopeAction(),
            new RemoveScopeAction(),
            new CopyScopeAction(),
            new SaveAsAction(),
            new MoveAction(ExecutionLocalize.moveUpActionName(), PlatformIconGroup.actionsMoveup(), -1),
            new MoveAction(ExecutionLocalize.moveDownActionName(), PlatformIconGroup.actionsMovedown(), 1)
        );
    }

    private String createUniqueName() {
        List<String> names = getNames();
        String unnamed = InspectionLocalize.inspectionProfileUnnamed().get();
        String name = unnamed;
        for (int i = 1; names.contains(name); i++) {
            name = unnamed + i;
        }
        return name;
    }

    @RequiredUIAccess
    private void addScope(String name, @Nullable PackageSet packageSet, boolean shared) {
        ScopeDraft draft = new ScopeDraft(new NamedScope(name, packageSet), shared);
        addValue(null, draft);
        refreshTree(draft);
    }

    @RequiredUIAccess
    private void createScope(LocalizeValue title, @Nullable PackageSet packageSet, boolean shared) {
        NamedScopesHolder holder = shared ? mySharedScopesManager : myLocalScopesManager;
        InputBoxBuilder.text()
            .title(title)
            .text(IdeLocalize.addScopeNameLabel())
            .value(createUniqueName())
            .validator(name -> {
                if (StringUtil.isEmptyOrSpaces(name)) {
                    return InputProblem.error(LocalizeValue.empty());
                }
                if (holder.getPredefinedScope(name.trim()) != null) {
                    return InputProblem.error(IdeLocalize.scopeNameEqualsToPredefinedError());
                }
                return null;
            })
            .showAsync(getTree())
            .whenCompleteAsync((name, error) -> {
                if (error == null && !StringUtil.isEmptyOrSpaces(name) && getTree() != null) {
                    addScope(name.trim(), packageSet, shared);
                }
            }, UIAccess.current());
    }

    private class AddScopeAction extends DumbAwareAction {
        private AddScopeAction() {
            super(IdeLocalize.addScopePopupTitle(), LocalizeValue.empty(), PlatformIconGroup.generalAdd());
            setShortcutSet(CommonShortcuts.getInsert());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            ActionGroup group = ActionGroup.newImmutableBuilder()
                .add(new CreateScopeAction(IdeLocalize.addLocalScopeActionText(), myLocalScopesManager.getIcon(), false))
                .add(new CreateScopeAction(IdeLocalize.addSharedScopeActionText(), mySharedScopesManager.getIcon(), true))
                .build();

            JBPopupFactory.getInstance().createActionGroupPopup(
                IdeLocalize.addScopePopupTitle().get(),
                group,
                e.getDataContext(),
                JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
                false
            ).showUnderneathOf(e);
        }
    }

    private class CreateScopeAction extends DumbAwareAction {
        private final boolean myShared;

        private CreateScopeAction(LocalizeValue text, Image icon, boolean shared) {
            super(text, LocalizeValue.empty(), icon);
            myShared = shared;
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            createScope(IdeLocalize.addScopeDialogTitle(), null, myShared);
        }
    }

    private class RemoveScopeAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private RemoveScopeAction() {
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

    private class CopyScopeAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private CopyScopeAction() {
            super(ExecutionLocalize.copyConfigurationActionName(), LocalizeValue.empty(), PlatformIconGroup.actionsCopy());
            setShortcutSet(CommonShortcuts.getDuplicate());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            ScopeDraft draft = getSelectedDraft();
            if (draft != null) {
                PackageSet packageSet = draft.getPackageSet();
                addScope(createUniqueName(), packageSet == null ? null : packageSet.createCopy(), draft.isShared());
            }
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(getSelectedValue() != null);
        }
    }

    private class SaveAsAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private SaveAsAction() {
            super(ExecutionLocalize.actionNameSaveAsConfiguration(), LocalizeValue.empty(), PlatformIconGroup.actionsMenu_saveall());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            ScopeDraft draft = getSelectedDraft();
            PackageSet packageSet = draft == null ? null : draft.getPackageSet();
            if (packageSet != null) {
                LocalizeValue title = draft.isShared()
                    ? IdeLocalize.scopesSaveDialogTitleShared()
                    : IdeLocalize.scopesSaveDialogTitleLocal();
                createScope(title, packageSet.createCopy(), draft.isShared());
            }
        }

        @Override
        public void update(AnActionEvent e) {
            ScopeDraft draft = getSelectedDraft();
            e.getPresentation().setEnabled(draft != null && draft.getPackageSet() != null);
        }
    }

    private class MoveAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private final int myDirection;

        private MoveAction(LocalizeValue text, Image icon, int direction) {
            super(text, LocalizeValue.empty(), icon);
            myDirection = direction;
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            moveSelected(myDirection);
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(canMoveSelected(myDirection));
        }
    }

    public static class ScopeChooserConfigurableState extends MasterDetailsState {
        @Tag("order")
        @AbstractCollection(surroundWithTag = false, elementTag = "scope", elementValueAttribute = "name")
        public List<String> myOrder = new ArrayList<>();
    }
}
