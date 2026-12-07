// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import org.jspecify.annotations.Nullable;

/**
 * The one without an ability to bury and exhume zombies
 */
public abstract class WeakNecromancer extends AbstractNecromancer<Zombie> {
    protected WeakNecromancer(String name) {
        super(name);
    }

    /**
     * Called on BGT under read action.
     *
     * @return the action to run on the UI thread
     */
    public abstract @Nullable Runnable spawn(SpawnRecipe recipe);

    @Override
    public final @Nullable Zombie turnIntoZombie(TurningRecipe recipe) {
        return null;
    }

    @Override
    public final boolean shouldBuryZombie(TurningRecipe recipe, Zombie zombie) {
        return false;
    }

    @Override
    public final void buryZombie(int id, @Nullable FingerprintedZombie<Zombie> zombie) {
    }

    @Override
    public final @Nullable FingerprintedZombie<Zombie> exhumeZombie(int id) {
        return null;
    }

    @Override
    public final boolean shouldSpawnZombie(SpawnRecipe recipe) {
        return true;
    }

    @Override
    public final @Nullable Runnable spawnZombie(SpawnRecipe recipe, @Nullable Zombie zombie) {
        return spawn(recipe);
    }
}
