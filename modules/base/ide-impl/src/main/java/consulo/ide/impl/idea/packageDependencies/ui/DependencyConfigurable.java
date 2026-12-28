/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package consulo.ide.impl.idea.packageDependencies.ui;

import consulo.configurable.Configurable;
import consulo.content.scope.NamedScope;
import consulo.content.scope.PackageSet;
import consulo.disposer.Disposable;
import consulo.ide.impl.idea.ide.util.scopeChooser.ScopeChooserConfigurable;
import consulo.ide.impl.idea.packageDependencies.DefaultScopesProvider;
import consulo.ide.setting.ShowSettingsUtil;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.packageDependency.DependencyRule;
import consulo.language.editor.packageDependency.DependencyValidationManager;
import consulo.language.editor.scope.localize.AnalysisScopeLocalize;
import consulo.language.editor.wolfAnalyzer.ProblemScopeHolder;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Hyperlink;
import consulo.ui.Space;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Which scopes must not, or alone may, be used in which others.
 */
public class DependencyConfigurable implements Configurable, Configurable.NoScroll {
    /**
     * Rules can be equal, so the rows are told apart by identity.
     */
    private static final class RuleRow {
        private final DependencyRule myRule;

        private RuleRow(DependencyRule rule) {
            myRule = rule;
        }
    }

    private final class RuleTable {
        private final boolean myDenyRules;
        private final MutableFlatDataModel<RuleRow> myRows = FlatDataModel.of(List.of());
        private final Table<RuleRow> myTable = Table.create(myRows);

        @RequiredUIAccess
        private RuleTable(boolean denyRules, LocalizeValue toScopeTitle, LocalizeValue fromScopeTitle) {
            myDenyRules = denyRules;
            myTable.setAllowMultipleSelect(true);
            addScopeColumn(toScopeTitle, DependencyRule::getToScope, DependencyRule::setToScope);
            addScopeColumn(fromScopeTitle, DependencyRule::getFromScope, DependencyRule::setFromScope);
        }

        private void addScopeColumn(
            LocalizeValue title,
            Function<DependencyRule, NamedScope> getter,
            BiConsumer<DependencyRule, NamedScope> setter
        ) {
            myTable.addColumn(title, row -> getter.apply(row.myRule))
                .setRenderer((presentation, item) -> {
                    NamedScope scope = item.getValue();
                    if (scope != null) {
                        presentation.append(scope.getPresentableName());
                    }
                })
                .setEditor(new TableItemEditor<>() {
                    @RequiredUIAccess
                    @Override
                    public ValueComponent<NamedScope> createComponent(RuleRow row) {
                        return createScopeBox(getter.apply(row.myRule));
                    }

                    @RequiredUIAccess
                    @Override
                    public void commit(RuleRow row, @Nullable NamedScope scope) {
                        if (scope != null) {
                            setter.accept(row.myRule, scope);
                        }
                    }
                });
        }

        @RequiredUIAccess
        private Component createComponent() {
            return ToolbarDecoratorBuilderFactory.getInstance()
                .create(myTable)
                .disableAction(EditAction.class)
                .addOrReplaceAction(new AddAction<>() {
                    @RequiredUIAccess
                    @Override
                    protected void doAdd(AnActionEvent e) {
                        NamedScope scope = DefaultScopesProvider.getAllScope();
                        RuleRow row = new RuleRow(new DependencyRule(scope, scope, myDenyRules));
                        myRows.add(row);
                        myTable.selectItems(List.of(row));
                    }
                })
                .build();
        }

        private List<DependencyRule> getRules() {
            List<DependencyRule> rules = new ArrayList<>(myRows.getSize());
            for (RuleRow row : myRows) {
                rules.add(row.myRule);
            }
            return rules;
        }

        @RequiredUIAccess
        private void reset(DependencyRule[] rules) {
            myRows.replaceAll(
                Arrays.stream(rules)
                    .filter(rule -> rule.isDenyRule() == myDenyRules)
                    .map(rule -> new RuleRow(rule.createCopy()))
                    .toList()
            );
        }
    }

    private final Project myProject;

    private @Nullable RuleTable myDenyTable;
    private @Nullable RuleTable myAllowTable;
    private @Nullable CheckBox mySkipImportsBox;

    public DependencyConfigurable(Project project) {
        myProject = project;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return AnalysisScopeLocalize.dependencyConfigurableDisplayName();
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable uiDisposable) {
        RuleTable denyTable = new RuleTable(
            true,
            AnalysisScopeLocalize.dependencyConfigurableDenyTableColumn1(),
            AnalysisScopeLocalize.dependencyConfigurableDenyTableColumn2()
        );
        myDenyTable = denyTable;
        RuleTable allowTable = new RuleTable(
            false,
            AnalysisScopeLocalize.dependencyConfigurableAllowTableColumn1(),
            AnalysisScopeLocalize.dependencyConfigurableAllowTableColumn2()
        );
        myAllowTable = allowTable;
        CheckBox skipImportsBox = CheckBox.create(AnalysisScopeLocalize.skipImportStatementsCheckboxTitle());
        mySkipImportsBox = skipImportsBox;

        TwoComponentSplitLayout splitLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.VERTICAL);
        splitLayout.setProportion(50);
        splitLayout.setFirstComponent(denyTable.createComponent());
        splitLayout.setSecondComponent(allowTable.createComponent());

