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

import consulo.annotation.access.RequiredReadAction;
import consulo.colorScheme.TextAttributes;
import consulo.localize.LocalizeValue;
import consulo.project.DumbService;
import consulo.ui.TextAttribute;
import consulo.usage.MergeableUsage;
import consulo.usage.TextChunk;
import consulo.usage.Usage;
import consulo.usage.UsageGroup;
import consulo.usage.UsagePresentation;
import consulo.usage.UsageTarget;
import consulo.usage.UsageView;
import consulo.usage.rule.UsageFilteringRule;
import consulo.usage.rule.UsageGroupingRule;
import consulo.util.lang.Pair;
import consulo.virtualFileSystem.status.FileStatus;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * The usages of a view, which of them are excluded, and the tree the grouping and the filtering rules make of them. Usages come in from
 * the threads of the search while the UI thread reads the tree.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
final class UnifiedUsageTree {
    /**
     * @param mergeSameLine whether the usages of one line are shown as one
     */
    record Rules(UsageGroupingRule[] grouping, UsageFilteringRule[] filtering, boolean mergeSameLine) {
    }

    /**
     * The tree built for one set of rules.
     */
    static final class Layout {
        private final Rules myRules;
        private final UnifiedUsageGroupNode myRoot =
            new UnifiedUsageGroupNode(null, null, UnifiedUsagePresentation.of(null, "", null, true, false));
        private final Map<Usage, UnifiedUsageLeaf> myLeaves = new HashMap<>();
        /**
         * The usages a filtering rule hides are known too: they are not to be added again.
         */
        private final Set<Usage> myKnownUsages = new HashSet<>();

        private Layout(Rules rules) {
            myRules = rules;
        }
    }

    /**
     * @param number which of the usages it is, from one
     * @param count  how many usages there are to go over
     */
    record Occurrence(UnifiedUsageLeaf leaf, int number, int count) {
    }

    private static final Comparator<UnifiedUsageGroupNode> GROUP_COMPARATOR = (first, second) -> {
        UnifiedUsageGroupNode.Key firstKey = first.getKey();
        UnifiedUsageGroupNode.Key secondKey = second.getKey();
        if (firstKey == null || secondKey == null) {
            return 0;
        }
        return firstKey.ruleIndex() == secondKey.ruleIndex()
            ? firstKey.group().compareTo(secondKey.group())
            : Integer.compare(firstKey.ruleIndex(), secondKey.ruleIndex());
    };

    private static final Comparator<UnifiedUsageLeaf> LEAF_COMPARATOR =
        (first, second) -> UsageViewImpl.USAGE_COMPARATOR.compare(first.getUsage(), second.getUsage());

    private final UsageView myView;
    private final UsageTarget[] myTargets;
    private final BooleanSupplier myDumbMode;

    private final Object myLock = new Object();
    private final Set<Usage> myUsages = new LinkedHashSet<>();
    private final Set<Usage> myExcludedUsages = new HashSet<>();
    private Layout myLayout;

    UnifiedUsageTree(UsageView view, UsageTarget[] targets, BooleanSupplier dumbMode, Rules rules) {
        myView = view;
        myTargets = targets;
        myDumbMode = dumbMode;
        myLayout = new Layout(rules);
    }

    /**
     * @return whether a row was added or changed
     */
    @RequiredReadAction
    boolean append(Usage usage) {
        while (true) {
            Layout layout;
            synchronized (myLock) {
                myUsages.add(usage);
                layout = myLayout;
            }
            boolean changed = append(layout, usage);
            synchronized (myLock) {
                // the rules may have changed meanwhile
                if (layout == myLayout) {
                    return changed;
                }
            }
        }
    }

