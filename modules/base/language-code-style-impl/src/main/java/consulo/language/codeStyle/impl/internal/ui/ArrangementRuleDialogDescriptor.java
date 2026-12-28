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

import consulo.disposer.Disposable;
import consulo.language.codeStyle.arrangement.ArrangementUtil;
import consulo.language.codeStyle.arrangement.match.StdArrangementEntryMatcher;
import consulo.language.codeStyle.arrangement.match.StdArrangementMatchRule;
import consulo.language.codeStyle.arrangement.model.ArrangementAtomMatchCondition;
import consulo.language.codeStyle.arrangement.model.ArrangementMatchCondition;
import consulo.language.codeStyle.arrangement.std.ArrangementSettingsToken;
import consulo.language.codeStyle.arrangement.std.ArrangementStandardSettingsAware;
import consulo.language.codeStyle.arrangement.std.CompositeArrangementSettingsToken;
import consulo.language.codeStyle.arrangement.std.InvertibleArrangementSettingsToken;
import consulo.language.codeStyle.arrangement.std.StdArrangementTokenType;
import consulo.language.codeStyle.arrangement.std.StdArrangementTokenUiRole;
import consulo.language.codeStyle.arrangement.std.StdArrangementTokens;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextBox;
import consulo.ui.ValueComponent;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.style.ComponentColors;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * What an entry has to be like for a rule. The fields are made of the tokens the language supports.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
final class ArrangementRuleDialogDescriptor extends DialogDescriptor {
    private enum Match {
        ANY(CodeStyleLocalize.arrangementRuleMatchAny()),
        YES(CodeStyleLocalize.arrangementRuleMatchYes()),
        NO(CodeStyleLocalize.arrangementRuleMatchNo());

        private final LocalizeValue myText;

        Match(LocalizeValue text) {
            myText = text;
        }
    }

    /**
     * Tokens which can be combined, like modifiers. Only the ones which make sense with the others are shown.
     */
    private final class TokenTable {
        private final List<ArrangementSettingsToken> myTokens;
        private final MutableFlatDataModel<ArrangementSettingsToken> myShownTokens = FlatDataModel.of(List.of());
        private final Table<ArrangementSettingsToken> myTable = Table.create(myShownTokens);
        private Map<ArrangementSettingsToken, Match> myShownMatches = Map.of();

        @RequiredUIAccess
        private TokenTable(LocalizeValue title, List<ArrangementSettingsToken> tokens) {
            myTokens = tokens;
            myTable.addColumn(title, token -> token)
                .setRenderer((presentation, item) -> {
                    ArrangementSettingsToken token = item.getValue();
                    if (token != null) {
                        presentation.append(token.getRepresentationValue());
                    }
                });
            myTable.addColumn(CodeStyleLocalize.arrangementRuleMatchColumn(), ArrangementRuleDialogDescriptor.this::getMatch)
                .setRenderer((presentation, item) -> {
                    Match match = item.getValue();
                    if (match != null) {
                        presentation.append(match.myText);
                    }
                })
                .setEditor(new TableItemEditor<>() {
                    @RequiredUIAccess
                    @Override
                    public ValueComponent<Match> createComponent(ArrangementSettingsToken token) {
                        ComboBox<Match> comboBox = ComboBox.create(
                            token instanceof InvertibleArrangementSettingsToken ? List.of(Match.values()) : List.of(Match.ANY, Match.YES)
                        );
                        comboBox.setTextRenderer(match -> match == null ? LocalizeValue.empty() : match.myText);
                        comboBox.setValue(getMatch(token), false);
                        return comboBox;
                    }

                    @RequiredUIAccess
                    @Override
                    public void commit(ArrangementSettingsToken token, @Nullable Match match) {
                        if (match != null && match != getMatch(token)) {
                            setMatch(token, match);
                            update();
                        }
                    }
                });
        }

        @RequiredUIAccess
        private void show() {
            List<ArrangementSettingsToken> tokens = myTokens.stream().filter(ArrangementRuleDialogDescriptor.this::isEnabled).toList();
            List<ArrangementSettingsToken> shownTokens = new ArrayList<>();
            for (ArrangementSettingsToken token : myShownTokens) {
                shownTokens.add(token);
            }
            if (tokens.equals(shownTokens)) {
                // the choice of one token can take back the one of another
                tokens.stream()
                    .filter(token -> getMatch(token) != myShownMatches.getOrDefault(token, Match.ANY))
                    .forEach(myShownTokens::update);
            }
            else {
                myShownTokens.replaceAll(tokens);
            }
            myShownMatches = Map.copyOf(myMatches);
        }
    }

