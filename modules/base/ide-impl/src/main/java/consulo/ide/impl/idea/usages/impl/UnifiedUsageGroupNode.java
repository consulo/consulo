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

import consulo.usage.UsageGroup;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A group a grouping rule made. Its content is guarded by the lock of the {@link UnifiedUsageTree}.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
final class UnifiedUsageGroupNode extends UnifiedUsageNode {
    /**
     * Groups of different rules are never the same one.
     */
    record Key(int ruleIndex, UsageGroup group) {
    }

    private final @Nullable Key myKey;
    private final Map<Key, UnifiedUsageGroupNode> myGroupsByKey = new HashMap<>();
    private final List<UnifiedUsageGroupNode> myGroups = new ArrayList<>();
    private final List<UnifiedUsageLeaf> myLeaves = new ArrayList<>();
    private int myUsageCount;

    /**
     * @param key null for the root, which is not shown
     */
    UnifiedUsageGroupNode(@Nullable UnifiedUsageGroupNode parent, @Nullable Key key, UnifiedUsagePresentation presentation) {
        super(parent, presentation);
        myKey = key;
    }

    @Nullable Key getKey() {
        return myKey;
    }

    @Nullable UsageGroup getGroup() {
        return myKey == null ? null : myKey.group();
    }

    Map<Key, UnifiedUsageGroupNode> getGroupsByKey() {
        return myGroupsByKey;
    }

    /**
     * Sorted by the order of the rules, then by the groups themselves.
     */
    List<UnifiedUsageGroupNode> getGroups() {
        return myGroups;
    }

    /**
     * The usages right in the group, sorted. They are shown after the groups.
     */
    List<UnifiedUsageLeaf> getLeaves() {
        return myLeaves;
    }

    /**
     * How many usages are shown in the group and the groups below it.
     */
    int getUsageCount() {
        return myUsageCount;
    }

    void addUsageCount(int delta) {
        myUsageCount += delta;
    }
}
