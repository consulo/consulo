// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.List;

/**
 * Base necromancy serializing the zombie limb-by-limb
 */
public abstract class LimbedNecromancy<Z extends LimbedZombie<L>, L> extends AbstractNecromancy<Z> {
    protected LimbedNecromancy(int spellLevel) {
        super(spellLevel);
    }

    public abstract Z formZombie(List<L> limbs);

    protected abstract void writeLimb(DataOutput output, L limb) throws IOException;

    protected abstract L readLimb(DataInput input) throws IOException;

    @Override
    protected final void writeZombie(DataOutput output, Z zombie) throws IOException {
        writeList(output, zombie.limbs(), this::writeLimb);
    }

    @Override
    protected final Z readZombie(DataInput input) throws IOException {
        List<L> limbs = readList(input, this::readLimb);
        return formZombie(limbs);
    }
}
