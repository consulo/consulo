// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.folding;

import consulo.codeEditor.Editor;
import consulo.codeEditor.FoldRegion;
import consulo.codeEditor.FoldingModel;
import consulo.codeEditor.internal.FoldingKeys;
import consulo.language.editor.inject.EditorWindow;
import consulo.project.Project;
import consulo.util.dataholder.Key;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

final class CodeFoldingZombieUtils {
    private static final Key<Boolean> ZOMBIE_RAISED_KEY = Key.create("zombie.raised.in.editor");
    private static final Key<Future<?>> ZOMBIE_CLEANUP_KEY = Key.create("zombie.cleanup.in.editor");

    /**
     * The time the fold regions not confirmed by the code folding pass stay in the editor
     */
    private static final long CLEANUP_DELAY_SECONDS = 5;

    private CodeFoldingZombieUtils() {
    }

    static List<FoldRegion> getZombieRegions(Editor editor, boolean removeFiltered, Predicate<FoldRegion> zombieFilter) {
        FoldingModel foldingModel = editor.getFoldingModel();
        List<FoldRegion> filteredZombie = new ArrayList<>();
        for (FoldRegion region : foldingModel.getAllFoldRegions()) {
            if (region.getUserData(FoldingKeys.ZOMBIE_REGION_KEY) != null && zombieFilter.test(region)) {
                filteredZombie.add(region);
            }
        }
        if (removeFiltered) {
            for (FoldRegion uselessZombie : filteredZombie) {
                foldingModel.removeFoldRegion(uselessZombie);
            }
        }
        return filteredZombie;
    }

    static void setZombieRaised(Editor editor, boolean raised) {
        editor.putUserData(ZOMBIE_RAISED_KEY, raised);
    }

    static boolean isZombieRaised(Editor editor) {
        return Boolean.TRUE.equals(editor.getUserData(ZOMBIE_RAISED_KEY));
    }

    static void postponeAndScheduleCleanupZombieRegions(Editor editor) {
        // There may be a huge amount injected editors, but only the top editor is zombies' owner.
        if (!isZombieRaised(editor) || EditorWindow.getTopLevelEditor(editor) != editor) {
            return;
        }

        Future<?> previous = editor.getUserData(ZOMBIE_CLEANUP_KEY);
        if (previous != null) {
            previous.cancel(false);
        }

        Project project = editor.getProject();
        if (project == null || project.isDisposed()) {
            return;
        }
        Future<?> cleanup = project.getUIAccess().getScheduler().schedule(() -> {
            if (editor.isDisposed() || !isZombieRaised(editor)) {
                return;
            }
            editor.getFoldingModel().runBatchFoldingOperationDoNotCollapseCaret(() -> getZombieRegions(editor, true, region -> true));
            setZombieRaised(editor, false);
        }, CLEANUP_DELAY_SECONDS, TimeUnit.SECONDS);
        editor.putUserData(ZOMBIE_CLEANUP_KEY, cleanup);
    }
}
