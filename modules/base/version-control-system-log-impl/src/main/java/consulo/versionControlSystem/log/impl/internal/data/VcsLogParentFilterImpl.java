// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.log.impl.internal.data;

import consulo.versionControlSystem.log.VcsLogParentFilter;

public class VcsLogParentFilterImpl implements VcsLogParentFilter {
    private final int myMinParents;
    private final int myMaxParents;

    public VcsLogParentFilterImpl(int minParents, int maxParents) {
        myMinParents = minParents;
        myMaxParents = maxParents;
    }

    @Override
    public int getMinParents() {
        return myMinParents;
    }

    @Override
    public int getMaxParents() {
        return myMaxParents;
    }

    @Override
    public String getDisplayText() {
        if (isNoMerges()) {
            return "--no-merges";
        }
        StringBuilder builder = new StringBuilder();
        if (hasLowerBound()) {
            builder.append("--min-parents=").append(myMinParents);
        }
        if (hasUpperBound()) {
            builder.append("--max-parents=").append(myMaxParents);
        }
        return builder.toString();
    }
}
