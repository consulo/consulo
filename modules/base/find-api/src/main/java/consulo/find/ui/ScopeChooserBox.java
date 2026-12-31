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
package consulo.find.ui;

import consulo.content.scope.NamedScopesHolder;
import consulo.content.scope.ScopeDescriptor;
import consulo.content.scope.SearchScope;
import consulo.dataContext.DataContext;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.find.internal.FindApiInternal;
import consulo.find.localize.FindLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A box with the search scopes, and a button to edit them.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
public final class ScopeChooserBox {
    public static final int OPT_LIBRARIES = ScopeChooserCombo.OPT_LIBRARIES;
    public static final int OPT_SEARCH_RESULTS = ScopeChooserCombo.OPT_SEARCH_RESULTS;
    public static final int OPT_FROM_SELECTION = ScopeChooserCombo.OPT_FROM_SELECTION;
    public static final int OPT_USAGE_VIEW = ScopeChooserCombo.OPT_USAGE_VIEW;
    public static final int OPT_EMPTY_SCOPES = ScopeChooserCombo.OPT_EMPTY_SCOPES;

    private final Project myProject;
    private final int myOptions;
    private final MutableFlatDataModel<ScopeDescriptor> myModel;
    private final ComboBox<ScopeDescriptor> myComboBox;
    private volatile boolean myDisposed;

    /**
     * @param options   which scopes are offered, the {@code OPT_} constants together
     * @param selection a {@link SearchScope} or the name of a scope, the first one is selected if there is no such scope
     * @param parentDisposable the box follows the changes of the scopes until it is disposed
     */
    @RequiredUIAccess
    public ScopeChooserBox(Project project, int options, @Nullable Object selection, Disposable parentDisposable) {
        myProject = project;
        myOptions = options;
        myModel = FlatDataModel.of(collectScopes());
        myComboBox = ComboBox.create(myModel);
        myComboBox.setRenderer((presentation, item) -> {
            ScopeDescriptor descriptor = item.getValue();
            if (descriptor != null) {
                presentation.withIcon(descriptor.getIcon());
                presentation.append(StringUtil.notNullize(descriptor.getDisplayName()));
            }
        });
        select(selection);

        for (NamedScopesHolder holder : NamedScopesHolder.getAllNamedScopeHolders(project)) {
            holder.addScopeListener(() -> project.getUIAccess().giveIfNeed(this::reload), parentDisposable);
        }
        Disposer.register(parentDisposable, () -> myDisposed = true);

        ActionToolbar toolbar = ActionToolbarFactory.getInstance().createActionToolbar(
            "FindUsagesScope",
            ActionGroup.newImmutableBuilder().add(new EditScopesAction()).build(),
            ActionToolbar.Style.INPLACE
        );
        toolbar.setTargetUIComponent(myComboBox);
        toolbar.updateActionsAsync();
        myComboBox.setSuffixComponent(toolbar.getUIComponent());
    }

    public ComboBox<ScopeDescriptor> getComponent() {
        return myComboBox;
    }

    public @Nullable SearchScope getSelectedScope() {
        ScopeDescriptor descriptor = myComboBox.getValue();
        return descriptor == null ? null : descriptor.getScope();
    }

    public @Nullable String getSelectedScopeName() {
        ScopeDescriptor descriptor = myComboBox.getValue();
        return descriptor == null ? null : descriptor.getDisplayName();
    }

    private List<ScopeDescriptor> collectScopes() {
        DataContext dataContext = DataContext.builder().add(Project.KEY, myProject).build();
        List<ScopeDescriptor> scopes = new ArrayList<>();
        ScopeChooserCombo.processScopes(myProject, dataContext, myOptions, descriptor -> {
            if (!ScopeChooserCombo.isSeparator(descriptor)) {
                scopes.add(descriptor);
            }
            return true;
        });
        return scopes;
    }

    /**
     * The selection stays on the scope with the same name, even when what the scope contains is another now.
     */
    @RequiredUIAccess
    private void reload() {
        if (myDisposed) {
            return;
        }
        String name = getSelectedScopeName();
        myModel.replaceAll(collectScopes());
        select(name);
    }

    @RequiredUIAccess
    private void select(@Nullable Object selection) {
        for (ScopeDescriptor descriptor : myModel) {
            boolean found = selection instanceof SearchScope scope
                ? descriptor.scopeEquals(scope)
                : Objects.equals(selection, descriptor.getDisplayName());
            if (found) {
                myComboBox.setValue(descriptor);
                return;
            }
        }
        myComboBox.selectFirst();
    }

    private final class EditScopesAction extends DumbAwareAction {
        private EditScopesAction() {
            super(FindLocalize.findScopeLabel(), LocalizeValue.empty(), PlatformIconGroup.generalEllipsis());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            myProject.getApplication().getInstance(FindApiInternal.class)
                .openScopeConfigurable(myProject, getSelectedScopeName());
        }
    }
}
