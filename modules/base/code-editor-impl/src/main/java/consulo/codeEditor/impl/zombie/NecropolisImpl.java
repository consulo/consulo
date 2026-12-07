// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.impl.zombie;

import consulo.codeEditor.internal.zombie.*;
import consulo.annotation.component.ServiceImpl;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorKind;
import consulo.component.ProcessCanceledException;
import consulo.container.boot.ContainerPathManager;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.Pair;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileWithId;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Service managing all necromancers.
 * <p>
 * See {@link Zombie}
 */
@Singleton
@ServiceImpl
public class NecropolisImpl implements Necropolis, Disposable {
    private static final Logger LOG = Logger.getInstance(NecropolisImpl.class);

    /**
     * The time a project close waits for the burials which are not done yet
     */
    private static final long BURIAL_TIMEOUT_SECONDS = 5;

    static Path necropolisPath() {
        return ContainerPathManager.get().getSystemDir().resolve("editor");
    }

    private final Project myProject;
    private final NecropolisDestroyer myDestroyer;
    private final ExecutorService myBurialExecutor = AppExecutorUtil.createBoundedApplicationPoolExecutor("Necropolis burials", 1);

    private final List<GraveImpl<?>> myGraves = new ArrayList<>();

    private volatile @Nullable List<Necromancer<Zombie>> myNecromancers;

    @Inject
    public NecropolisImpl(Project project, NecropolisDestroyer destroyer) {
        myProject = project;
        myDestroyer = destroyer;
    }

    @Override
    public @Nullable Runnable spawnZombies(Project project, VirtualFile file, Document document, Supplier<EditorEx> editorSupplier) {
        if (project != myProject) {
            throw new IllegalArgumentException("Wrong project " + project);
        }
        if (project.isDisposed() || project.isDefault()) {
            return null;
        }
        if (!(file instanceof VirtualFileWithId fileWithId)) {
            return null;
        }
        int fileId = fileWithId.getId();
        // get consistent modStamp with docContent under RA
        long modStamp = document.getModificationStamp();
        CharSequence documentContent = document.getImmutableCharSequence();
        long fingerprint = FingerprintedZombieImpl.captureFingerprint(documentContent);
        SpawnRecipe recipe = new SpawnRecipe(project, fileId, file, document, modStamp, editorSupplier);
        List<Runnable> applyOnUi = new ArrayList<>();
        for (Necromancer<Zombie> necromancer : getOrCreateNecromancers()) {
            if (necromancer.enoughMana(recipe)) {
                try {
                    if (!project.isDisposed() && necromancer.shouldSpawnZombie(recipe)) {
                        Zombie zombie = exhumeZombieIfValid(recipe, necromancer, fingerprint);
                        Runnable action = necromancer.spawnZombie(recipe, zombie);
                        if (action != null) {
                            applyOnUi.add(action);
                        }
                    }
                }
                catch (ProcessCanceledException e) {
                    throw e;
                }
                catch (Throwable e) {
                    LOG.warn("Exception during editor loading, necromancer " + necromancer.name() + ", file " + file.getName(), e);
                }
            }
        }
        if (applyOnUi.isEmpty()) {
            return null;
        }
        return () -> {
            for (Runnable action : applyOnUi) {
                try {
                    action.run();
                }
                catch (ProcessCanceledException e) {
                    throw e;
                }
                catch (Throwable e) {
                    LOG.warn("Exception during editor loading", e);
                }
            }
        };
    }

    @Override
    @RequiredUIAccess
    public void turnIntoZombiesAndBury(Editor editor) {
        UIAccess.assertIsUIThread();
        if (editor.getProject() != myProject) {
            throw new IllegalArgumentException("Wrong project " + editor.getProject());
        }
        List<Necromancer<Zombie>> necromancers = myNecromancers;
        if (necromancers != null) {
            TurningRecipe recipe = createTurningRecipe(editor);
            if (recipe != null) {
                turnIntoZombiesAndBury(necromancers, recipe);
            }
        }
    }

    @Override
    public <Z extends Zombie> Grave<Z> openGrave(String graveName, Necromancy<Z> necromancy) {
        GraveImpl<Z> grave = new GraveImpl<>(graveName, necromancy, myProject);
        synchronized (myGraves) {
            myGraves.add(grave);
        }
        return grave;
    }

