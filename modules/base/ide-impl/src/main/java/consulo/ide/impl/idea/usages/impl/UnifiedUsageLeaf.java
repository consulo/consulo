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

import consulo.usage.Usage;

import java.util.ArrayList;
import java.util.List;

/**
 * A usage, with the usages of the same line which are merged into it.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
final class UnifiedUsageLeaf extends UnifiedUsageNode {
    private final Usage myUsage;
    private final List<Usage> myUsages = new ArrayList<>(1);

    UnifiedUsageLeaf(UnifiedUsageGroupNode parent, Usage usage, UnifiedUsagePresentation presentation) {
        super(parent, presentation);
        myUsage = usage;
        myUsages.add(usage);
    }

    /**
     * The usage which is shown.
     */
    Usage getUsage() {
        return myUsage;
    }

    /**
     * The usage which is shown and the ones merged into it. Guarded by the lock of the {@link UnifiedUsageTree}.
     */
    List<Usage> getUsages() {
        return myUsages;
    }
}
