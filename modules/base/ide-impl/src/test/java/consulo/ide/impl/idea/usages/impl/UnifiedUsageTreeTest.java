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
package consulo.ide.impl.idea.usages.impl;

import consulo.application.dumb.DumbAware;
import consulo.colorScheme.TextAttributes;
import consulo.fileEditor.FileEditorLocation;
import consulo.navigation.NavigateOptions;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.ui.image.Image;
import consulo.usage.MergeableUsage;
import consulo.usage.TextChunk;
import consulo.usage.Usage;
import consulo.usage.UsageGroup;
import consulo.usage.UsageGroupBase;
import consulo.usage.UsagePresentation;
import consulo.usage.UsageTarget;
import consulo.usage.UsageView;
import consulo.usage.rule.UsageFilteringRule;
import consulo.usage.rule.UsageGroupingRule;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author VISTALL
 * @since 2026-12-30
 */
public class UnifiedUsageTreeTest {
    private static final UsageGroupingRule BY_FILE = new TestRule(true);
    private static final UsageGroupingRule BY_METHOD = new TestRule(false);

    @Test
    public void usagesAreGroupedByTheRulesInTheirOrder() {
        UnifiedUsageTree tree = tree(rules(false, BY_FILE, BY_METHOD));
        append(tree, usage("b", "two", 7), usage("a", "one", 5), usage("b", "one", 3), usage("b", "one", 1));

        assertThat(dump(tree)).containsExactly("a 1", " one 1", "  5", "b 3", " one 2", "  1", "  3", " two 1", "  7");
    }

    @Test
    public void groupIsExcludedWhenAllOfItIs() {
        UnifiedUsageTree tree = tree(rules(false, BY_FILE));
        TestUsage first = usage("a", "one", 1);
        TestUsage second = usage("a", "one", 2);
        append(tree, first, second);
        UnifiedUsageNode group = tree.getChildren(null).get(0);

        assertThat(tree.setExcluded(List.of(first), true)).containsExactly(first);
        assertThat(tree.isExcluded(group)).isFalse();

        assertThat(tree.setExcluded(List.of(first, second), true)).containsExactly(second);
        assertThat(tree.isExcluded(group)).isTrue();
        assertThat(tree.getExcludedUsages()).containsExactlyInAnyOrder(first, second);

        tree.setExcluded(List.of(first), false);
        assertThat(tree.isExcluded(group)).isFalse();
    }

    @Test
    public void usagesOfOneLineAreMergedAndExcludedTogether() {
        UnifiedUsageTree tree = tree(rules(true, BY_FILE));
        TestUsage first = usage("a", "one", 1);
        TestUsage sameLine = usage("a", "one", 1);
        append(tree, first, sameLine, usage("a", "one", 2));

        assertThat(dump(tree)).containsExactly("a 2", " 1", " 2");
        assertThat(tree.getUsageCount()).isEqualTo(3);

        tree.setExcluded(List.of(first), true);
        assertThat(tree.getExcludedUsages()).containsExactlyInAnyOrder(first, sameLine);

        tree.remove(List.of(first));
        assertThat(dump(tree)).containsExactly("a 1", " 2");
        assertThat(tree.getUsageCount()).isEqualTo(1);
    }

    @Test
    public void emptyGroupsAreRemoved() {
        UnifiedUsageTree tree = tree(rules(false, BY_FILE, BY_METHOD));
        TestUsage usage = usage("a", "one", 1);
        append(tree, usage, usage("a", "two", 2));

        tree.remove(List.of(usage));
        assertThat(dump(tree)).containsExactly("a 1", " two 1", "  2");

        // the group is made again
        append(tree, usage);
        assertThat(dump(tree)).containsExactly("a 2", " one 1", "  1", " two 1", "  2");
    }

    @Test
    public void occurrencesSkipWhatIsExcluded() {
        UnifiedUsageTree tree = tree(rules(false, BY_FILE));
        TestUsage first = usage("a", "one", 1);
        TestUsage second = usage("a", "one", 2);
        TestUsage third = usage("b", "one", 3);
        append(tree, first, second, third);
        tree.setExcluded(List.of(second), true);

        assertThat(occurrence(tree, null, true)).isEqualTo("1 of 2: 1");
        assertThat(occurrence(tree, null, false)).isNull();
        assertThat(occurrence(tree, tree.findLeaf(first), true)).isEqualTo("2 of 2: 3");
        assertThat(occurrence(tree, tree.findLeaf(second), true)).isEqualTo("2 of 2: 3");
        assertThat(occurrence(tree, tree.findLeaf(second), false)).isEqualTo("1 of 2: 1");
        assertThat(occurrence(tree, tree.findLeaf(third), true)).isNull();

        UnifiedUsageNode secondGroup = tree.getChildren(null).get(1);
        assertThat(occurrence(tree, secondGroup, true)).isEqualTo("2 of 2: 3");
        assertThat(occurrence(tree, secondGroup, false)).isEqualTo("1 of 2: 1");
    }

    @Test
    public void otherRulesKeepTheUsagesAndTheExclusion() {
        UnifiedUsageTree tree = tree(rules(true, BY_FILE));
        TestUsage first = usage("a", "one", 1);
        TestUsage sameLine = usage("a", "one", 1);
        TestUsage second = usage("a", "two", 2);
        append(tree, first, sameLine, second);
        tree.setExcluded(List.of(second), true);

        UnifiedUsageTree.Layout layout = tree.createLayout(rules(false, BY_METHOD), () -> {
        });
        assertThat(dump(tree)).containsExactly("a 2", " 1", " 2");

        // comes in and goes away while the other tree is built
        TestUsage late = usage("a", "two", 3);
        append(tree, late);
        tree.remove(List.of(sameLine));

        assertThat(tree.setLayout(layout)).containsExactly(late);
        assertThat(dump(tree)).containsExactly("one 1", " 1", "two 1", " 2");
        assertThat(tree.isExcluded(tree.getChildren(null).get(1))).isTrue();

        append(tree, late);
        assertThat(dump(tree)).containsExactly("one 1", " 1", "two 2", " 2", " 3");
    }

