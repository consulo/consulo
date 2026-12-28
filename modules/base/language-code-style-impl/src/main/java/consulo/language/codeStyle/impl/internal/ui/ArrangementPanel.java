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
package consulo.language.codeStyle.impl.internal.ui;

import consulo.application.Application;
import consulo.language.Language;
import consulo.language.codeStyle.CommonCodeStyleSettings;
import consulo.language.codeStyle.arrangement.ArrangementUtil;
import consulo.language.codeStyle.arrangement.group.ArrangementGroupingRule;
import consulo.language.codeStyle.arrangement.match.ArrangementSectionRule;
import consulo.language.codeStyle.arrangement.match.StdArrangementMatchRule;
import consulo.language.codeStyle.arrangement.model.ArrangementAtomMatchCondition;
import consulo.language.codeStyle.arrangement.std.ArrangementSettingsToken;
import consulo.language.codeStyle.arrangement.std.ArrangementStandardSettingsAware;
import consulo.language.codeStyle.arrangement.std.CompositeArrangementSettingsToken;
import consulo.language.codeStyle.arrangement.std.StdArrangementExtendableSettings;
import consulo.language.codeStyle.arrangement.std.StdArrangementSettings;
import consulo.language.codeStyle.arrangement.std.StdArrangementTokens;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilder;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.style.ComponentColors;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The rules after which the members of a file are ordered: which ones stay together, and the order of the kinds.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
public final class ArrangementPanel {
    private static final int CHECK_COLUMN_WIDTH = 32;

    private static final class GroupingRow {
        private final ArrangementSettingsToken myToken;
        private final List<ArrangementSettingsToken> myOrders;
        private boolean myEnabled;
        private ArrangementSettingsToken myOrder;

        private GroupingRow(CompositeArrangementSettingsToken token) {
            myToken = token.getToken();
            myOrders = token.getChildren().stream().map(CompositeArrangementSettingsToken::getToken).toList();
            myOrder = myOrders.isEmpty() ? StdArrangementTokens.Order.KEEP : myOrders.getFirst();
        }

        private @Nullable ArrangementSettingsToken getShownOrder() {
            return myOrders.isEmpty() ? null : myOrder;
        }
    }

    /**
     * Rules can be equal, so the rows are told apart by identity.
     */
    private static final class RuleRow {
        private StdArrangementMatchRule myRule;

        private RuleRow(StdArrangementMatchRule rule) {
            myRule = rule;
        }
    }

    private final ArrangementRules myRules;

    private final MutableFlatDataModel<GroupingRow> myGroupingRows = FlatDataModel.of(List.of());
    private final Table<GroupingRow> myGroupingTable = Table.create(myGroupingRows);
    private final MutableFlatDataModel<RuleRow> myRuleRows = FlatDataModel.of(List.of());
    private final Table<RuleRow> myRuleTable = Table.create(myRuleRows);
    private final Label myProblemLabel = Label.create();
    private final Component myComponent;

    private boolean myShowing;

