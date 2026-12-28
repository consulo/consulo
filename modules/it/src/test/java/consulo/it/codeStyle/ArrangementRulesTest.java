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
package consulo.it.codeStyle;

import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.language.Language;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CommonCodeStyleSettings;
import consulo.language.codeStyle.arrangement.ArrangementUtil;
import consulo.language.codeStyle.arrangement.group.ArrangementGroupingRule;
import consulo.language.codeStyle.arrangement.match.ArrangementEntryMatcher;
import consulo.language.codeStyle.arrangement.match.ArrangementSectionRule;
import consulo.language.codeStyle.arrangement.match.StdArrangementEntryMatcher;
import consulo.language.codeStyle.arrangement.match.StdArrangementMatchRule;
import consulo.language.codeStyle.arrangement.model.ArrangementAtomMatchCondition;
import consulo.language.codeStyle.arrangement.model.ArrangementMatchCondition;
import consulo.language.codeStyle.arrangement.std.ArrangementSectionRuleAwareSettings;
import consulo.language.codeStyle.arrangement.std.ArrangementSettingsToken;
import consulo.language.codeStyle.arrangement.std.ArrangementStandardSettingsAware;
import consulo.language.codeStyle.arrangement.std.CompositeArrangementSettingsToken;
import consulo.language.codeStyle.arrangement.std.StdArrangementSettings;
import consulo.language.codeStyle.arrangement.std.StdArrangementTokens;
import consulo.language.codeStyle.impl.internal.ui.ArrangementPanel;
import consulo.language.codeStyle.impl.internal.ui.ArrangementRules;
import consulo.sandboxPlugin.lang.SandLanguage;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import static consulo.language.codeStyle.arrangement.std.StdArrangementTokens.EntryType.FIELD;
import static consulo.language.codeStyle.arrangement.std.StdArrangementTokens.EntryType.METHOD;
import static consulo.language.codeStyle.arrangement.std.StdArrangementTokens.Modifier.PRIVATE;
import static consulo.language.codeStyle.arrangement.std.StdArrangementTokens.Modifier.STATIC;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author VISTALL
 * @since 2026-12-29
 */
@ExtendWith(HeadlessProjectExtension.class)
public class ArrangementRulesTest {
    private static final class SettingsAware implements ArrangementStandardSettingsAware, ArrangementSectionRuleAwareSettings {
        private final StdArrangementSettings myDefaultSettings = new StdArrangementSettings(
            List.of(new ArrangementGroupingRule(StdArrangementTokens.Grouping.OVERRIDDEN_METHODS, StdArrangementTokens.Order.KEEP)),
            List.of(ArrangementSectionRule.create(rule(FIELD, STATIC)), ArrangementSectionRule.create(rule(METHOD)))
        );

        @Override
        public StdArrangementSettings getDefaultSettings() {
            return myDefaultSettings;
        }

        @Override
        public List<CompositeArrangementSettingsToken> getSupportedGroupingTokens() {
            return List.of(
                new CompositeArrangementSettingsToken(StdArrangementTokens.Grouping.GETTERS_AND_SETTERS),
                new CompositeArrangementSettingsToken(
                    StdArrangementTokens.Grouping.OVERRIDDEN_METHODS,
                    StdArrangementTokens.Order.BY_NAME,
                    StdArrangementTokens.Order.KEEP
                )
            );
        }

        @Override
        public List<CompositeArrangementSettingsToken> getSupportedMatchingTokens() {
            return List.of(
                new CompositeArrangementSettingsToken(StdArrangementTokens.General.MODIFIER, PRIVATE, STATIC),
                new CompositeArrangementSettingsToken(StdArrangementTokens.General.TYPE, FIELD, METHOD),
                new CompositeArrangementSettingsToken(StdArrangementTokens.Regexp.NAME)
            );
        }

        @Override
        public boolean isEnabled(ArrangementSettingsToken token, @Nullable ArrangementMatchCondition current) {
            return true;
        }