    /**
     * Tokens of which an entry can have only one, like its type.
     */
    private final class TokenChoice {
        private final List<ArrangementSettingsToken> myTokens;
        private final ComboBox<TokenItem> myComboBox;
        private final CheckBox myInvertedBox = CheckBox.create(CodeStyleLocalize.arrangementRuleInverted());

        @RequiredUIAccess
        private TokenChoice(List<ArrangementSettingsToken> tokens) {
            myTokens = tokens;
            List<TokenItem> items = new ArrayList<>();
            items.add(TokenItem.ANY);
            tokens.forEach(token -> items.add(new TokenItem(token)));
            myComboBox = ComboBox.create(items);
            myComboBox.setTextRenderer(item -> item == null || item.token() == null
                ? CodeStyleLocalize.arrangementRuleMatchAny()
                : LocalizeValue.of(item.token().getRepresentationValue()));

            ArrangementSettingsToken chosen = tokens.stream().filter(myMatches::containsKey).findFirst().orElse(null);
            myComboBox.setValue(chosen == null ? TokenItem.ANY : new TokenItem(chosen), false);
            myInvertedBox.setValue(chosen != null && getMatch(chosen) == Match.NO, false);
            updateInverted();
            myComboBox.addValueListener(event -> onChanged());
            myInvertedBox.addValueListener(event -> onChanged());
        }

        @RequiredUIAccess
        private void updateInverted() {
            TokenItem item = myComboBox.getValue();
            boolean invertible = item != null && item.token() instanceof InvertibleArrangementSettingsToken;
            myInvertedBox.setEnabled(invertible);
            if (!invertible) {
                myInvertedBox.setValue(false, false);
            }
        }

        @RequiredUIAccess
        private void onChanged() {
            updateInverted();
            myTokens.forEach(myMatches::remove);
            TokenItem item = myComboBox.getValue();
            if (item != null && item.token() != null) {
                setMatch(item.token(), Boolean.TRUE.equals(myInvertedBox.getValue()) ? Match.NO : Match.YES);
            }
            update();
        }
    }

    private record TokenItem(@Nullable ArrangementSettingsToken token) {
        private static final TokenItem ANY = new TokenItem(null);
    }

    private final ArrangementStandardSettingsAware mySettingsAware;
    private final List<CompositeArrangementSettingsToken> mySupportedTokens;
    private final Map<ArrangementSettingsToken, Match> myMatches = new LinkedHashMap<>();
    private final Map<ArrangementSettingsToken, String> myTexts = new LinkedHashMap<>();
    private final List<TokenTable> myTables = new ArrayList<>();
    private final Label myProblemLabel = Label.create();

    private ArrangementSettingsToken myOrder;
    private boolean myValid;

