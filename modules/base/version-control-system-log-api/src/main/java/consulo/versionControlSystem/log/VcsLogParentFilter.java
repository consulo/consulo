// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.log;

public interface VcsLogParentFilter extends VcsLogFilter {
    int getMinParents();

    int getMaxParents();

    default boolean hasLowerBound() {
        return getMinParents() > 0;
    }

    default boolean hasUpperBound() {
        return getMaxParents() != Integer.MAX_VALUE;
    }

    default boolean matchesAll() {
        return getMinParents() <= 0 && getMaxParents() == Integer.MAX_VALUE;
    }

    default boolean isNoMerges() {
        return getMaxParents() == 1 && !hasLowerBound();
    }
}