        @Override
        public ArrangementEntryMatcher buildMatcher(ArrangementMatchCondition condition) {
            throw new IllegalArgumentException();
        }

        @Override
        public Collection<Set<ArrangementSettingsToken>> getMutexes() {
            return List.of(Set.of(FIELD, METHOD));
        }
    }

    private static final Language LANGUAGE = SandLanguage.INSTANCE;

    private static StdArrangementMatchRule rule(ArrangementSettingsToken... tokens) {
        return new StdArrangementMatchRule(new StdArrangementEntryMatcher(ArrangementUtil.combine(
            Arrays.stream(tokens).map(ArrangementAtomMatchCondition::new).toArray(ArrangementMatchCondition[]::new)
        )));
    }

    private final ArrangementRules myRules = new ArrangementRules(LANGUAGE, new SettingsAware());

    @Test
    public void conditionsAreShownInTheOrderOfTheLanguage() {
        assertThat(myRules.getConditions(rule(FIELD, STATIC, PRIVATE)))
            .extracting(ArrangementAtomMatchCondition::getType)
            .containsExactly(PRIVATE, STATIC, FIELD);
    }

    @Test
    public void rulesBetweenTheCommentsAreOneSection() {
        StdArrangementMatchRule start = myRules.createSection(new ArrangementRules.Section(true, "fields"));
        StdArrangementMatchRule end = myRules.createSection(new ArrangementRules.Section(false, "// end"));
        StdArrangementMatchRule field = rule(FIELD);
        StdArrangementMatchRule method = rule(METHOD);

        List<ArrangementSectionRule> sections = myRules.toSections(List.of(start, field, end, method));
        assertThat(sections).hasSize(2);
        assertThat(sections.getFirst().getStartComment()).as("only comments are written").endsWith("fields").isNotEqualTo("fields");
        assertThat(sections.getFirst().getMatchRules()).containsExactly(start, field, end);
        assertThat(sections.getLast().getMatchRules()).containsExactly(method);
        assertThat(ArrangementUtil.collectMatchRules(sections)).as("and back").containsExactly(start, field, end, method);
    }

    @Test
    public void uselessRulesAreFound() {
        StdArrangementMatchRule start = myRules.createSection(new ArrangementRules.Section(true, "a"));
        StdArrangementMatchRule end = myRules.createSection(new ArrangementRules.Section(false, "b"));
        assertThat(myRules.findProblem(List.of(rule(FIELD), rule(METHOD), rule(FIELD)), 2).isEmpty()).as("twice").isFalse();
        assertThat(myRules.findProblem(List.of(rule(FIELD), rule(METHOD)), 1).isEmpty()).isTrue();
        assertThat(myRules.findProblem(List.of(end), 0).isEmpty()).as("no start").isFalse();
        assertThat(myRules.findProblem(List.of(start, end), 1).isEmpty()).as("nothing in it").isFalse();
        assertThat(myRules.findProblem(List.of(start, rule(FIELD), end), 2).isEmpty()).isTrue();
    }

    @Test
    public void nothingIsStoredWithoutAChange(CodeInsightTestFixture fixture) {
        SettingsAware settingsAware = new SettingsAware();
        CommonCodeStyleSettings settings = new CodeStyleSettings().getCommonSettings(LANGUAGE);
        StdArrangementSettings own = new StdArrangementSettings(List.of(), List.of(ArrangementSectionRule.create(rule(METHOD))));

        fixture.getProject().getUIAccess().giveAndWait(() -> {
            ArrangementPanel panel = new ArrangementPanel(LANGUAGE, settingsAware);
            panel.show(settings);
            panel.save(settings);
            assertThat(settings.getArrangementSettings()).as("the default rules").isNull();

            settings.setArrangementSettings(own);
            panel.save(settings);
            assertThat(settings.getArrangementSettings()).as("what is shown").isEqualTo(settingsAware.getDefaultSettings());

            settings.setArrangementSettings(own);
            panel.show(settings);
            panel.save(settings);
            assertThat(settings.getArrangementSettings()).isSameAs(own);
        });
    }
}
