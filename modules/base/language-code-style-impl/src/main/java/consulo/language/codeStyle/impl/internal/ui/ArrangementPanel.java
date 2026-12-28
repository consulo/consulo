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
import consulo.language.codeStyle.arrangement.std.StdArrangementTokenType;
import consulo.language.codeStyle.arrangement.std.StdArrangementTokens;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.ui.Badge;
import consulo.ui.BadgeStyle;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Hyperlink;
import consulo.ui.Label;
import consulo.ui.Length;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.FlowLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.VerticalLayout;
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
    private static final class GroupingItem {
        private final ArrangementSettingsToken myToken;
        private final List<ArrangementSettingsToken> myOrders;
        private boolean myEnabled;
        private ArrangementSettingsToken myOrder;

        private GroupingItem(CompositeArrangementSettingsToken token) {
            myToken = token.getToken();
            myOrders = token.getChildren().stream().map(CompositeArrangementSettingsToken::getToken).toList();
            myOrder = myOrders.isEmpty() ? StdArrangementTokens.Order.KEEP : myOrders.getFirst();
        }
    }

    private static final class RuleItem {
        private StdArrangementMatchRule myRule;

        private RuleItem(StdArrangementMatchRule rule) {
            myRule = rule;
        }
    }

    private final ArrangementRules myRules;
    private final DraggableTiles<GroupingItem> myGroupingTiles;
    private final DraggableTiles<RuleItem> myRuleTiles;
    private final Component myComponent;

    @RequiredUIAccess
    public ArrangementPanel(Language language, ArrangementStandardSettingsAware settingsAware) {
        myRules = new ArrangementRules(language, settingsAware);
        myGroupingTiles = new DraggableTiles<>(Length.ofFont(18), this::createGroupingTile);
        myRuleTiles = new DraggableTiles<>(Length.ofFont(18), this::createRuleTile);

        VerticalLayout sections = VerticalLayout.create(Space.LARGE);
        if (!myRules.getGroupingTokens().isEmpty()) {
            sections.add(LabeledLayout.create(CodeStyleLocalize.arrangementSettingsSectionGroups(), myGroupingTiles.getComponent()));
        }

        HorizontalLayout links = HorizontalLayout.create(Space.LARGE);
        links.add(createLink(CodeStyleLocalize.arrangementActionRuleAdd(), PlatformIconGroup.generalAdd(), this::addRule));
        if (myRules.isSectionsSupported()) {
            links.add(createLink(CodeStyleLocalize.arrangementActionSectionAdd(), PlatformIconGroup.generalAdd(), this::addSection));
        }
        VerticalLayout rules = VerticalLayout.create(Space.MEDIUM);
        rules.add(links);
        rules.add(myRuleTiles.getComponent());
        sections.add(LabeledLayout.create(CodeStyleLocalize.arrangementSettingsSectionMatch(), rules));

        sections.paddingBuilder().allSet(Space.LARGE).apply();
        myComponent = ScrollableLayout.create(sections);
    }

    public Component getComponent() {
        return myComponent;
    }

    @RequiredUIAccess
    private static Hyperlink createLink(LocalizeValue text, Image icon, @RequiredUIAccess Runnable action) {
        Hyperlink link = Hyperlink.create(text, event -> action.run());
        link.setIcon(icon);
        return link;
    }

    @RequiredUIAccess
    private static DockLayout createTile() {
        DockLayout tile = DockLayout.create(Space.MEDIUM);
        tile.borderBuilder().allSet().apply();
        tile.paddingBuilder().allSet(Space.MEDIUM).apply();
        return tile;
    }

    @RequiredUIAccess
    private Component createGroupingTile(GroupingItem item, int index) {
        DockLayout tile = createTile();
        CheckBox checkBox = CheckBox.create(LocalizeValue.of(item.myToken.getRepresentationValue()), item.myEnabled);
        tile.top(checkBox);
        if (item.myOrders.isEmpty()) {
            checkBox.addValueListener(event -> item.myEnabled = Boolean.TRUE.equals(event.getValue()));
            return tile;
        }

        ComboBox<ArrangementSettingsToken> orderBox = createTokenBox(item.myOrders, item.myOrder);
        orderBox.setEnabled(item.myEnabled);
        orderBox.addValueListener(event -> {
            if (event.getValue() != null) {
                item.myOrder = event.getValue();
            }
        });
        checkBox.addValueListener(event -> {
            item.myEnabled = Boolean.TRUE.equals(event.getValue());
            orderBox.setEnabled(item.myEnabled);
        });
        tile.bottom(orderBox);
        return tile;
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
    private Component createRuleTile(RuleItem item, int index) {
        DockLayout tile = createTile();

        Label number = Label.create(LocalizeValue.of(String.valueOf(index + 1)));
        number.setForegroundColor(ComponentColors.DISABLED_TEXT);
        tile.left(number);

        FlowLayout badges = FlowLayout.create(Space.SMALL);
        ArrangementRules.Section section = myRules.getSection(item.myRule);
        if (section == null) {
            for (ArrangementAtomMatchCondition condition : myRules.getConditions(item.myRule)) {
                badges.add(createBadge(condition));
            }
            ArrangementSettingsToken order = item.myRule.getOrderType();
            if (order != StdArrangementTokens.Order.KEEP) {
                badges.add(createBadge(LocalizeValue.of(order.getRepresentationValue()), BadgeStyle.WARNING));
            }
        }
        else {
            badges.add(createBadge(
                section.start() ? CodeStyleLocalize.arrangementRuleSectionStart() : CodeStyleLocalize.arrangementRuleSectionEnd(),
                BadgeStyle.CONTRAST
            ));
            badges.add(Label.create(LocalizeValue.of(section.comment())));
        }
        tile.center(badges);

        HorizontalLayout actions = HorizontalLayout.create(Space.X_SMALL);
        Hyperlink edit = createLink(LocalizeValue.empty(), PlatformIconGroup.actionsEdit(), () -> edit(item));
        edit.setToolTipText(CommonLocalize.buttonEdit());
        actions.add(edit);
        Hyperlink remove = createLink(LocalizeValue.empty(), PlatformIconGroup.actionsClose(), () -> myRuleTiles.remove(item));
        remove.setToolTipText(CommonLocalize.buttonRemove());
        actions.add(remove);
        tile.right(actions);

        LocalizeValue problem = myRules.findProblem(getRules(), index);
        if (problem.isNotEmpty()) {
            tile.borderBuilder().allSet(ComponentColors.ERROR_FOREGROUND).apply();
            Label problemLabel = Label.create(problem);
            problemLabel.setForegroundColor(ComponentColors.ERROR_FOREGROUND);
            tile.bottom(problemLabel);
        }
        return tile;
    }

    @RequiredUIAccess
    private static Badge createBadge(ArrangementAtomMatchCondition condition) {
        String text = ArrangementRules.getText(condition);
        if (ArrangementRules.hasText(condition)) {
            return createBadge(LocalizeValue.of(text + " " + condition.getValue()), BadgeStyle.WARNING);
        }
        return createBadge(
            LocalizeValue.of(text),
            StdArrangementTokenType.ENTRY_TYPE.is(condition.getType()) ? BadgeStyle.SUCCESS : BadgeStyle.NEUTRAL
        );
    }

    @RequiredUIAccess
    private static Badge createBadge(LocalizeValue text, BadgeStyle style) {
        Badge badge = Badge.create(text);
        badge.addStyle(style);
        return badge;
    }

    private List<StdArrangementMatchRule> getRules() {
        return myRuleTiles.getItems().stream().map(item -> item.myRule).toList();
    }

    @RequiredUIAccess
    private void addRule() {
        ArrangementRuleDialogDescriptor descriptor =
            new ArrangementRuleDialogDescriptor(CodeStyleLocalize.arrangementRuleAddTitle(), myRules, null);
        showDialog(descriptor, () -> myRuleTiles.add(new RuleItem(descriptor.getRule())));
    }

    @RequiredUIAccess
    private void addSection() {
        ArrangementSectionDialogDescriptor descriptor = new ArrangementSectionDialogDescriptor(
            CodeStyleLocalize.arrangementSectionAddTitle(),
            new ArrangementRules.Section(true, "")
        );
        showDialog(descriptor, () -> myRuleTiles.add(new RuleItem(myRules.createSection(descriptor.getSection()))));
    }

    @RequiredUIAccess
    private void edit(RuleItem item) {
        ArrangementRules.Section section = myRules.getSection(item.myRule);
        if (section == null) {
            ArrangementRuleDialogDescriptor descriptor =
                new ArrangementRuleDialogDescriptor(CodeStyleLocalize.arrangementRuleEditTitle(), myRules, item.myRule);
            showDialog(descriptor, () -> replace(item, descriptor.getRule()));
        }
        else {
            ArrangementSectionDialogDescriptor descriptor =
                new ArrangementSectionDialogDescriptor(CodeStyleLocalize.arrangementSectionEditTitle(), section);
            showDialog(descriptor, () -> replace(item, myRules.createSection(descriptor.getSection())));
        }
    }

    @RequiredUIAccess
    private void replace(RuleItem item, StdArrangementMatchRule rule) {
        item.myRule = rule;
        myRuleTiles.update();
    }

    @RequiredUIAccess
    private void showDialog(DialogDescriptor descriptor, @RequiredUIAccess Runnable onOk) {
        Application.get().getInstance(DialogService.class).build(myComponent, descriptor).showAsync().whenComplete((value, error) -> {
            if (error == null) {
                onOk.run();
            }
        });
    }

    @RequiredUIAccess
    public void show(CommonCodeStyleSettings settings) {
        StdArrangementSettings arrangement = getSettings(settings);

        List<GroupingItem> groupings = new ArrayList<>();
        for (CompositeArrangementSettingsToken token : myRules.getGroupingTokens()) {
            groupings.add(new GroupingItem(token));
        }
        List<RuleItem> rules = new ArrayList<>();
        if (arrangement != null) {
            List<GroupingItem> enabled = new ArrayList<>();
            for (ArrangementGroupingRule rule : arrangement.getGroupings()) {
                for (GroupingItem item : groupings) {
                    if (item.myToken.equals(rule.getGroupingType())) {
                        item.myEnabled = true;
                        item.myOrder = rule.getOrderType();
                        enabled.add(item);
                    }
                }
            }
            // the first ones win, so they are shown in the order they are used
            groupings.removeAll(enabled);
            groupings.addAll(0, enabled);

            for (StdArrangementMatchRule rule : ArrangementUtil.collectMatchRules(arrangement.getSections())) {
                rules.add(new RuleItem(rule.clone()));
            }
        }
        myGroupingTiles.setItems(groupings);
        myRuleTiles.setItems(rules);
    }

    /**
     * Stores nothing when nothing was changed: the rules which are there by default are not written.
     */
    @RequiredUIAccess
    public void save(CommonCodeStyleSettings settings) {
        StdArrangementSettings stored = getSettings(settings);
        StdArrangementSettings edited = createSettings(stored);
        if (!edited.equals(stored)) {
            settings.setArrangementSettings(edited);
        }
    }

    private StdArrangementSettings createSettings(@Nullable StdArrangementSettings stored) {
        List<ArrangementGroupingRule> groupings = new ArrayList<>();
        for (GroupingItem item : myGroupingTiles.getItems()) {
            if (item.myEnabled) {
                groupings.add(new ArrangementGroupingRule(item.myToken, item.myOrder));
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
