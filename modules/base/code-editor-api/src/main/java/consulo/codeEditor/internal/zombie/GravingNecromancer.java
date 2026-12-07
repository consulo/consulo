// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import org.jspecify.annotations.Nullable;

/**
 * The one who is powerful enough to bury and exhume zombies
 */
public abstract class GravingNecromancer<Z extends Zombie> extends AbstractNecromancer<Z> {
    private final Grave<Z> myGrave;

    protected GravingNecromancer(Necropolis necropolis, String graveName, Necromancy<Z> necromancy) {
        super(graveName);
        myGrave = necropolis.openGrave(graveName, necromancy);
    }

    @Override
    public boolean shouldBuryZombie(TurningRecipe recipe, Z zombie) {
        return true;
    }

    @Override
    public boolean shouldSpawnZombie(SpawnRecipe recipe) {
        return true;
    }

    @Override
    public final void buryZombie(int id, @Nullable FingerprintedZombie<Z> zombie) {
        myGrave.buryZombie(id, zombie);
    }

    @Override
    public final @Nullable FingerprintedZombie<Z> exhumeZombie(int id) {
        return myGrave.exhumeZombie(id);
    }
}
