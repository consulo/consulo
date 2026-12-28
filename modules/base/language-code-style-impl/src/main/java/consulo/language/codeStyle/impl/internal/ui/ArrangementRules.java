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

import consulo.language.Commenter;
import consulo.language.Language;
import consulo.language.codeStyle.arrangement.ArrangementUtil;
import consulo.language.codeStyle.arrangement.match.ArrangementSectionRule;
import consulo.language.codeStyle.arrangement.match.StdArrangementEntryMatcher;
import consulo.language.codeStyle.arrangement.match.StdArrangementMatchRule;
import consulo.language.codeStyle.arrangement.model.ArrangementAtomMatchCondition;
import consulo.language.codeStyle.arrangement.model.ArrangementCompositeMatchCondition;
import consulo.language.codeStyle.arrangement.model.ArrangementMatchCondition;
import consulo.language.codeStyle.arrangement.model.ArrangementMatchConditionVisitor;
import consulo.language.codeStyle.arrangement.std.ArrangementSectionRuleAwareSettings;
import consulo.language.codeStyle.arrangement.std.ArrangementSettingsToken;
import consulo.language.codeStyle.arrangement.std.ArrangementStandardSettingsAware;
import consulo.language.codeStyle.arrangement.std.CompositeArrangementSettingsToken;
import consulo.language.codeStyle.arrangement.std.InvertibleArrangementSettingsToken;
import consulo.language.codeStyle.arrangement.std.StdArrangementTokens;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.localize.LocalizeValue;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a language can say about its rules of the arrangement, for the settings.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
public final class ArrangementRules {
    /**
     * The start or the end of a section, a rule of its own in the list.
     *
     * @param comment what is written into the code
     */
    public record Section(boolean start, String comment) {
    }

    private final Language myLanguage;
    private final ArrangementStandardSettingsAware mySettingsAware;
    private final Map<ArrangementSettingsToken, Integer> myWeights = new HashMap<>();

    public ArrangementRules(Language language, ArrangementStandardSettingsAware settingsAware) {
        myLanguage = language;
        mySettingsAware = settingsAware;
        addWeights(getMatchingTokens());
    }

    private void addWeights(List<CompositeArrangementSettingsToken> tokens) {
        for (CompositeArrangementSettingsToken token : tokens) {
            myWeights.putIfAbsent(token.getToken(), myWeights.size());
            addWeights(token.getChildren());
        }
    }

    ArrangementStandardSettingsAware getSettingsAware() {
        return mySettingsAware;
    }

    List<CompositeArrangementSettingsToken> getGroupingTokens() {
        List<CompositeArrangementSettingsToken> tokens = mySettingsAware.getSupportedGroupingTokens();
        return tokens == null ? List.of() : tokens;
    }

    List<CompositeArrangementSettingsToken> getMatchingTokens() {
        List<CompositeArrangementSettingsToken> tokens = mySettingsAware.getSupportedMatchingTokens();
        return tokens == null ? List.of() : tokens;
    }

    boolean isSectionsSupported() {
        return mySettingsAware instanceof ArrangementSectionRuleAwareSettings;
    }

    /**
     * @return the conditions a rule is made of, in the order the language names them
     */
    public List<ArrangementAtomMatchCondition> getConditions(StdArrangementMatchRule rule) {
        List<ArrangementAtomMatchCondition> conditions = new ArrayList<>();
        rule.getMatcher().getCondition().invite(new ArrangementMatchConditionVisitor() {
            @Override
            public void visit(ArrangementAtomMatchCondition condition) {
                conditions.add(condition);
            }

            @Override
            public void visit(ArrangementCompositeMatchCondition condition) {
                for (ArrangementMatchCondition operand : condition.getOperands()) {
                    operand.invite(this);
                }
            }
        });
        conditions.sort(
            Comparator.<ArrangementAtomMatchCondition>comparingInt(
                condition -> myWeights.getOrDefault(condition.getType(), Integer.MAX_VALUE)
            ).thenComparing(ArrangementAtomMatchCondition::getType)
        );
        return conditions;
    }

    static boolean isInverted(ArrangementAtomMatchCondition condition) {
        return Boolean.FALSE.equals(condition.getValue());
    }

    static ArrangementAtomMatchCondition createCondition(ArrangementSettingsToken token, boolean inverted) {
        return inverted ? new ArrangementAtomMatchCondition(token, false) : new ArrangementAtomMatchCondition(token);
    }

    static String getText(ArrangementAtomMatchCondition condition) {
        ArrangementSettingsToken token = condition.getType();
        return isInverted(condition) && token instanceof InvertibleArrangementSettingsToken invertibleToken
            ? invertibleToken.getInvertedRepresentationValue()
            : token.getRepresentationValue();
    }

    /**
     * @return whether the condition has a text of the user, like the pattern of a name
     */
    static boolean hasText(ArrangementAtomMatchCondition condition) {
        return !(condition.getValue() instanceof Boolean) && !condition.getValue().equals(condition.getType());
    }

