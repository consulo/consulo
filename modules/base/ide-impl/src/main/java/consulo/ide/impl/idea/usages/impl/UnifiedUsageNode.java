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

import org.jspecify.annotations.Nullable;

/**
 * A row of the unified usage view below its groups of targets: a group of usages or a usage.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
abstract sealed class UnifiedUsageNode permits UnifiedUsageGroupNode, UnifiedUsageLeaf {
    private final @Nullable UnifiedUsageGroupNode myParent;

    private volatile UnifiedUsagePresentation myPresentation;

    protected UnifiedUsageNode(@Nullable UnifiedUsageGroupNode parent, UnifiedUsagePresentation presentation) {
        myParent = parent;
        myPresentation = presentation;
    }

    @Nullable UnifiedUsageGroupNode getParent() {
        return myParent;
    }

    UnifiedUsagePresentation getPresentation() {
        return myPresentation;
    }

    void setPresentation(UnifiedUsagePresentation presentation) {
        myPresentation = presentation;
    }
}
