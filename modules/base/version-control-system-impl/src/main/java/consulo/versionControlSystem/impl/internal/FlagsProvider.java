// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal;

import consulo.versionControlSystem.lineStatus.VcsRange;

public interface FlagsProvider<T> {
    T getFlags(VcsRange range);

    T mergeFlags(T flags1, T flags2);

    default boolean shouldIgnoreInnerRanges(T flag) {
        return false;
    }
}
