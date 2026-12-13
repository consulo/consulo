// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.local;

import consulo.versionControlSystem.change.ChangeListListener;
import consulo.versionControlSystem.impl.internal.change.ChangeListWorker;

public interface ChangeListCommand {
    void apply(ChangeListWorker worker);

    void doNotify(ChangeListListener listener);
}
