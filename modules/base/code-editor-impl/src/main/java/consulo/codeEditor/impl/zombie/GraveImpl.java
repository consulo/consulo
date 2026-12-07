// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.impl.zombie;

import consulo.codeEditor.internal.zombie.*;
import consulo.index.io.EnumeratorIntegerDescriptor;
import consulo.index.io.PersistentHashMap;
import consulo.index.io.data.IOUtil;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.util.ProjectUtil;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Grave backed by a persistent map in the project cache directory. The map is opened on the first access
 * and stays open until {@link #close()}.
 */
public class GraveImpl<Z extends Zombie> implements Grave<Z> {
    private static final Logger LOG = Logger.getInstance(GraveImpl.class);

    private final String myGraveName;
    private final Necromancy<Z> myNecromancy;
    private final Project myProject;

    private @Nullable PersistentHashMap<Integer, FingerprintedZombie<Z>> myCache;
    private boolean myClosed;

    public GraveImpl(String graveName, Necromancy<Z> necromancy, Project project) {
        myGraveName = graveName;
        myNecromancy = necromancy;
        myProject = project;
    }

    @Override
    public synchronized void buryZombie(int id, @Nullable FingerprintedZombie<Z> zombie) {
        PersistentHashMap<Integer, FingerprintedZombie<Z>> cache = getCache();
        if (cache == null) {
            return;
        }
        try {
            if (zombie == null) {
                cache.remove(id);
            }
            else {
                cache.put(id, zombie);
            }
        }
        catch (IOException e) {
            LOG.warn("Cannot bury zombie into " + myGraveName, e);
        }
    }

    @Override
    public synchronized @Nullable FingerprintedZombie<Z> exhumeZombie(int id) {
        PersistentHashMap<Integer, FingerprintedZombie<Z>> cache = getCache();
        if (cache == null) {
            return null;
        }
        try {
            return cache.get(id);
        }
        catch (IOException e) {
            LOG.warn("Cannot exhume zombie from " + myGraveName, e);
            return null;
        }
    }

    public synchronized void close() {
        myClosed = true;
        PersistentHashMap<Integer, FingerprintedZombie<Z>> cache = myCache;
        myCache = null;
        if (cache != null) {
            try {
                cache.close();
            }
            catch (IOException e) {
                LOG.warn("Cannot close grave " + myGraveName, e);
            }
        }
    }

    private @Nullable PersistentHashMap<Integer, FingerprintedZombie<Z>> getCache() {
        if (myClosed) {
            return null;
        }
        PersistentHashMap<Integer, FingerprintedZombie<Z>> cache = myCache;
        if (cache == null) {
            cache = createCache();
            if (cache == null) {
                myClosed = true;
            }
            myCache = cache;
        }
        return cache;
    }

    private @Nullable PersistentHashMap<Integer, FingerprintedZombie<Z>> createCache() {
        Path file = ProjectUtil.getProjectCachePath(myProject, NecropolisImpl.necropolisPath(), false).resolve(myGraveName).resolve(myGraveName);
        try {
            Files.createDirectories(file.getParent());
            return openCache(file);
        }
        catch (IOException e) {
            // the map is corrupted or has another spell level, the zombies are only a cache, start from an empty grave
            LOG.info("Grave " + myGraveName + " is recreated: " + e.getMessage());
            IOUtil.deleteAllFilesStartingWith(file);
            try {
                return openCache(file);
            }
            catch (IOException e2) {
                LOG.warn("Cannot open grave " + myGraveName, e2);
                return null;
            }
        }
    }

    private PersistentHashMap<Integer, FingerprintedZombie<Z>> openCache(Path file) throws IOException {
        return new PersistentHashMap<>(
            file,
            EnumeratorIntegerDescriptor.INSTANCE,
            new FingerprintedZombieImpl.Externalizer<>(myNecromancy),
            1024,
            myNecromancy.spellLevel()
        );
    }
}