    @RequiredReadAction
    private boolean append(Layout layout, Usage usage) {
        for (UsageFilteringRule rule : layout.myRules.filtering()) {
            if (!rule.isVisible(usage, myTargets)) {
                synchronized (myLock) {
                    layout.myKnownUsages.add(usage);
                }
                return false;
            }
        }

        // the rules and the presentations read the psi, which is not to be done under the lock the UI thread takes
        List<UnifiedUsageGroupNode.Key> path = new ArrayList<>();
        List<UnifiedUsagePresentation> presentations = new ArrayList<>();
        UsageGroupingRule[] groupingRules = layout.myRules.grouping();
        boolean dumb = myDumbMode.getAsBoolean();
        for (int i = 0; i < groupingRules.length; i++) {
            if (dumb && !DumbService.isDumbAware(groupingRules[i])) {
                continue;
            }
            for (UsageGroup group : groupingRules[i].getParentGroupsFor(usage, myTargets)) {
                path.add(new UnifiedUsageGroupNode.Key(i, group));
                presentations.add(createPresentation(group));
            }
        }
        UnifiedUsagePresentation presentation = createPresentation(usage);

        UnifiedUsageLeaf mergedInto;
        synchronized (myLock) {
            if (!layout.myKnownUsages.add(usage)) {
                return false;
            }

            UnifiedUsageGroupNode parent = layout.myRoot;
            for (int i = 0; i < path.size(); i++) {
                parent = getOrAddGroup(parent, path.get(i), presentations.get(i));
            }

            mergedInto = layout.myRules.mergeSameLine() ? merge(parent, usage) : null;
            UnifiedUsageLeaf leaf = mergedInto;
            if (leaf == null) {
                leaf = new UnifiedUsageLeaf(parent, usage, presentation);
                insert(parent.getLeaves(), leaf, LEAF_COMPARATOR);
                addUsageCount(parent, 1);
            }
            else {
                leaf.getUsages().add(usage);
                if (myExcludedUsages.contains(leaf.getUsage())) {
                    myExcludedUsages.add(usage);
                }
            }
            layout.myLeaves.put(usage, leaf);
        }

        if (mergedInto != null) {
            mergedInto.setPresentation(createPresentation(mergedInto.getUsage()));
        }
        return true;
    }

    private static UnifiedUsageGroupNode getOrAddGroup(
        UnifiedUsageGroupNode parent,
        UnifiedUsageGroupNode.Key key,
        UnifiedUsagePresentation presentation
    ) {
        UnifiedUsageGroupNode node = parent.getGroupsByKey().get(key);
        if (node == null) {
            node = new UnifiedUsageGroupNode(parent, key, presentation);
            parent.getGroupsByKey().put(key, node);
            insert(parent.getGroups(), node, GROUP_COMPARATOR);
        }
        return node;
    }

    private static @Nullable UnifiedUsageLeaf merge(UnifiedUsageGroupNode parent, Usage usage) {
        if (usage instanceof MergeableUsage mergeable) {
            for (UnifiedUsageLeaf leaf : parent.getLeaves()) {
                if (leaf.getUsage() instanceof MergeableUsage original && original.merge(mergeable)) {
                    return leaf;
                }
            }
        }
        return null;
    }