    private @Nullable TurningRecipe createTurningRecipe(Editor editor) {
        if (editor.getEditorKind() == EditorKind.MAIN_EDITOR) {
            Document document = editor.getDocument();
            VirtualFile file = FileDocumentManager.getInstance().getFile(document);
            if (file instanceof VirtualFileWithId fileWithId) {
                return new TurningRecipe(myProject, fileWithId.getId(), file, document, document.getModificationStamp(), editor);
            }
        }
        return null;
    }

    private void turnIntoZombiesAndBury(List<Necromancer<Zombie>> necromancers, TurningRecipe recipe) {
        List<Pair<Necromancer<Zombie>, Zombie>> zombies = turnIntoZombies(necromancers, recipe);
        if (LOG.isDebugEnabled()) {
            LOG.debug("Turned into zombies for " + recipe.getFileId() + ": " + zombies.size());
        }
        if (zombies.isEmpty()) {
            return;
        }
        // the UI thread sees the content consistent with the modStamp of the recipe
        CharSequence documentContent = recipe.getDocument().getImmutableCharSequence();
        try {
            myBurialExecutor.execute(() -> buryZombies(zombies, recipe, documentContent));
        }
        catch (RejectedExecutionException ignored) {
            // the necropolis is closed already
        }
    }

    private static List<Pair<Necromancer<Zombie>, Zombie>> turnIntoZombies(List<Necromancer<Zombie>> necromancers, TurningRecipe recipe) {
        List<Pair<Necromancer<Zombie>, Zombie>> zombies = new ArrayList<>();
        for (Necromancer<Zombie> necromancer : necromancers) {
            try {
                if (necromancer.enoughMana(recipe)) {
                    Zombie zombie = necromancer.turnIntoZombie(recipe);
                    if (zombie != null) {
                        zombies.add(Pair.create(necromancer, zombie));
                    }
                }
            }
            catch (ProcessCanceledException e) {
                throw e;
            }
            catch (Throwable e) {
                LOG.warn("Exception during editor closing", e);
            }
        }
        return zombies;
    }

    private static void buryZombies(List<Pair<Necromancer<Zombie>, Zombie>> zombies, TurningRecipe recipe, CharSequence documentContent) {
        long fingerprint = FingerprintedZombieImpl.captureFingerprint(documentContent);
        for (Pair<Necromancer<Zombie>, Zombie> pair : zombies) {
            Necromancer<Zombie> necromancer = pair.getFirst();
            Zombie zombie = pair.getSecond();
            try {
                if (recipe.isValid() && necromancer.shouldBuryZombie(recipe, zombie)) {
                    necromancer.buryZombie(recipe.getFileId(), new FingerprintedZombieImpl<>(fingerprint, zombie));
                    LOG.debug("Buried " + necromancer.name() + " for " + recipe.getFileId());
                }
            }
            catch (Throwable e) {
                LOG.warn("Exception during burial of " + necromancer.name(), e);
            }
        }
    }

    private static @Nullable Zombie exhumeZombieIfValid(SpawnRecipe recipe, Necromancer<Zombie> necromancer, long fingerprint) {
        if (recipe.isValid()) {
            FingerprintedZombie<Zombie> fingerprinted = necromancer.exhumeZombie(recipe.getFileId());
            if (fingerprinted != null && fingerprinted.fingerprint() == fingerprint) {
                return fingerprinted.zombie();
            }
        }
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private List<Necromancer<Zombie>> getOrCreateNecromancers() {
        List<Necromancer<Zombie>> necromancers = myNecromancers;
        if (necromancers == null) {
            synchronized (this) {
                necromancers = myNecromancers;
                if (necromancers == null) {
                    myDestroyer.cleanGravesIfNeeded();
                    List<Necromancer<Zombie>> created = new ArrayList<>();
                    myProject.getExtensionPoint(Necromancer.class).forEach(necromancer -> created.add((Necromancer) necromancer));
                    necromancers = List.copyOf(created);
                    myNecromancers = necromancers;
                }
            }
        }
        return necromancers;
    }

    @Override
    public void dispose() {
        myBurialExecutor.shutdown();
        try {
            if (!myBurialExecutor.awaitTermination(BURIAL_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                LOG.warn("Burials are not done in " + BURIAL_TIMEOUT_SECONDS + " seconds");
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        List<GraveImpl<?>> graves;
        synchronized (myGraves) {
            graves = List.copyOf(myGraves);
        }
        for (GraveImpl<?> grave : graves) {
            grave.close();
        }
    }

    @Override
    public String toString() {
        List<Necromancer<Zombie>> necromancers = myNecromancers;
        return "Necropolis(project=" + myProject.getName() + ", necromancers=" + (necromancers == null ? "null" : necromancers) + ")";
    }
}
