// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import org.jspecify.annotations.Nullable;

/**
 * The one who spawns zombies.
 * <p>
 * No need to implement this interface, consider inheriting {@link GravingNecromancer}.
 * If no state needs to be saved and restored, but you need to initialize the editor on BGT,
 * consider inheriting {@link WeakNecromancer}
 */
@ExtensionAPI(ComponentScope.PROJECT)
public interface Necromancer<Z extends Zombie> {
    /**
     * Unique name across all necromancers
     */
    String name();

    /**
     * Determines whether the necromancer currently agrees to cast his spells
     */
    boolean enoughMana(Recipe recipe);

    /**
     * Turning editor's state into a zombie.
     * Called on the UI thread (so far it is not safe to call it on BGT)
     */
    @Nullable Z turnIntoZombie(TurningRecipe recipe);

    /**
     * Determines whether the zombie should be buried into grave.
     * Called on BGT
     */
    boolean shouldBuryZombie(TurningRecipe recipe, Z zombie);

    /**
     * Burying the zombie into its grave via an IO operation.
     * Called on BGT
     */
    void buryZombie(int id, @Nullable FingerprintedZombie<Z> zombie);

    /**
     * Exhume the zombie from the grave via an IO operation.
     * Called on BGT
     */
    @Nullable FingerprintedZombie<Z> exhumeZombie(int id);

    /**
     * Determines whether the zombie should be applied to the editor.
     * Called on BGT
     */
    boolean shouldSpawnZombie(SpawnRecipe recipe);

    /**
     * Prepares applying of the zombie to an editor.
     * Called on BGT under read action.
     *
     * @return the action applying the zombie, it is run on the UI thread;
     * the action should check whether {@code recipe} is still valid
     */
    @Nullable Runnable spawnZombie(SpawnRecipe recipe, @Nullable Z zombie);
}