    public @Nullable Section getSection(StdArrangementMatchRule rule) {
        if (!isSectionsSupported()) {
            return null;
        }

        Boolean start = null;
        String comment = "";
        for (ArrangementAtomMatchCondition condition : getConditions(rule)) {
            ArrangementSettingsToken token = condition.getType();
            if (token.equals(StdArrangementTokens.Section.START_SECTION)) {
                start = true;
            }
            else if (token.equals(StdArrangementTokens.Section.END_SECTION)) {
                start = false;
            }
            else if (token.equals(StdArrangementTokens.Regexp.TEXT)) {
                comment = condition.getValue().toString();
            }
        }
        return start == null ? null : new Section(start, toComment(comment));
    }

    public StdArrangementMatchRule createSection(Section section) {
        ArrangementMatchCondition condition = ArrangementUtil.combine(
            new ArrangementAtomMatchCondition(
                section.start() ? StdArrangementTokens.Section.START_SECTION : StdArrangementTokens.Section.END_SECTION
            ),
            new ArrangementAtomMatchCondition(StdArrangementTokens.Regexp.TEXT, toComment(section.comment()))
        );
        return new StdArrangementMatchRule(new StdArrangementEntryMatcher(condition));
    }

    /**
     * Only a comment can be written between the entries.
     */
    private String toComment(String text) {
        Commenter commenter = Commenter.forLanguage(myLanguage);
        if (commenter == null) {
            return text;
        }

        String linePrefix = commenter.getLineCommentPrefix();
        if (!StringUtil.isEmpty(linePrefix) && text.startsWith(linePrefix)) {
            return text;
        }

        String blockPrefix = commenter.getBlockCommentPrefix();
        String blockSuffix = commenter.getBlockCommentSuffix();
        boolean hasBlocks = !StringUtil.isEmpty(blockPrefix) && !StringUtil.isEmpty(blockSuffix);
        if (hasBlocks
            && text.length() >= blockPrefix.length() + blockSuffix.length()
            && text.startsWith(blockPrefix)
            && text.endsWith(blockSuffix)) {
            return text;
        }

        if (!StringUtil.isEmpty(linePrefix)) {
            return linePrefix + text;
        }
        return hasBlocks ? blockPrefix + text + blockSuffix : text;
    }

    /**
     * The rules between the start and the end of a section belong to it, every other one stands alone.
     */
    public List<ArrangementSectionRule> toSections(List<StdArrangementMatchRule> rules) {
        List<ArrangementSectionRule> result = new ArrayList<>();
        List<StdArrangementMatchRule> buffer = new ArrayList<>();
        String startComment = null;
        for (StdArrangementMatchRule rule : rules) {
            Section section = getSection(rule);
            if (section == null) {
                if (startComment == null) {
                    result.add(ArrangementSectionRule.create(rule));
                }
                else {
                    buffer.add(rule);
                }
            }
            else if (section.start()) {
                addUnfinishedSection(result, startComment, buffer);
                startComment = section.comment();
            }
            else {
                result.add(ArrangementSectionRule.create(StringUtil.notNullize(startComment), section.comment(), List.copyOf(buffer)));
                buffer.clear();
                startComment = null;
            }
        }
        addUnfinishedSection(result, startComment, buffer);
        return result;
    }

    /**
     * A section without an end has the first rule alone.
     */
    private static void addUnfinishedSection(
        List<ArrangementSectionRule> result,
        @Nullable String startComment,
        List<StdArrangementMatchRule> buffer
    ) {
        if (startComment == null) {
            return;
        }

        if (buffer.isEmpty()) {
            result.add(ArrangementSectionRule.create(startComment, null));
            return;
        }

        result.add(ArrangementSectionRule.create(startComment, null, buffer.getFirst()));
        for (StdArrangementMatchRule rule : buffer.subList(1, buffer.size())) {
            result.add(ArrangementSectionRule.create(rule));
        }
        buffer.clear();
    }

    /**
     * @return why the rule does nothing in this list, empty when it does something
     */
    public LocalizeValue findProblem(List<StdArrangementMatchRule> rules, int index) {
        StdArrangementMatchRule rule = rules.get(index);
        Section section = getSection(rule);
        if (section == null) {
            ArrangementMatchCondition condition = rule.getMatcher().getCondition();
            for (int i = 0; i < index; i++) {
                if (rules.get(i).getMatcher().getCondition().equals(condition)) {
                    return CodeStyleLocalize.arrangementSettingsValidationDuplicateMatchingRule();
                }
            }
            return LocalizeValue.empty();
        }

        int startIndex = -1;
        Set<String> comments = new HashSet<>();
        for (int i = 0; i < index; i++) {
            Section other = getSection(rules.get(i));
            if (other != null) {
                startIndex = other.start() ? i : -1;
                comments.add(other.comment());
            }
        }
        if (!section.comment().isEmpty() && comments.contains(section.comment())) {
            return CodeStyleLocalize.arrangementSettingsValidationDuplicateSectionText();
        }
        if (!section.start()) {
            if (startIndex < 0) {
                return CodeStyleLocalize.arrangementSettingsValidationEndSectionRuleWithoutStart();
            }
            if (startIndex == index - 1) {
                return CodeStyleLocalize.arrangementSettingsValidationEmptySectionRule();
            }
        }
        return LocalizeValue.empty();
    }
}
