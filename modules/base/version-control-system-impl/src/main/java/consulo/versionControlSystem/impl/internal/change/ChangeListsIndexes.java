// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.logging.Logger;
import consulo.util.lang.BeforeAfter;
import consulo.util.lang.ThreeState;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.change.BaseRevision;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.ContentRevision;
import consulo.versionControlSystem.history.VcsRevisionNumber;
import consulo.virtualFileSystem.status.FileStatus;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public abstract class ChangeListsIndexes {
    private static final Logger LOG = Logger.getInstance(ChangeListsIndexes.class);

    /**
     * An index with no changed path. {@link ChangeListWorker.Main} starts from it.
     */
    public static final Indexed EMPTY = new Indexed();

    private final Map<FilePath, Data> myDataMap;
    private final Set<Change> myChanges;

    protected ChangeListsIndexes(Map<FilePath, Data> dataMap, Set<Change> changes) {
        myDataMap = dataMap;
        myChanges = changes;
    }

    public Set<Change> getChanges() {
        return myChanges;
    }

    public Set<FilePath> getAffectedPaths() {
        return myDataMap.keySet();
    }

    public @Nullable Change getChange(FilePath file) {
        Data data = myDataMap.get(file);
        return data != null ? data.change : null;
    }

    public @Nullable FileStatus getStatus(FilePath file) {
        Data data = myDataMap.get(file);
        return data != null ? data.status : null;
    }

    public @Nullable AbstractVcs getVcsFor(Change change) {
        AbstractVcs vcs = getVcsForRevision(change.getAfterRevision());
        if (vcs != null) {
            return vcs;
        }
        return getVcsForRevision(change.getBeforeRevision());
    }

    private @Nullable AbstractVcs getVcsForRevision(@Nullable ContentRevision revision) {
        if (revision == null) {
            return null;
        }
        Data data = myDataMap.get(revision.getFile());
        return data != null ? data.vcs : null;
    }

    /**
     * Collects every path that changed between this index and {@code newIndexes}.
     * <p>
     * A local changes refresh calls this method. It collects:
     * - a path that is new in the local changes
     * - a path that is no longer changed locally
     * - a path that stays changed, but got a new base revision, for example after an external update
     * <p>
     * {@link RemoteRevisionsCache} and the annotation listener consume the result.
     */
    public void getDelta(
        ChangeListsIndexes newIndexes,
        Set<? super BaseRevision> toRemove,
        Set<? super BaseRevision> toAdd,
        Set<? super BeforeAfter<BaseRevision>> toModify
    ) {
        Map<FilePath, Data> oldMap = myDataMap;
        Map<FilePath, Data> newMap = newIndexes.myDataMap;

        for (Map.Entry<FilePath, Data> entry : oldMap.entrySet()) {
            FilePath path = entry.getKey();
            Data oldData = entry.getValue();
            Data newData = newMap.get(path);

            if (newData != null) {
                if (!oldData.sameRevisions(newData)) {
                    toModify.add(new BeforeAfter<>(createBaseRevision(path, oldData), createBaseRevision(path, newData)));
                }
            }
            else {
                toRemove.add(createBaseRevision(path, oldData));
            }
        }

        for (Map.Entry<FilePath, Data> entry : newMap.entrySet()) {
            if (!oldMap.containsKey(entry.getKey())) {
                toAdd.add(createBaseRevision(entry.getKey(), entry.getValue()));
            }
        }
    }

    private static BaseRevision createBaseRevision(FilePath path, Data data) {
        return new BaseRevision(data.vcs != null ? data.vcs.getKeyInstanceMethod() : null, data.revision, path);
    }

    public Mutable toMutable() {
        return new Mutable(this);
    }

    public Indexed toIndexed() {
        return new Indexed(this);
    }

    /**
     * Immutable thread-safe index where changes are indexed with {@link AffectedPathSet} to allow optimized {@link #haveChangesUnder} queries
     */
    public static final class Indexed extends ChangeListsIndexes {
        private final AffectedPathSet myAffectedPathSet;

        private Indexed(Map<FilePath, Data> dataMap, Set<Change> changes) {
            super(dataMap, changes);
            myAffectedPathSet = new AffectedPathSet(dataMap.keySet());
        }

        public Indexed() {
            this(Map.of(), Set.of());
        }

        public Indexed(ChangeListsIndexes other) {
            this(Collections.unmodifiableMap(new HashMap<>(other.myDataMap)), Collections.unmodifiableSet(new HashSet<>(other.myChanges)));
        }

        /**
         * Reports whether a changed file exists under {@code path}.
         * <p>
         * {@link ThreeState#NO} - there are no changed files under this directory
         * {@link ThreeState#YES} - there are modified direct children of this directory
         * {@link ThreeState#UNSURE} - there are modified non-direct children of this directory
         */
        public ThreeState haveChangesUnder(FilePath path) {
            return myAffectedPathSet.haveChangesUnder(path);
        }
    }

    public static final class Mutable extends ChangeListsIndexes {
        private final Map<FilePath, Data> myMutableDataMap;
        private final Set<Change> myMutableChanges;

        private Mutable(Map<FilePath, Data> dataMap, Set<Change> changes) {
            super(dataMap, changes);
            myMutableDataMap = dataMap;
            myMutableChanges = changes;
        }

        public Mutable() {
            this(new HashMap<>(), new HashSet<>());
        }

        public Mutable(ChangeListsIndexes other) {
            this(new HashMap<>(other.myDataMap), new HashSet<>(other.myChanges));
        }

        public void changeAdded(Change change, @Nullable AbstractVcs key) {
            myMutableChanges.add(change);

            ContentRevision afterRevision = change.getAfterRevision();
            ContentRevision beforeRevision = change.getBeforeRevision();

            if (beforeRevision != null && afterRevision != null) {
                add(afterRevision.getFile(), change, change.getFileStatus(), key, beforeRevision.getRevisionNumber());

                if (!beforeRevision.getFile().equals(afterRevision.getFile())) {
                    add(beforeRevision.getFile(), change, FileStatus.DELETED, key, beforeRevision.getRevisionNumber());
                }
            }
            else if (afterRevision != null) {
                add(afterRevision.getFile(), change, change.getFileStatus(), key, VcsRevisionNumber.NULL);
            }
            else if (beforeRevision != null) {
                add(beforeRevision.getFile(), change, change.getFileStatus(), key, beforeRevision.getRevisionNumber());
            }
        }

        public void changeRemoved(Change change) {
            boolean wasRemoved = myMutableChanges.remove(change);
            if (LOG.isDebugEnabled() && !wasRemoved) {
                LOG.debug("Change wasn't removed: " + change);
            }

            ContentRevision afterRevision = change.getAfterRevision();
            ContentRevision beforeRevision = change.getBeforeRevision();

            if (afterRevision != null) {
                remove(afterRevision.getFile());
            }
            if (beforeRevision != null) {
                remove(beforeRevision.getFile());
            }
        }

        private void add(FilePath file, Change change, FileStatus status, @Nullable AbstractVcs key, VcsRevisionNumber number) {
            myMutableDataMap.put(file, new Data(status, change, key, number));
            if (LOG.isDebugEnabled()) {
                LOG.debug("Set status " + status + " for " + file);
            }
        }

        private void remove(FilePath file) {
            myMutableDataMap.remove(file);
            if (LOG.isDebugEnabled()) {
                LOG.debug("Clear status for " + file);
            }
        }
    }

    protected static final class Data {
        final FileStatus status;
        final Change change;
        final @Nullable AbstractVcs vcs;
        final VcsRevisionNumber revision;

        Data(FileStatus status, Change change, @Nullable AbstractVcs vcs, VcsRevisionNumber revision) {
            this.status = status;
            this.change = change;
            this.vcs = vcs;
            this.revision = revision;
        }

        boolean sameRevisions(Data data) {
            return vcs == data.vcs && Objects.equals(revision, data.revision);
        }
    }
}
