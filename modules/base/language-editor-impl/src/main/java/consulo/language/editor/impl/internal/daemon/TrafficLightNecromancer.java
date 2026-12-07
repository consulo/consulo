// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.daemon;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.internal.zombie.GravingNecromancer;
import consulo.codeEditor.internal.zombie.Necropolis;
import consulo.codeEditor.internal.zombie.Recipe;
import consulo.codeEditor.internal.zombie.SpawnRecipe;
import consulo.codeEditor.internal.zombie.TurningRecipe;
import consulo.language.editor.impl.internal.markup.EditorMarkupModel;
import consulo.language.editor.impl.internal.markup.ErrorStripeRenderer;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

@ExtensionImpl
public class TrafficLightNecromancer extends GravingNecromancer<TrafficLightZombie> {
    @Inject
    public TrafficLightNecromancer(Necropolis necropolis) {
        super(necropolis, "graved-traffic-light", TrafficLightZombie.Necromancy.INSTANCE);
    }

    @Override
    public boolean enoughMana(Recipe recipe) {
        return Registry.is("cache.traffic.light.on.disk", true);
    }

    @Override
    public @Nullable TrafficLightZombie turnIntoZombie(TurningRecipe recipe) {
        Editor editor = recipe.getEditor();
        if (TrafficLightZombie.get(editor) != null) {
            // the analysis of the file is not done since the editor was opened, its status is still the restored one
            return null;
        }
        if (editor.getMarkupModel() instanceof EditorMarkupModel markupModel) {
            ErrorStripeRenderer renderer = markupModel.getErrorStripeRenderer();
            if (renderer != null) {
                return TrafficLightZombie.fromStatus(renderer.getStatus(editor));
            }
        }
        return null;
    }

    @Override
    public @Nullable Runnable spawnZombie(SpawnRecipe recipe, @Nullable TrafficLightZombie zombie) {
        if (zombie == null) {
            return null;
        }
        EditorEx editor = recipe.getEditorSupplier().get();
        return () -> {
            if (recipe.isValid(editor)) {
                TrafficLightZombie.set(editor, zombie);
            }
        };
    }
}