    @Test
    public void hiddenUsageIsStillAUsageOfTheView() {
        UsageFilteringRule onlyFileA = new UsageFilteringRule() {
            @Override
            public boolean isVisible(Usage usage) {
                return ((TestUsage) usage).myFile.equals("a");
            }
        };
        UnifiedUsageTree tree = tree(
            new UnifiedUsageTree.Rules(new UsageGroupingRule[]{BY_FILE}, new UsageFilteringRule[]{onlyFileA}, false)
        );
        TestUsage hidden = usage("b", "one", 2);
        append(tree, usage("a", "one", 1), hidden);

        assertThat(dump(tree)).containsExactly("a 1", " 1");
        assertThat(tree.getUsages()).hasSize(2);
        assertThat(tree.setLayout(tree.createLayout(rules(false, BY_FILE), () -> {
        }))).isEmpty();
        assertThat(dump(tree)).containsExactly("a 1", " 1", "b 1", " 2");
    }

    private static UnifiedUsageTree.Rules rules(boolean mergeSameLine, UsageGroupingRule... rules) {
        return new UnifiedUsageTree.Rules(rules, UsageFilteringRule.EMPTY_ARRAY, mergeSameLine);
    }

    @SuppressWarnings("DataFlowIssue") // the groups of the test do not ask the view
    private static UnifiedUsageTree tree(UnifiedUsageTree.Rules rules) {
        return new UnifiedUsageTree(null, UsageTarget.EMPTY_ARRAY, () -> false, rules);
    }

    private static TestUsage usage(String file, String method, int line) {
        return new TestUsage(file, method, line);
    }

    private static void append(UnifiedUsageTree tree, Usage... usages) {
        for (Usage usage : usages) {
            tree.append(usage);
        }
    }

    private static @Nullable String occurrence(UnifiedUsageTree tree, @Nullable UnifiedUsageNode from, boolean forward) {
        UnifiedUsageTree.Occurrence occurrence = tree.findOccurrence(from, forward);
        return occurrence == null
            ? null
            : occurrence.number() + " of " + occurrence.count() + ": " + occurrence.leaf().getPresentation().plainText();
    }

    private static List<String> dump(UnifiedUsageTree tree) {
        List<String> lines = new ArrayList<>();
        dump(tree, null, "", lines);
        return lines;
    }

    private static void dump(UnifiedUsageTree tree, @Nullable UnifiedUsageGroupNode parent, String indent, List<String> lines) {
        for (UnifiedUsageNode node : tree.getChildren(parent)) {
            String text = indent + node.getPresentation().plainText();
            if (node instanceof UnifiedUsageGroupNode group) {
                lines.add(text + " " + tree.getShownUsageCount(group));
                dump(tree, group, indent + " ", lines);
            }
            else {
                lines.add(text);
            }
        }
    }

    private record TestRule(boolean byFile) implements UsageGroupingRule, DumbAware {
        @Override
        public @Nullable UsageGroup groupUsage(Usage usage) {
            TestUsage testUsage = (TestUsage) usage;
            return new TestGroup(byFile ? testUsage.myFile : testUsage.myMethod);
        }
    }

    private static final class TestGroup extends UsageGroupBase {
        private final String myText;

        private TestGroup(String text) {
            myText = text;
        }

        @Override
        public String getText(@Nullable UsageView view) {
            return myText;
        }

        @Override
        public int compareTo(UsageGroup group) {
            return myText.compareTo(group.getText(null));
        }

        @Override
        public boolean equals(Object object) {
            return object instanceof TestGroup group && group.myText.equals(myText);
        }

        @Override
        public int hashCode() {
            return myText.hashCode();
        }
    }

    private static final class TestUsage implements Usage, UsagePresentation, MergeableUsage, Comparable<TestUsage> {
        private final String myFile;
        private final String myMethod;
        private final int myLine;

        private TestUsage(String file, String method, int line) {
            myFile = file;
            myMethod = method;
            myLine = line;
        }

        @Override
        public boolean merge(MergeableUsage usage) {
            return usage instanceof TestUsage testUsage && testUsage.myFile.equals(myFile) && testUsage.myLine == myLine;
        }

        @Override
        public void reset() {
        }

        @Override
        public int compareTo(TestUsage usage) {
            return Integer.compare(myLine, usage.myLine);
        }

        @Override
        public UsagePresentation getPresentation() {
            return this;
        }

        @Override
        public TextChunk[] getText() {
            return new TextChunk[]{new TextChunk(new TextAttributes(), getPlainText())};
        }

        @Override
        public String getPlainText() {
            return String.valueOf(myLine);
        }

        @Override
        public @Nullable Image getIcon() {
            return null;
        }

        @Override
        public @Nullable String getTooltipText() {
            return null;
        }

        @Override
        public boolean isValid() {
            return true;
        }

        @Override
        public boolean isReadOnly() {
            return false;
        }

        @Override
        public @Nullable FileEditorLocation getLocation() {
            return null;
        }

        @Override
        public void selectInEditor() {
        }

        @Override
        public void highlightInEditor() {
        }

        @Override
        public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
            return Navigatable.noNavigation();
        }

        @Override
        public NavigateOptions calcNavigateOptions() {
            return NavigateOptions.NONE;
        }
    }
}
