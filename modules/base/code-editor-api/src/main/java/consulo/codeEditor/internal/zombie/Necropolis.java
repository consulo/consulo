// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.document.Document;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Service managing all necromancers.
 * <p>
 * See {@link Zombie}
 */
@ServiceAPI(ComponentScope.PROJECT)
public interface Necropolis {
    static Necropolis getInstance(Project project) {
        return project.getInstance(Necropolis.class);
    }

    static @Nullable Necropolis getInstanceIfCreated(Project project) {
        return project.getInstanceIfCreated(Necropolis.class);
    }

    /**
     * Exhumes the zombies of the file and prepares applying of them to the editor.
     * Called on BGT under read action.
     *
     * @return the action applying the zombies, it should be run on the UI thread
     */
    @Nullable Runnable spawnZombies(Project project, VirtualFile file, Document document, Supplier<EditorEx> editorSupplier);

    /**
     * Turns the markup of the editor into zombies and buries them. Called right before the editor is released.
     */
    @RequiredUIAccess
    void turnIntoZombiesAndBury(Editor editor);

    /**
     * Opens the grave with the given name. The grave is closed by the necropolis after all burials are done.
     */
    <Z extends Zombie> Grave<Z> openGrave(String graveName, Necromancy<Z> necromancy);
}
