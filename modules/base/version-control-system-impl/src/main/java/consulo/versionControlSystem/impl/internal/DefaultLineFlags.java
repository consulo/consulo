// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.impl.internal;

public class DefaultLineFlags {
    public static final DefaultLineFlags DEFAULT = new DefaultLineFlags(false);
    public static final DefaultLineFlags IGNORED = new DefaultLineFlags(true);

    private final boolean myIsIgnored;

    private DefaultLineFlags(boolean isIgnored) {
        myIsIgnored = isIgnored;
    }

    public boolean isIgnored() {
        return myIsIgnored;
    }
}
