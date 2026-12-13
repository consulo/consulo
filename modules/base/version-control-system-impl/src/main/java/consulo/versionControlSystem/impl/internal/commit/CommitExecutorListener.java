// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.commit;

import consulo.versionControlSystem.change.CommitExecutor;
import org.jspecify.annotations.Nullable;

import java.util.EventListener;

public interface CommitExecutorListener extends EventListener {
    void executorCalled(@Nullable CommitExecutor executor);
}
