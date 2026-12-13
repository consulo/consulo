// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.impl.internal;

import consulo.versionControlSystem.lineStatus.VcsRange;

public abstract class DefaultFlagsProvider implements FlagsProvider<DefaultLineFlags> {
    public static final FlagsProvider<DefaultLineFlags> DEFAULT = new DefaultFlagsProvider() {
        @Override
        public DefaultLineFlags getFlags(VcsRange range) {
            return DefaultLineFlags.DEFAULT;
        }
    };

    public static final FlagsProvider<DefaultLineFlags> ALL_IGNORED = new DefaultFlagsProvider() {
        @Override
        public DefaultLineFlags getFlags(VcsRange range) {
            return DefaultLineFlags.IGNORED;
        }
    };

    @Override
    public DefaultLineFlags mergeFlags(DefaultLineFlags flags1, DefaultLineFlags flags2) {
        return flags1.isIgnored() && flags2.isIgnored() ? DefaultLineFlags.IGNORED : DefaultLineFlags.DEFAULT;
    }

    @Override
    public boolean shouldIgnoreInnerRanges(DefaultLineFlags flag) {
        return flag.isIgnored();
    }
}
