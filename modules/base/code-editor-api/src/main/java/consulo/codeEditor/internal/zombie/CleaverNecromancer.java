// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

public abstract class CleaverNecromancer<Z extends LimbedZombie<L>, L> extends GravingNecromancer<Z> {
    private final LimbedNecromancy<Z, L> myNecromancy;

    protected CleaverNecromancer(Necropolis necropolis, String graveName, LimbedNecromancy<Z, L> necromancy) {
        super(necropolis, graveName, necromancy);
        myNecromancy = necromancy;
    }

    public boolean isZombieFriendly(Recipe recipe) {
        return true;
    }

    /**
     * Called on BGT under read action when there is no zombie to spawn.
     *
     * @return the action to run on the UI thread
     */
    public @Nullable Runnable spawnNoZombie(SpawnRecipe recipe) {
        return null;
    }

    public abstract List<L> cutIntoLimbs(TurningRecipe recipe);

    /**
     * Called on BGT under read action.
     *
     * @return the action applying the limbs to the editor, it is run on the UI thread
     */
    public abstract @Nullable Consumer<Editor> spawnZombie(SpawnRecipe recipe, List<L> limbs);

    @Override
    public final @Nullable Z turnIntoZombie(TurningRecipe recipe) {
        if (isZombieFriendly(recipe)) {
            List<L> limbs = cutIntoLimbs(recipe);
            if (!limbs.isEmpty()) {
                return myNecromancy.formZombie(limbs);
            }
        }
        return null;
    }

    @Override
    public final @Nullable Runnable spawnZombie(SpawnRecipe recipe, @Nullable Z zombie) {
        if (isZombieFriendly(recipe) && zombie != null) {
            Consumer<Editor> applyOnUi = spawnZombie(recipe, zombie.limbs());
            if (applyOnUi != null) {
                EditorEx editor = recipe.getEditorSupplier().get();
                return () -> {
                    if (recipe.isValid(editor)) {
                        applyOnUi.accept(editor);
                    }
                };
            }
            return null;
        }
        else {
            return spawnNoZombie(recipe);
        }
    }
}
