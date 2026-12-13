// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem;

import consulo.localHistory.ActivityId;

public final class VcsActivity {
    private static final String ID = "Vcs";

    public static final ActivityId Commit = createId("Commit");

    public static final ActivityId Rollback = createId("Rollback");

    public static final ActivityId Update = createId("Update");

    public static final ActivityId Get = createId("Get");

    public static final ActivityId Shelve = createId("Shelve");

    public static final ActivityId Unshelve = createId("Unshelve");

    public static final ActivityId ApplyPatch = createId("ApplyPatch");

    private VcsActivity() {
    }

    private static ActivityId createId(String kind) {
        return new ActivityId(ID, kind);
    }
}
