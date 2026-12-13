// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.ui;

import consulo.application.Application;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.disposer.Disposable;
import consulo.project.Project;
import consulo.ui.ModalityState;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.HashingStrategy;
import consulo.util.collection.Maps;
import consulo.util.collection.Sets;
import consulo.versionControlSystem.impl.internal.LineStatusTrackerManager;
import consulo.versionControlSystem.impl.internal.LineStatusTrackerManagerListener;
import consulo.versionControlSystem.impl.internal.LocalLineStatusTrackerImpl;
import consulo.versionControlSystem.lineStatus.ExclusionState;
import consulo.versionControlSystem.lineStatus.PartialLocalLineStatusTracker;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public abstract class PartiallyExcludedFilesStateHolder<T> implements Disposable {
    private final HashingStrategy<T> myHashingStrategy;

    private final ReentrantReadWriteLock myLock = new ReentrantReadWriteLock();
    private final Set<T> myIncludedElements;
    private final Map<T, ExclusionState> myTrackerExclusionStates;

    /**
     * Cached result of {@link #getIncludedSet}. The inclusion is queried once per rendered tree node, so rebuilding the whole set
     * on every call is O(nodes * changes) and freezes the UI on large change sets. Guarded by {@link #myLock}; invalidated on every
     * mutation below.
     */
    private @Nullable Set<T> myIncludedSetCache;

    private final AtomicBoolean myUpdateScheduled = new AtomicBoolean();
    private volatile boolean myDisposed;

    @RequiredUIAccess
    public PartiallyExcludedFilesStateHolder(Project project, HashingStrategy<T> hashingStrategy) {
        myHashingStrategy = hashingStrategy;
        myIncludedElements = createElementsSet(List.of());
        myTrackerExclusionStates = Maps.newHashMap(hashingStrategy);

        new MyTrackerManagerListener().install(project);
    }

    private Set<T> createElementsSet(Collection<? extends T> elements) {
        Set<T> set = Sets.newHashSet(myHashingStrategy);
        set.addAll(elements);
        return set;
    }

    @Override
    public void dispose() {
        myDisposed = true;
    }

    protected abstract Iterable<T> getTrackableElements();

    protected abstract @Nullable String getChangeListId(T element);

    protected abstract @Nullable T findElementFor(PartialLocalLineStatusTracker tracker, String changeListId);

    protected abstract @Nullable PartialLocalLineStatusTracker findTrackerFor(T element);

    protected abstract void fireInclusionChanged();

    private void setExcludedFromCommit(PartialLocalLineStatusTracker tracker, T element, boolean isExcluded) {
        String changeListId = getChangeListId(element);
        if (changeListId != null) {
            tracker.setExcludedFromCommit(changeListId, isExcluded);
        }
    }

    private ExclusionState getExcludedFromCommitState(PartialLocalLineStatusTracker tracker, T element) {
        String changeListId = getChangeListId(element);
        return changeListId != null ? tracker.getExcludedFromCommitState(changeListId) : ExclusionState.NO_CHANGES;
    }

    private interface TrackerConsumer<T> {
        void accept(T element, PartialLocalLineStatusTracker tracker);
    }

    private void forEachTracker(TrackerConsumer<T> consumer) {
        for (T element : getTrackableElements()) {
            PartialLocalLineStatusTracker tracker = findTrackerFor(element);
            if (tracker != null) {
                consumer.accept(element, tracker);
            }
        }
    }

    private void scheduleExclusionStatesUpdate() {
        if (myDisposed || !myUpdateScheduled.compareAndSet(false, true)) {
            return;
        }
        AppExecutorUtil.getAppScheduledExecutorService().schedule(() -> Application.get().invokeLater(() -> {
            myUpdateScheduled.set(false);
            if (!myDisposed) {
                updateExclusionStates();
            }
        }, ModalityState.any()), 300, TimeUnit.MILLISECONDS);
    }

    private class MyTrackerListener implements PartialLocalLineStatusTracker.Listener {
        @Override
        public void onExcludedFromCommitChange(PartialLocalLineStatusTracker tracker) {
            scheduleExclusionStatesUpdate();
        }

        @Override
        public void onChangeListMarkerChange(PartialLocalLineStatusTracker tracker) {
            scheduleExclusionStatesUpdate();
        }
    }

    private class MyTrackerManagerListener implements LineStatusTrackerManagerListener {
        private final MyTrackerListener myTrackerListener = new MyTrackerListener();

        @RequiredUIAccess
        void install(Project project) {
            LineStatusTrackerManager manager = LineStatusTrackerManager.getInstanceImpl(project);
            manager.addTrackerListener(this, PartiallyExcludedFilesStateHolder.this);
            for (LocalLineStatusTrackerImpl tracker : manager.getTrackers()) {
                if (tracker instanceof PartialLocalLineStatusTracker partialTracker) {
                    partialTracker.addListener(myTrackerListener, PartiallyExcludedFilesStateHolder.this);
                }
            }
        }

        @Override
        @RequiredUIAccess
        public void onTrackerAdded(LocalLineStatusTrackerImpl tracker) {
            if (!(tracker instanceof PartialLocalLineStatusTracker partialTracker)) {
                return;
            }

            for (String changeListId : partialTracker.getAffectedChangeListsIds()) {
                T element = findElementFor(partialTracker, changeListId);
                if (element != null) {
                    setExcludedFromCommit(partialTracker, element, !myIncludedElements.contains(element));
                }
            }
            partialTracker.addListener(myTrackerListener, PartiallyExcludedFilesStateHolder.this);
        }

        @Override
        @RequiredUIAccess
        public void onTrackerRemoved(LocalLineStatusTrackerImpl tracker) {
            if (!(tracker instanceof PartialLocalLineStatusTracker partialTracker)) {
                return;
            }

            for (String changeListId : partialTracker.getAffectedChangeListsIds()) {
                T element = findElementFor(partialTracker, changeListId);
                if (element == null) {
                    continue;
                }

                ExclusionState exclusionState = getExcludedFromCommitState(partialTracker, element);

                myLock.writeLock().lock();
                try {
                    myTrackerExclusionStates.remove(element);
                    if (exclusionState != ExclusionState.NO_CHANGES) {
                        if (exclusionState != ExclusionState.ALL_EXCLUDED) {
                            myIncludedElements.add(element);
                        }
                        else {
                            myIncludedElements.remove(element);
                        }
                    }
                    myIncludedSetCache = null;
                }
                finally {
                    myLock.writeLock().unlock();
                }
            }

            scheduleExclusionStatesUpdate();
        }
    }

    public Set<T> getIncludedSet() {
        myLock.readLock().lock();
        try {
            Set<T> cache = myIncludedSetCache;
            if (cache != null) {
                return cache;
            }
        }
        finally {
            myLock.readLock().unlock();
        }
        myLock.writeLock().lock();
        try {
            // Double-checked under the write lock: another thread may have populated the cache between the two locks.
            Set<T> cache = myIncludedSetCache;
            if (cache != null) {
                return cache;
            }
            Set<T> set = createElementsSet(myIncludedElements);
            myTrackerExclusionStates.forEach((element, state) -> {
                if (state == ExclusionState.ALL_EXCLUDED) {
                    set.remove(element);
                }
                else {
                    set.add(element);
                }
            });
            Set<T> result = Collections.unmodifiableSet(set);
            myIncludedSetCache = result;
            return result;
        }
        finally {
            myLock.writeLock().unlock();
        }
    }

    public ExclusionState getExclusionState(T element) {
        myLock.readLock().lock();
        try {
            ExclusionState trackerState = myTrackerExclusionStates.get(element);
            if (trackerState != null) {
                return trackerState;
            }
            boolean isIncluded = myIncludedElements.contains(element);
            return isIncluded ? ExclusionState.ALL_INCLUDED : ExclusionState.ALL_EXCLUDED;
        }
        finally {
            myLock.readLock().unlock();
        }
    }

    @RequiredUIAccess
    public void updateExclusionStates() {
        Map<T, ExclusionState> newTrackerStates = computeTrackerExclusionStates();

        myLock.writeLock().lock();
        try {
            myTrackerExclusionStates.clear();
            myTrackerExclusionStates.putAll(newTrackerStates);
            myIncludedSetCache = null;
        }
        finally {
            myLock.writeLock().unlock();
        }

        fireInclusionChanged();
    }

    private Map<T, ExclusionState> computeTrackerExclusionStates() {
        Map<T, ExclusionState> result = Maps.newHashMap(myHashingStrategy);
        forEachTracker((element, tracker) -> {
            ExclusionState state = getExcludedFromCommitState(tracker, element);
            if (state != ExclusionState.NO_CHANGES) {
                result.put(element, state);
            }
        });
        return result;
    }

    private void replaceState(Runnable elementsUpdate) {
        Map<T, ExclusionState> newTrackerStates = computeTrackerExclusionStates();

        myLock.writeLock().lock();
        try {
            elementsUpdate.run();
            myTrackerExclusionStates.clear();
            myTrackerExclusionStates.putAll(newTrackerStates);
            myIncludedSetCache = null;
        }
        finally {
            myLock.writeLock().unlock();
        }

        fireInclusionChanged();
    }

    @RequiredUIAccess
    public void setIncludedElements(Collection<? extends T> elements) {
        Set<T> set = createElementsSet(elements);
        forEachTracker((element, tracker) -> setExcludedFromCommit(tracker, element, !set.contains(element)));

        replaceState(() -> {
            myIncludedElements.clear();
            myIncludedElements.addAll(elements);
        });
    }

    @RequiredUIAccess
    public void includeElements(Collection<? extends T> elements) {
        for (T element : elements) {
            PartialLocalLineStatusTracker tracker = findTrackerFor(element);
            if (tracker != null) {
                setExcludedFromCommit(tracker, element, false);
            }
        }

        replaceState(() -> myIncludedElements.addAll(elements));
    }

    @RequiredUIAccess
    public void excludeElements(Collection<? extends T> elements) {
        for (T element : elements) {
            PartialLocalLineStatusTracker tracker = findTrackerFor(element);
            if (tracker != null) {
                setExcludedFromCommit(tracker, element, true);
            }
        }

        replaceState(() -> {
            for (T element : elements) {
                myIncludedElements.remove(element);
            }
        });
    }

    @RequiredUIAccess
    public void retainElements(Collection<? extends T> elements) {
        Set<T> toRetain = createElementsSet(elements);

        forEachTracker((element, tracker) -> {
            if (!toRetain.contains(element)) {
                setExcludedFromCommit(tracker, element, true);
            }
        });

        replaceState(() -> myIncludedElements.retainAll(new ArrayList<>(toRetain)));
    }
}
