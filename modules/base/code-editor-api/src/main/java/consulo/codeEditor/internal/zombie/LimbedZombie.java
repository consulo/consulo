// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import java.util.List;

/**
 * Base class for zombie consisting of limbs.
 * <p>
 * See {@link LimbedNecromancy}
 */
public class LimbedZombie<L> implements Zombie {
    private final List<L> myLimbs;

    public LimbedZombie(List<L> limbs) {
        myLimbs = limbs;
    }

    public List<L> limbs() {
        return myLimbs;
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "[limbs=" + myLimbs.size() + "]";
    }
}