    @RequiredUIAccess
    public ArrangementPanel(Language language, ArrangementStandardSettingsAware settingsAware) {
        myRules = new ArrangementRules(language, settingsAware);

        Component rules = LabeledLayout.create(CodeStyleLocalize.arrangementSettingsSectionMatch(), createRules());
        if (myRules.getGroupingTokens().isEmpty()) {
            myComponent = rules;
            return;
        }

        TwoComponentSplitLayout splitLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.VERTICAL);
        splitLayout.setProportion(40);
        splitLayout.setFirstComponent(LabeledLayout.create(CodeStyleLocalize.arrangementSettingsSectionGroups(), createGroupings()));
        splitLayout.setSecondComponent(rules);
        myComponent = splitLayout;
    }

    public Component getComponent() {
        return myComponent;
    }

    @RequiredUIAccess
    private Component createGroupings() {
        myGroupingTable.setShowHeader(false);
        myGroupingTable.addColumn(LocalizeValue.empty(), row -> row.myEnabled)
            .setWidth(CHECK_COLUMN_WIDTH)
            .setResizable(false)
            .setRenderer(ComponentItemRenderer.reusable(
                () -> CheckBox.create(LocalizeValue.empty()),
                (checkBox, item) -> checkBox.setValue(Boolean.TRUE.equals(item.getValue()), false)
            ))
            .setEditor(new TableItemEditor<>() {
                @RequiredUIAccess
                @Override
                public ValueComponent<Boolean> createComponent(GroupingRow row) {
                    return CheckBox.create(LocalizeValue.empty(), row.myEnabled);
                }

                @RequiredUIAccess
                @Override
                public void commit(GroupingRow row, @Nullable Boolean value) {
                    row.myEnabled = Boolean.TRUE.equals(value);
                }
            });
        myGroupingTable.addColumn(CodeStyleLocalize.arrangementTextName(), row -> row.myToken)
            .setRenderer((presentation, item) -> append(presentation, item.getValue()));
        myGroupingTable.addColumn(CodeStyleLocalize.arrangementOrderName(), GroupingRow::getShownOrder)
            .setRenderer((presentation, item) -> append(presentation, item.getValue()))
            .setEditor(new TableItemEditor<>() {
                @RequiredUIAccess
                @Override
                public ValueComponent<ArrangementSettingsToken> createComponent(GroupingRow row) {
                    return createTokenBox(row.myOrders, row.myOrder);
                }

                @RequiredUIAccess
                @Override
                public void commit(GroupingRow row, @Nullable ArrangementSettingsToken order) {
                    if (order != null) {
                        row.myOrder = order;
                    }
                }

                @Override
                public boolean isEditable(GroupingRow row) {
                    return !row.myOrders.isEmpty();
                }
            });

        return ToolbarDecoratorBuilderFactory.getInstance()
            .create(myGroupingTable)
            .disableAction(AddAction.class)
            .disableAction(EditAction.class)
            .disableAction(RemoveAction.class)
            .build();
    }

    private static void append(TextItemPresentation presentation, @Nullable ArrangementSettingsToken token) {
        if (token != null) {
            presentation.append(token.getRepresentationValue());
        }
    }

    @RequiredUIAccess
    static ComboBox<ArrangementSettingsToken> createTokenBox(
        List<ArrangementSettingsToken> tokens,
        @Nullable ArrangementSettingsToken selected
    ) {
        ComboBox<ArrangementSettingsToken> comboBox = ComboBox.create(tokens);
        comboBox.setTextRenderer(token -> token == null ? LocalizeValue.empty() : LocalizeValue.of(token.getRepresentationValue()));
        comboBox.setValue(selected, false);
        return comboBox;
    }

    @RequiredUIAccess
    private Component createRules() {
        myRuleTable.setAllowMultipleSelect(true);
        myRuleTable.addColumn(CodeStyleLocalize.arrangementRuleColumn(), row -> row)
            .setRenderer((presentation, item) -> {
                RuleRow row = item.getValue();
                if (row != null) {
                    renderRule(presentation, row);
                }
            });
        myRuleTable.addColumn(
                CodeStyleLocalize.arrangementOrderName(),
                row -> myRules.getSection(row.myRule) == null ? row.myRule.getOrderType() : null
            )
            .setRenderer((presentation, item) -> append(presentation, item.getValue()));
        myRuleTable.addSelectListener(event -> updateProblem());
        myRuleTable.addDoubleClickListener(event -> {
            RuleRow row = event.getValue();
            if (row != null) {
                edit(row);
            }
        });
        myRuleRows.addListener(event -> updateProblem());

        ToolbarDecoratorBuilder<RuleRow> builder = ToolbarDecoratorBuilderFactory.getInstance()
            .create(myRuleTable)
            .addOrReplaceAction(new AddAction<>() {
                @RequiredUIAccess
                @Override
                protected void doAdd(AnActionEvent e) {
                    addRule();
                }
            })
            .addOrReplaceAction(new EditAction<>() {
                @RequiredUIAccess
                @Override
                protected void doEdit(RuleRow row, AnActionEvent e) {
                    edit(row);
                }
            });
        if (myRules.isSectionsSupported()) {
            builder.addExtraAction(new DumbAwareAction(
                CodeStyleLocalize.arrangementActionSectionAdd(),
                CodeStyleLocalize.arrangementActionSectionAdd(),
                PlatformIconGroup.generalSeparatorh()
            ) {
                @RequiredUIAccess
                @Override
                public void actionPerformed(AnActionEvent e) {
                    addSection();
                }
            });
        }

        myProblemLabel.setForegroundColor(ComponentColors.ERROR_FOREGROUND);
        return DockLayout.create(Space.SMALL).center(builder.build()).bottom(myProblemLabel);
    }

    private void renderRule(TextItemPresentation presentation, RuleRow row) {
        int index = myRuleRows.indexOf(row);
        boolean useless = index >= 0 && myRules.findProblem(getRules(), index).isNotEmpty();
        TextAttribute attribute = useless ? TextAttribute.ERROR : TextAttribute.REGULAR;

        ArrangementRules.Section section = myRules.getSection(row.myRule);
        if (section != null) {
            presentation.append(
                section.start() ? CodeStyleLocalize.arrangementRuleSectionStart() : CodeStyleLocalize.arrangementRuleSectionEnd(),
                TextAttribute.GRAYED
            );
            presentation.append(" " + section.comment(), attribute);
            return;
        }

        String separator = "";
        for (ArrangementAtomMatchCondition condition : myRules.getConditions(row.myRule)) {
            presentation.append(separator + ArrangementRules.getText(condition), attribute);
            if (ArrangementRules.hasText(condition)) {
                presentation.append(" " + condition.getValue(), TextAttribute.GRAYED);
            }
            separator = " ";
        }
    }

    private List<StdArrangementMatchRule> getRules() {
        List<StdArrangementMatchRule> rules = new ArrayList<>(myRuleRows.getSize());
        for (RuleRow row : myRuleRows) {
            rules.add(row.myRule);
        }
        return rules;
    }

    /**
     * Of the selected rule, or of the first one which has a problem.
     */
    @RequiredUIAccess
    private void updateProblem() {
        if (myShowing) {
            return;
        }

        List<StdArrangementMatchRule> rules = getRules();
        RuleRow selected = myRuleTable.getSelectedItem();
        int selectedIndex = selected == null ? -1 : myRuleRows.indexOf(selected);
        LocalizeValue problem = selectedIndex < 0 ? LocalizeValue.empty() : myRules.findProblem(rules, selectedIndex);
        for (int i = 0; i < rules.size() && problem.isEmpty(); i++) {
            problem = myRules.findProblem(rules, i);
        }
        myProblemLabel.setText(problem);
        myProblemLabel.setVisible(problem.isNotEmpty());
    }

    @RequiredUIAccess
    private void addRule() {
        ArrangementRuleDialogDescriptor descriptor =
            new ArrangementRuleDialogDescriptor(CodeStyleLocalize.arrangementRuleAddTitle(), myRules, null);
        showDialog(descriptor, () -> insert(descriptor.getRule()));
    }

    @RequiredUIAccess
    private void addSection() {
        ArrangementSectionDialogDescriptor descriptor = new ArrangementSectionDialogDescriptor(
            CodeStyleLocalize.arrangementSectionAddTitle(),
            new ArrangementRules.Section(true, "")
        );
        showDialog(descriptor, () -> insert(myRules.createSection(descriptor.getSection())));
    }

    @RequiredUIAccess
    private void edit(RuleRow row) {
        ArrangementRules.Section section = myRules.getSection(row.myRule);
        if (section == null) {
            ArrangementRuleDialogDescriptor descriptor =
                new ArrangementRuleDialogDescriptor(CodeStyleLocalize.arrangementRuleEditTitle(), myRules, row.myRule);
            showDialog(descriptor, () -> replace(row, descriptor.getRule()));
        }
        else {
            ArrangementSectionDialogDescriptor descriptor =
                new ArrangementSectionDialogDescriptor(CodeStyleLocalize.arrangementSectionEditTitle(), section);
            showDialog(descriptor, () -> replace(row, myRules.createSection(descriptor.getSection())));
        }
    }

    @RequiredUIAccess
    private void showDialog(DialogDescriptor descriptor, @RequiredUIAccess Runnable onOk) {
        Application.get().getInstance(DialogService.class).build(myComponent, descriptor).showAsync().whenComplete((value, error) -> {
            if (error == null) {
                onOk.run();
            }
        });
    }

    /**
     * Below the selected rule, their order matters.
     */
    @RequiredUIAccess
    private void insert(StdArrangementMatchRule rule) {
        List<RuleRow> selected = myRuleTable.getSelectedItems();
        RuleRow row = new RuleRow(rule);
        myRuleRows.add(row, selected.isEmpty() ? myRuleRows.getSize() : myRuleRows.indexOf(selected.getLast()) + 1);
        myRuleTable.selectItems(List.of(row));
        myRuleTable.scrollTo(row);
    }

    @RequiredUIAccess
    private void replace(RuleRow row, StdArrangementMatchRule rule) {
        row.myRule = rule;
        myRuleRows.update(row);
    }

    @RequiredUIAccess
    public void show(CommonCodeStyleSettings settings) {
        StdArrangementSettings arrangement = getSettings(settings);

        myShowing = true;
        try {
            List<GroupingRow> groupingRows = new ArrayList<>();
            for (CompositeArrangementSettingsToken token : myRules.getGroupingTokens()) {
                groupingRows.add(new GroupingRow(token));
            }
            if (arrangement != null) {
                List<GroupingRow> enabledRows = new ArrayList<>();
                for (ArrangementGroupingRule rule : arrangement.getGroupings()) {
                    for (GroupingRow row : groupingRows) {
                        if (row.myToken.equals(rule.getGroupingType())) {
                            row.myEnabled = true;
                            row.myOrder = rule.getOrderType();
                            enabledRows.add(row);
                        }
                    }
                }
                // the first ones win, so they are shown in the order they are used
                groupingRows.removeAll(enabledRows);
                groupingRows.addAll(0, enabledRows);
            }
            myGroupingRows.replaceAll(groupingRows);

            myRuleRows.replaceAll(
                arrangement == null
                    ? List.of()
                    : ArrangementUtil.collectMatchRules(arrangement.getSections()).stream().map(rule -> new RuleRow(rule.clone())).toList()
            );
        }
        finally {
            myShowing = false;
        }
        updateProblem();
    }

    /**
     * Stores nothing when nothing was changed: the rules which are there by default are not written.
     */
    @RequiredUIAccess
    public void save(CommonCodeStyleSettings settings) {
        myGroupingTable.stopEditing();

        StdArrangementSettings stored = getSettings(settings);
        StdArrangementSettings edited = createSettings(stored);
        if (!edited.equals(stored)) {
            settings.setArrangementSettings(edited);
        }
    }

    private StdArrangementSettings createSettings(@Nullable StdArrangementSettings stored) {
        List<ArrangementGroupingRule> groupings = new ArrayList<>();
        for (GroupingRow row : myGroupingRows) {
            if (row.myEnabled) {
                groupings.add(new ArrangementGroupingRule(row.myToken, row.myOrder));
            }
        }
        List<ArrangementSectionRule> sections = myRules.toSections(getRules());
        return stored instanceof StdArrangementExtendableSettings extendable
            ? new StdArrangementExtendableSettings(groupings, sections, extendable.getRuleAliases())
            : new StdArrangementSettings(groupings, sections);
    }

    private @Nullable StdArrangementSettings getSettings(CommonCodeStyleSettings settings) {
        return settings.getArrangementSettings() instanceof StdArrangementSettings arrangement
            ? arrangement
            : myRules.getSettingsAware().getDefaultSettings();
    }
}
