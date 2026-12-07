// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import org.jspecify.annotations.Nullable;

/**
 * The place where zombies are buried
 */
public interface Grave<Z extends Zombie> {
    void buryZombie(int id, @Nullable FingerprintedZombie<Z> zombie);

    @Nullable FingerprintedZombie<Z> exhumeZombie(int id);
}
