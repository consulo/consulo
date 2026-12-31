// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.language.editor.ui.scope;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.find.FindSettings;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.dialog.ModelScopeItem;
import consulo.language.editor.scope.dialog.ModelScopeItemPresenter;
import consulo.language.editor.scope.dialog.ModelScopeItemView;
import consulo.language.editor.scope.localize.AnalysisScopeLocalize;
import consulo.language.localize.LanguageLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.util.ModuleUtilCore;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.RadioUpDownListener;
import consulo.util.collection.ContainerUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Asks for the scope of an analysis. The items are collected before the dialog is created, see
 * {@link #standardItems(Project, AnalysisScope, Module, PsiElement)}, and the answer comes from {@link #showAsync(AnalysisScope, Consumer)}.
 */
public class BaseAnalysisActionDialog extends DialogDescriptor {
    private static final Logger LOG = Logger.getInstance(BaseAnalysisActionDialog.class);

    private final Project myProject;
    private final AnalysisUIOptions myOptions;
    private final boolean myRememberScope;
    private final boolean myShowInspectTestSource;
    private final LocalizeValue myScopeTitle;
    private final List<? extends ModelScopeItem> myItems;

    private List<ModelScopeItemView> myViewItems = List.of();
    private @Nullable CheckBox myInspectTestSource;
    private @Nullable CheckBox myAnalyzeInjectedCode;

    private boolean myShowInspectInjectedCode;
    private boolean myOKActionEnabled = true;

    private @Nullable AnalysisScope myDefaultScope;
    private @Nullable AnalysisScope mySelectedScope;

    public BaseAnalysisActionDialog(
        LocalizeValue title,
        LocalizeValue scopeTitle,
        Project project,
        List<? extends ModelScopeItem> items,
        AnalysisUIOptions options,
        boolean rememberScope
    ) {
        this(title, scopeTitle, project, items, options, rememberScope, ModuleUtilCore.hasTestSourceRoots(project));
    }

    public BaseAnalysisActionDialog(
        LocalizeValue title,
        LocalizeValue scopeTitle,
        Project project,
        List<? extends ModelScopeItem> items,
        AnalysisUIOptions options,
        boolean rememberScope,
        boolean showInspectTestSource
    ) {
        super(title);
        myScopeTitle = scopeTitle;
        myProject = project;
        myItems = items;
        myOptions = options;
        myRememberScope = rememberScope;
        myShowInspectTestSource = showInspectTestSource;
    }

    @RequiredReadAction
    public static List<ModelScopeItem> standardItems(
        Project project,
        AnalysisScope scope,
        @Nullable Module module,
        @Nullable PsiElement context
    ) {
        return Application.get()
            .getExtensionPoint(ModelScopeItemPresenter.class)
            .collectMapped(presenter -> presenter.tryCreate(project, scope, module, context));
    }

    /**
     * Shows the dialog and returns at once.
     *
     * @param defaultScope the scope when nothing is chosen
     * @param onChosen     gets the chosen scope, on the UI thread
     */
    @RequiredUIAccess
    public void showAsync(AnalysisScope defaultScope, @RequiredUIAccess Consumer<AnalysisScope> onChosen) {
        showAsync(defaultScope, onChosen, () -> {
        });
    }

    /**
     * @param onCancelled runs on the UI thread when the dialog is closed without a scope
     */
    @RequiredUIAccess
    public void showAsync(
        AnalysisScope defaultScope,
        @RequiredUIAccess Consumer<AnalysisScope> onChosen,
        @RequiredUIAccess Runnable onCancelled
    ) {
        myDefaultScope = defaultScope;
        Application.get()
            .getInstance(DialogService.class)
            .build(myProject, this)
            .showAsync()
            .handleAsync((value, cancelled) -> {
                if (cancelled != null) {
                    onCancelled.run();
                }
                else {
                    onChosen.accept(mySelectedScope == null ? defaultScope : mySelectedScope);
                }
                return value;
            }, myProject.getUIAccess())
            .whenComplete((value, error) -> {
                if (error != null) {
                    LOG.error(error);
                }
            });
    }

    @Override
    @RequiredUIAccess
    public Component createCenterComponent(Disposable uiDisposable) {
        myInspectTestSource = CheckBox.create(AnalysisScopeLocalize.scopeOptionIncludeTestSources());
        myInspectTestSource.setValue(myOptions.ANALYZE_TEST_SOURCES);
        myInspectTestSource.setVisible(myShowInspectTestSource);
        myAnalyzeInjectedCode = CheckBox.create(AnalysisScopeLocalize.scopeOptionAnalyzeInjectedCode());
        myAnalyzeInjectedCode.setValue(myOptions.ANALYZE_INJECTED_CODE);
        myAnalyzeInjectedCode.setVisible(myShowInspectInjectedCode);

        RadioGroup<Integer> scopeGroup = RadioGroup.create();
        myViewItems = ModelScopeItemPresenter.createOrderedViews(scopeGroup, myItems, uiDisposable);

        VerticalLayout scopeLayout = VerticalLayout.create();
        for (ModelScopeItemView viewItem : myViewItems) {
            DockLayout row = DockLayout.create();
            row.left(viewItem.button());

            Component additionalComponent = viewItem.additionalComponent();
            if (additionalComponent != null) {
                row.center(additionalComponent);
            }

            scopeLayout.add(row);
        }
        scopeLayout.add(myInspectTestSource);
        scopeLayout.add(myAnalyzeInjectedCode);

        VerticalLayout layout = VerticalLayout.create();
        layout.add(LabeledLayout.create(myScopeTitle, scopeLayout));

        extendMainLayout(layout, myProject, uiDisposable);

        preselectButton();

        RadioUpDownListener.registerListener(myViewItems.stream().map(ModelScopeItemView::button).toArray(RadioButton[]::new));

        return layout;
    }

    /**
     * Adds the settings of the action which shows the dialog, below the scopes.
     */
    @RequiredUIAccess
    protected void extendMainLayout(VerticalLayout layout, Project project, Disposable uiDisposable) {
    }

    @RequiredUIAccess
    public void setShowInspectInjectedCode(boolean showInspectInjectedCode) {
        myShowInspectInjectedCode = showInspectInjectedCode;
        if (myAnalyzeInjectedCode != null) {
            myAnalyzeInjectedCode.setVisible(showInspectInjectedCode);
        }
    }

    /**
     * Works from {@link #extendMainLayout(VerticalLayout, Project, Disposable)} on.
     */
    @RequiredUIAccess
    public void setAnalyzeInjectedCode(boolean selected) {
        if (myAnalyzeInjectedCode != null) {
            myAnalyzeInjectedCode.setValue(selected);
        }
    }

    @RequiredUIAccess
    public void setOKActionEnabled(boolean enabled) {
        myOKActionEnabled = enabled;
        updateOkButtonState();
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return myOKActionEnabled;
    }

    @RequiredUIAccess
    private void preselectButton() {
        if (myRememberScope) {
            int type = myOptions.SCOPE_TYPE;
            List<ModelScopeItemView> preselectedScopes = ContainerUtil.filter(myViewItems, x -> x.scopeId() == type);

            if (!preselectedScopes.isEmpty()) {
                LOG.assertTrue(preselectedScopes.size() == 1, "preselectedScopes.size() == 1");
                preselectedScopes.get(0).button().setValue(true);
                return;
            }
        }

        List<ModelScopeItemView> candidates = new ArrayList<>();
        for (ModelScopeItemView view : myViewItems) {
            candidates.add(view);
            if (view.scopeId() == AnalysisScope.FILE) {
                break;
            }
        }

        Collections.reverse(candidates);
        for (ModelScopeItemView x : candidates) {
            int scopeType = x.scopeId();
            // skip predefined scopes
            if (scopeType == AnalysisScope.CUSTOM || scopeType == AnalysisScope.UNCOMMITTED_FILES) {
                continue;
            }
            x.button().setValue(true);
            break;
        }
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        for (ModelScopeItemView view : myViewItems) {
            if (view.button().getValueOrError()) {
                return view.button();
            }
        }
        return null;
    }

    @Override
    @RequiredUIAccess
    public boolean canHandle(AnAction action, @Nullable DialogValue value) {
        // the components are read while they are alive
        if (action instanceof DialogOkAction && myDefaultScope != null) {
            mySelectedScope = getScope(myDefaultScope);
        }
        return true;
    }

    protected AnalysisUIOptions getOptions() {
        return myOptions;
    }

    public boolean isProjectScopeSelected() {
        return myViewItems.stream()
            .filter(x -> x.scopeId() == AnalysisScope.PROJECT)
            .findFirst().map(x -> x.button().getValueOrError()).orElse(false);
    }

    public boolean isInspectTestSources() {
        return myInspectTestSource == null ? myOptions.ANALYZE_TEST_SOURCES : myInspectTestSource.getValueOrError();
    }

    public boolean isAnalyzeInjectedCode() {
        return myAnalyzeInjectedCode == null || !myAnalyzeInjectedCode.isVisible() || myAnalyzeInjectedCode.getValueOrError();
    }

    @RequiredUIAccess
    protected AnalysisScope getScope(AnalysisScope defaultScope) {
        AnalysisScope scope = null;
        for (ModelScopeItemView x : myViewItems) {
            if (x.button().getValueOrError()) {
                int type = x.scopeId();
                scope = x.model().getScope();
                if (myRememberScope && scope != null) {
                    myOptions.SCOPE_TYPE = type;
                    if (type == AnalysisScope.CUSTOM) {
                        myOptions.CUSTOM_SCOPE_NAME = scope.toSearchScope().getDisplayName();
                    }
                }
            }
        }
        if (scope == null) {
            scope = defaultScope;
            if (myRememberScope) {
                myOptions.SCOPE_TYPE = scope.getScopeType();
            }
        }

        if (myShowInspectTestSource) {
            if (myRememberScope) {
                myOptions.ANALYZE_TEST_SOURCES = isInspectTestSources();
            }
            scope.setIncludeTestSource(isInspectTestSources());
        }

        if (myShowInspectInjectedCode) {
            boolean analyzeInjectedCode = isAnalyzeInjectedCode();
            if (myRememberScope) {
                myOptions.ANALYZE_INJECTED_CODE = analyzeInjectedCode;
            }
            scope.setAnalyzeInjectedCode(analyzeInjectedCode);
        }

        FindSettings.getInstance().setDefaultScopeName(findUsagesScopeName(scope));
        return scope;
    }

    /**
     * The name of the Find Usages scope that stands for {@code scope}. The whole project gets the name of the project scope.
     * The display name of such an analysis scope, "Project 'name'", is the name of no search scope of the platform, and
     * a scope provider can give a scope of this name for another directory.
     */
    private static String findUsagesScopeName(AnalysisScope scope) {
        return scope.getScopeType() == AnalysisScope.PROJECT
            ? LanguageLocalize.psiSearchScopeProject().get()
            : scope.getDisplayName();
    }

    @Override
    protected DialogOkAction createOkAction() {
        return new DialogOkAction(getOKButtonText());
    }

    public LocalizeValue getOKButtonText() {
        return AnalysisScopeLocalize.actionAnalyzeVerb();
    }
}