    /**
     * @param rule null for a new one
     */
    @RequiredUIAccess
    ArrangementRuleDialogDescriptor(LocalizeValue title, ArrangementRules rules, @Nullable StdArrangementMatchRule rule) {
        super(title);
        mySettingsAware = rules.getSettingsAware();
        mySupportedTokens = rules.getMatchingTokens();
        myOrder = rule == null ? StdArrangementTokens.Order.KEEP : rule.getOrderType();
        if (rule != null) {
            for (ArrangementAtomMatchCondition condition : rules.getConditions(rule)) {
                if (ArrangementRules.hasText(condition)) {
                    myTexts.put(condition.getType(), condition.getValue().toString());
                }
                else {
                    myMatches.put(condition.getType(), ArrangementRules.isInverted(condition) ? Match.NO : Match.YES);
                }
            }
        }
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(45, 36);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        FormBuilder form = FormBuilder.create();
        DockLayout layout = DockLayout.create(Space.MEDIUM);
        for (CompositeArrangementSettingsToken supported : mySupportedTokens) {
            ArrangementSettingsToken token = supported.getToken();
            LocalizeValue title = LocalizeValue.of(token.getRepresentationValue());
            if (supported.getRole() == StdArrangementTokenUiRole.TEXT_FIELD) {
                TextBox textBox = TextBox.create(myTexts.getOrDefault(token, ""));
                textBox.addValueListener(event -> {
                    myTexts.put(token, StringUtil.notNullize(textBox.getValue()));
                    // the rows are left alone, new ones would take the focus of the field
                    updateProblem();
                });
                form.addLabeled(title, textBox);
                continue;
            }

            List<ArrangementSettingsToken> children = supported.getChildren().stream()
                .flatMap(child -> ArrangementUtil.flatten(child).stream())
                .map(CompositeArrangementSettingsToken::getToken)
                .toList();
            if (children.isEmpty()) {
                continue;
            }
            if (children.stream().allMatch(StdArrangementTokenType.ORDER::is)) {
                ComboBox<ArrangementSettingsToken> orderBox = ArrangementPanel.createTokenBox(children, myOrder);
                orderBox.addValueListener(event -> {
                    if (event.getValue() != null) {
                        myOrder = event.getValue();
                    }
                });
                form.addLabeled(title, orderBox);
            }
            else if (isExclusive(children)) {
                TokenChoice choice = new TokenChoice(children);
                form.addLabeled(title, DockLayout.create(Space.MEDIUM).center(choice.myComboBox).right(choice.myInvertedBox));
            }
            else {
                TokenTable table = new TokenTable(title, children);
                myTables.add(table);
            }
        }

        layout.top(form.build());
        if (!myTables.isEmpty()) {
            // no language has more than one of them
            layout.center(ScrollableLayout.create(myTables.getFirst().myTable));
        }
        myProblemLabel.setForegroundColor(ComponentColors.ERROR_FOREGROUND);
        layout.bottom(myProblemLabel);
        update();
        return layout;
    }

    private boolean isExclusive(Collection<ArrangementSettingsToken> tokens) {
        return mySettingsAware.getMutexes().stream().anyMatch(mutex -> mutex.containsAll(tokens));
    }

    private Match getMatch(ArrangementSettingsToken token) {
        return myMatches.getOrDefault(token, Match.ANY);
    }

    private void setMatch(ArrangementSettingsToken token, Match match) {
        if (match == Match.ANY) {
            myMatches.remove(token);
            return;
        }

        myMatches.put(token, match);
        for (Set<ArrangementSettingsToken> mutex : mySettingsAware.getMutexes()) {
            if (mutex.contains(token)) {
                // nothing is public and private, but it can be neither of them
                myMatches.entrySet().removeIf(entry -> !entry.getKey().equals(token)
                    && mutex.contains(entry.getKey())
                    && (match == Match.YES || entry.getValue() == Match.YES));
            }
        }
    }

    private boolean isEnabled(ArrangementSettingsToken token) {
        return mySettingsAware.isEnabled(token, buildCondition());
    }

    private @Nullable ArrangementMatchCondition buildCondition() {
        List<ArrangementMatchCondition> conditions = new ArrayList<>();
        myMatches.forEach((token, match) -> conditions.add(ArrangementRules.createCondition(token, match == Match.NO)));
        myTexts.forEach((token, text) -> {
            if (!text.isEmpty()) {
                conditions.add(new ArrangementAtomMatchCondition(token, text));
            }
        });
        return conditions.isEmpty() ? null : ArrangementUtil.combine(conditions.toArray(ArrangementMatchCondition[]::new));
    }

    @RequiredUIAccess
    private void update() {
        // a modifier which the new type does not have
        for (ArrangementSettingsToken token : List.copyOf(myMatches.keySet())) {
            if (!isEnabled(token)) {
                myMatches.remove(token);
            }
        }
        myTables.forEach(TokenTable::show);
        updateProblem();
    }

    @RequiredUIAccess
    private void updateProblem() {
        LocalizeValue problem = LocalizeValue.empty();
        for (String text : myTexts.values()) {
            try {
                Pattern.compile(text);
            }
            catch (PatternSyntaxException e) {
                problem = CodeStyleLocalize.arrangementRuleInvalidPattern(StringUtil.notNullize(e.getDescription()));
            }
        }
        myValid = problem.isEmpty() && buildCondition() != null;
        myProblemLabel.setText(problem);
        myProblemLabel.setVisible(problem.isNotEmpty());
        updateOkButtonState();
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return myValid;
    }

    StdArrangementMatchRule getRule() {
        ArrangementMatchCondition condition = buildCondition();
        if (condition == null) {
            throw new IllegalStateException("A rule needs a condition");
        }
        return new StdArrangementMatchRule(new StdArrangementEntryMatcher(condition), myOrder);
    }
}