    /**
     * After the ones which are equal to it. Not every group has a consistent order, which a sort of the whole list would complain about.
     */
    private static <T> void insert(List<T> sorted, T value, Comparator<T> comparator) {
        int low = 0;
        int high = sorted.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (comparator.compare(sorted.get(middle), value) <= 0) {
                low = middle + 1;
            }
            else {
                high = middle;
            }
        }
        sorted.add(low, value);
    }

    private static void addUsageCount(UnifiedUsageGroupNode group, int delta) {
        for (UnifiedUsageGroupNode node = group; node != null; node = node.getParent()) {
            node.addUsageCount(delta);
        }
    }

    void remove(Collection<? extends Usage> usages) {
        synchronized (myLock) {
            for (Usage usage : usages) {
                myUsages.remove(usage);
                myExcludedUsages.remove(usage);
                for (Usage removed : removeFromLayout(myLayout, usage)) {
                    myUsages.remove(removed);
                    myExcludedUsages.remove(removed);
                }
            }
        }
    }

    /**
     * @return the usages which are gone with it: the row of a usage goes with everything merged into it
     */
    private static List<Usage> removeFromLayout(Layout layout, Usage usage) {
        layout.myKnownUsages.remove(usage);
        UnifiedUsageLeaf leaf = layout.myLeaves.remove(usage);
        UnifiedUsageGroupNode parent = leaf == null ? null : leaf.getParent();
        if (parent == null) {
            return List.of();
        }
        if (leaf.getUsage() != usage) {
            leaf.getUsages().remove(usage);
            return List.of();
        }

        List<Usage> removed = List.copyOf(leaf.getUsages());
        for (Usage merged : removed) {
            layout.myLeaves.remove(merged);
            layout.myKnownUsages.remove(merged);
        }

        parent.getLeaves().remove(leaf);
        addUsageCount(parent, -1);
        for (UnifiedUsageGroupNode node = parent; node.getUsageCount() == 0 && node.getParent() != null; node = node.getParent()) {
            node.getParent().getGroups().remove(node);
            node.getParent().getGroupsByKey().remove(node.getKey());
        }
        return removed;
    }

    void clear() {
        synchronized (myLock) {
            myUsages.clear();
            myExcludedUsages.clear();
            myLayout = new Layout(myLayout.myRules);
        }
    }

    /**
     * Builds the tree of the other rules without touching the current one, it can be cancelled and started again.
     */
    @RequiredReadAction
    Layout createLayout(Rules rules, Runnable checkCanceled) {
        Layout layout = new Layout(rules);
        List<Usage> usages = new ArrayList<>(getUsages());
        for (Usage usage : usages) {
            if (usage instanceof MergeableUsage mergeable) {
                mergeable.reset();
            }
        }
        for (Usage usage : usages) {
            checkCanceled.run();
            if (usage.isValid()) {
                append(layout, usage);
            }
        }
        return layout;
    }

    /**
     * Shows the tree which was built.
     *
     * @return the usages which came in while it was, they are not in it
     */
    Set<Usage> setLayout(Layout layout) {
        synchronized (myLock) {
            Set<Usage> missing = new LinkedHashSet<>();
            for (Usage usage : myLayout.myKnownUsages) {
                if (!layout.myKnownUsages.contains(usage)) {
                    missing.add(usage);
                }
            }
            for (Usage usage : List.copyOf(layout.myKnownUsages)) {
                if (!myUsages.contains(usage)) {
                    removeFromLayout(layout, usage);
                }
            }
            myLayout = layout;
            return missing;
        }
    }

    /**
     * Computes what every row shows again, after the psi has changed.
     */
    @RequiredReadAction
    void updatePresentations(Runnable checkCanceled) {
        List<UnifiedUsageNode> nodes = new ArrayList<>();
        synchronized (myLock) {
            collectNodes(myLayout.myRoot, nodes);
        }
        for (UnifiedUsageNode node : nodes) {
            checkCanceled.run();
            if (node instanceof UnifiedUsageLeaf leaf) {
                node.setPresentation(createPresentation(leaf.getUsage()));
            }
            else if (node instanceof UnifiedUsageGroupNode groupNode && groupNode.getGroup() != null) {
                groupNode.getGroup().update();
                node.setPresentation(createPresentation(groupNode.getGroup()));
            }
        }
    }

    private static void collectNodes(UnifiedUsageGroupNode group, List<UnifiedUsageNode> nodes) {
        nodes.addAll(group.getLeaves());
        for (UnifiedUsageGroupNode child : group.getGroups()) {
            nodes.add(child);
            collectNodes(child, nodes);
        }
    }

    @RequiredReadAction
    private UnifiedUsagePresentation createPresentation(UsageGroup group) {
        FileStatus fileStatus = group.getFileStatus();
        return UnifiedUsagePresentation.of(
            group.getIcon(),
            group.getText(myView),
            fileStatus == null || fileStatus == FileStatus.NOT_CHANGED ? null : fileStatus.getColor(),
            group.isValid(),
            false
        );
    }

    @RequiredReadAction
    private static UnifiedUsagePresentation createPresentation(Usage usage) {
        UsagePresentation presentation = usage.getPresentation();
        if (!usage.isValid()) {
            return new UnifiedUsagePresentation(presentation.getIcon(), List.of(), LocalizeValue.empty(), null, false, false);
        }

        TextChunk[] chunks = presentation.getText();
        List<Pair<String, TextAttribute>> text = new ArrayList<>(chunks.length);
        for (int i = 0; i < chunks.length; i++) {
            // the first one is the number of the line
            String chunkText = i == 0 && chunks.length > 1 ? chunks[i].getText() + " " : chunks[i].getText();
            text.add(Pair.create(chunkText, toTextAttribute(chunks[i])));
        }
        return new UnifiedUsagePresentation(
            presentation.getIcon(),
            List.copyOf(text),
            LocalizeValue.ofNullable(presentation.getTooltipText()),
            null,
            true,
            usage.isReadOnly()
        );
    }

    /**
     * The background is the one of the editor, it is not to be drawn over the row.
     */
    private static TextAttribute toTextAttribute(TextChunk chunk) {
        TextAttributes attributes = chunk.getAttributes();
        return new TextAttribute(attributes.getFontType(), attributes.getForegroundColor());
    }

    /**
     * @return the usages whose state has changed
     */
    Set<Usage> setExcluded(Collection<? extends Usage> usages, boolean excluded) {
        Set<Usage> changed = new LinkedHashSet<>();
        synchronized (myLock) {
            for (Usage usage : usages) {
                UnifiedUsageLeaf leaf = myLayout.myLeaves.get(usage);
                // what is merged into one row is excluded as one
                for (Usage merged : leaf == null ? List.of(usage) : leaf.getUsages()) {
                    if (excluded ? myExcludedUsages.add(merged) : myExcludedUsages.remove(merged)) {
                        changed.add(merged);
                    }
                }
            }
        }
        return changed;
    }

    /**
     * @return whether the usage, or every usage of the group, is excluded
     */
    boolean isExcluded(UnifiedUsageNode node) {
        synchronized (myLock) {
            return isExcludedLocked(node);
        }
    }

    private boolean isExcludedLocked(UnifiedUsageNode node) {
        if (node instanceof UnifiedUsageLeaf leaf) {
            return myExcludedUsages.contains(leaf.getUsage());
        }
        UnifiedUsageGroupNode group = (UnifiedUsageGroupNode) node;
        for (UnifiedUsageLeaf leaf : group.getLeaves()) {
            if (!isExcludedLocked(leaf)) {
                return false;
            }
        }
        for (UnifiedUsageGroupNode child : group.getGroups()) {
            if (!isExcludedLocked(child)) {
                return false;
            }
        }
        return group.getUsageCount() > 0;
    }

    boolean hasReadOnlyUsages(UnifiedUsageGroupNode group) {
        synchronized (myLock) {
            List<UnifiedUsageLeaf> leaves = new ArrayList<>();
            collectLeaves(group, leaves);
            return leaves.stream().anyMatch(leaf -> leaf.getPresentation().readOnly());
        }
    }

    Set<Usage> getUsages() {
        synchronized (myLock) {
            return new LinkedHashSet<>(myUsages);
        }
    }

    int getUsageCount() {
        synchronized (myLock) {
            return myUsages.size();
        }
    }

    Set<Usage> getExcludedUsages() {
        synchronized (myLock) {
            return new HashSet<>(myExcludedUsages);
        }
    }

    /**
     * @param parent null for the top level
     * @return the groups, then the usages
     */
    List<UnifiedUsageNode> getChildren(@Nullable UnifiedUsageGroupNode parent) {
        synchronized (myLock) {
            UnifiedUsageGroupNode group = parent == null ? myLayout.myRoot : parent;
            List<UnifiedUsageNode> children = new ArrayList<>(group.getGroups().size() + group.getLeaves().size());
            children.addAll(group.getGroups());
            children.addAll(group.getLeaves());
            return children;
        }
    }

    int getShownUsageCount(UnifiedUsageGroupNode group) {
        synchronized (myLock) {
            return group.getUsageCount();
        }
    }

    @Nullable UnifiedUsageLeaf findLeaf(Usage usage) {
        synchronized (myLock) {
            return myLayout.myLeaves.get(usage);
        }
    }

    /**
     * @param parent null for the whole tree
     * @return the usages which are shown, from the first row to the last one
     */
    List<UnifiedUsageLeaf> getLeaves(@Nullable UnifiedUsageGroupNode parent) {
        synchronized (myLock) {
            List<UnifiedUsageLeaf> leaves = new ArrayList<>();
            collectLeaves(parent == null ? myLayout.myRoot : parent, leaves);
            return leaves;
        }
    }

    /**
     * @param from the row to start at, null for the start of the tree
     * @return the closest usage which is not excluded, the first one of the group when it starts at a group and goes forward
     */
    @Nullable Occurrence findOccurrence(@Nullable UnifiedUsageNode from, boolean forward) {
        synchronized (myLock) {
            List<UnifiedUsageLeaf> leaves = new ArrayList<>();
            collectLeaves(myLayout.myRoot, leaves);

            int start = 0;
            if (from != null) {
                List<UnifiedUsageLeaf> fromLeaves = new ArrayList<>();
                if (from instanceof UnifiedUsageGroupNode group) {
                    collectLeaves(group, fromLeaves);
                }
                else {
                    fromLeaves.add((UnifiedUsageLeaf) from);
                }
                start = fromLeaves.isEmpty() ? -1 : leaves.indexOf(fromLeaves.get(0));
                if (start < 0) {
                    return null;
                }
                if (forward && from instanceof UnifiedUsageLeaf) {
                    start++;
                }
            }

            UnifiedUsageLeaf found = null;
            int number = 0;
            int count = 0;
            for (int i = 0; i < leaves.size(); i++) {
                UnifiedUsageLeaf leaf = leaves.get(i);
                if (myExcludedUsages.contains(leaf.getUsage())) {
                    continue;
                }
                count++;
                if (forward ? found == null && i >= start : i < start) {
                    found = leaf;
                    number = count;
                }
            }
            return found == null ? null : new Occurrence(found, number, count);
        }
    }

    private static void collectLeaves(UnifiedUsageGroupNode group, List<UnifiedUsageLeaf> leaves) {
        for (UnifiedUsageGroupNode child : group.getGroups()) {
            collectLeaves(child, leaves);
        }
        leaves.addAll(group.getLeaves());
    }
}
