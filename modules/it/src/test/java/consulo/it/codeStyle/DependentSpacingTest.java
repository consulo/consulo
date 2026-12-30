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

import consulo.document.util.TextRange;
import consulo.it.HeadlessApplicationExtension;
import consulo.language.codeStyle.DependentSpacingRule;
import consulo.language.codeStyle.Spacing;
import consulo.language.codeStyle.internal.DependantSpacingImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The line feeds of a dependent spacing, as long as its rule applies and as long as it does not.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class DependentSpacingTest {
    private static final TextRange RANGE = new TextRange(0, 10);

    @Test
    public void minimumIsUsedWhenRuleDoesNotApply() {
        assertThat(minLineFeeds(Spacing.createDependentLFSpacing(0, 0, 1, RANGE, true, 2, rule(applied(false), 3)))).isEqualTo(1);
        assertThat(minLineFeeds(Spacing.createDependentLFSpacing(0, 0, RANGE, true, 2, rule(applied(false), 3)))).isZero();
    }

    @Test
    public void ruleGoesFirst() {
        assertThat(minLineFeeds(Spacing.createDependentLFSpacing(0, 0, 1, RANGE, true, 2, rule(applied(true), 3)))).isEqualTo(3);
        assertThat(minLineFeeds(Spacing.createDependentLFSpacing(0, 0, 1, RANGE, true, 2, rule(applied(true), 0)))).isEqualTo(1);
    }

    /**
     * A new spacing takes its range for one without line feeds.
     */
    private static DependentSpacingRule.Trigger applied(boolean applied) {
        return applied ? DependentSpacingRule.Trigger.DOES_NOT_HAVE_LINE_FEEDS : DependentSpacingRule.Trigger.HAS_LINE_FEEDS;
    }

    private static DependentSpacingRule rule(DependentSpacingRule.Trigger trigger, int minLineFeeds) {
        return new DependentSpacingRule(trigger).registerData(DependentSpacingRule.Anchor.MIN_LINE_FEEDS, minLineFeeds);
    }

    private static int minLineFeeds(Spacing spacing) {
        return ((DependantSpacingImpl) spacing).getMinLineFeeds();
    }
}