        DockLayout layout = DockLayout.create(Space.MEDIUM);
        layout.center(splitLayout);
        layout.bottom(
            DockLayout.create(Space.MEDIUM)
                .left(skipImportsBox)
                .right(Hyperlink.create(
                    AnalysisScopeLocalize.dependencyConfigurableEditScopes(),
                    event -> ShowSettingsUtil.getInstance().editConfigurable(layout, new ScopeChooserConfigurable(myProject))
                ))
        );
        return layout;
    }

    @RequiredUIAccess
    private ComboBox<NamedScope> createScopeBox(@Nullable NamedScope selected) {
        DependencyValidationManager manager = DependencyValidationManager.getInstance(myProject);
        List<NamedScope> scopes = new ArrayList<>(List.of(manager.getScopes()));
        for (PackageSet unnamedScope : manager.getUnnamedScopes().values()) {
            scopes.add(new NamedScope.UnnamedScope(unnamedScope));
        }
        scopes.remove(myProject.getInstance(ProblemScopeHolder.class).getProblemsScope());

        ComboBox<NamedScope> comboBox = ComboBox.create(scopes);
        comboBox.setTextRenderer(scope -> scope == null ? LocalizeValue.empty() : scope.getPresentableName());
        comboBox.setValue(
            scopes.stream().filter(scope -> selected != null && scope.getName().equals(selected.getName())).findFirst().orElse(null),
            false
        );
        return comboBox;
    }

    private List<DependencyRule> getRules() {
        if (myDenyTable == null || myAllowTable == null) {
            return List.of();
        }
        List<DependencyRule> rules = new ArrayList<>(myDenyTable.getRules());
        rules.addAll(myAllowTable.getRules());
        return rules;
    }

    @RequiredUIAccess
    @Override
    public void apply() {
        if (myDenyTable == null || myAllowTable == null || mySkipImportsBox == null) {
            return;
        }
        myDenyTable.myTable.stopEditing();
        myAllowTable.myTable.stopEditing();

        DependencyValidationManager manager = DependencyValidationManager.getInstance(myProject);
        Set<String> storedScopes = Set.copyOf(manager.getUnnamedScopes().keySet());
        manager.removeAllRules();
        Set<String> usedScopes = new HashSet<>();
        for (DependencyRule rule : getRules()) {
            // the tables go on with their own rules
            manager.addRule(rule.createCopy());
            addUnnamedScope(rule.getFromScope(), usedScopes);
            addUnnamedScope(rule.getToScope(), usedScopes);
        }
        for (String text : storedScopes) {
            if (!usedScopes.contains(text)) {
                manager.getUnnamedScopes().remove(text);
            }
        }

        manager.setSkipImportStatements(mySkipImportsBox.getValueOrError());

        DaemonCodeAnalyzer.getInstance(myProject).restart();
    }

    private static void addUnnamedScope(@Nullable NamedScope scope, Set<String> texts) {
        PackageSet packageSet = scope instanceof NamedScope.UnnamedScope ? scope.getValue() : null;
        if (packageSet != null) {
            texts.add(packageSet.getText());
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        if (myDenyTable == null || myAllowTable == null || mySkipImportsBox == null) {
            return;
        }
        DependencyValidationManager manager = DependencyValidationManager.getInstance(myProject);
        DependencyRule[] rules = manager.getAllRules();
        myDenyTable.reset(rules);
        myAllowTable.reset(rules);
        mySkipImportsBox.setValue(manager.skipImportStatements());
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        if (mySkipImportsBox == null) {
            return false;
        }
        DependencyValidationManager manager = DependencyValidationManager.getInstance(myProject);
        if (manager.skipImportStatements() != mySkipImportsBox.getValueOrError()) {
            return true;
        }

        // the deny rules come first here, whatever order they are stored in
        List<DependencyRule> storedRules = new ArrayList<>();
        for (DependencyRule rule : manager.getAllRules()) {
            if (rule.isDenyRule()) {
                storedRules.add(rule);
            }
        }
        for (DependencyRule rule : manager.getAllRules()) {
            if (!rule.isDenyRule()) {
                storedRules.add(rule);
            }
        }
        return !storedRules.equals(getRules());
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myDenyTable = null;
        myAllowTable = null;
        mySkipImportsBox = null;
    }
}
