// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.ui;

import consulo.util.collection.HashingStrategy;
import consulo.util.collection.Sets;
import consulo.util.lang.ThreeState;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class DefaultInclusionModel extends BaseInclusionModel {
    private final @Nullable HashingStrategy<Object> myInclusionHashingStrategy;
    private final ReentrantReadWriteLock myLock = new ReentrantReadWriteLock();
    private final Set<Object> myInclusion;

    public DefaultInclusionModel() {
        this(null);
    }

    public DefaultInclusionModel(@Nullable HashingStrategy<Object> inclusionHashingStrategy) {
        myInclusionHashingStrategy = inclusionHashingStrategy;
        myInclusion = createSet();
    }

    private Set<Object> createSet() {
        return myInclusionHashingStrategy == null ? new HashSet<>() : Sets.newHashSet(myInclusionHashingStrategy);
    }

    @Override
    public Set<Object> getInclusion() {
        myLock.readLock().lock();
        try {
            Set<Object> set = createSet();
            set.addAll(myInclusion);
            return Collections.unmodifiableSet(set);
        }
        finally {
            myLock.readLock().unlock();
        }
    }

    @Override
    public ThreeState getInclusionState(Object item) {
        myLock.readLock().lock();
        try {
            return myInclusion.contains(item) ? ThreeState.YES : ThreeState.NO;
        }
        finally {
            myLock.readLock().unlock();
        }
    }

    @Override
    public boolean isInclusionEmpty() {
        myLock.readLock().lock();
        try {
            return myInclusion.isEmpty();
        }
        finally {
            myLock.readLock().unlock();
        }
    }

    @Override
    public void addInclusion(Collection<?> items) {
        boolean wasChanged;
        myLock.writeLock().lock();
        try {
            wasChanged = myInclusion.addAll(items);
        }
        finally {
            myLock.writeLock().unlock();
        }
        if (wasChanged) {
            fireInclusionChanged();
        }
    }

    @Override
    public void removeInclusion(Collection<?> items) {
        boolean wasChanged = false;
        myLock.writeLock().lock();
        try {
            for (Object item : items) {
                wasChanged |= myInclusion.remove(item);
            }
        }
        finally {
            myLock.writeLock().unlock();
        }
        if (wasChanged) {
            fireInclusionChanged();
        }
    }

    @Override
    public void setInclusion(Collection<?> items) {
        boolean wasChanged;
        myLock.writeLock().lock();
        try {
            Set<Object> oldInclusion = getInclusion();
            myInclusion.clear();
            myInclusion.addAll(items);
            wasChanged = !oldInclusion.equals(myInclusion);
        }
        finally {
            myLock.writeLock().unlock();
        }
        if (wasChanged) {
            fireInclusionChanged();
        }
    }

    @Override
    public void retainInclusion(Collection<?> items) {
        boolean wasChanged;
        myLock.writeLock().lock();
        try {
            wasChanged = myInclusion.retainAll(items);
        }
        finally {
            myLock.writeLock().unlock();
        }
        if (wasChanged) {
            fireInclusionChanged();
        }
    }

    @Override
    public void clearInclusion() {
        boolean wasChanged;
        myLock.writeLock().lock();
        try {
            if (!myInclusion.isEmpty()) {
                myInclusion.clear();
                wasChanged = true;
            }
            else {
                wasChanged = false;
            }
        }
        finally {
            myLock.writeLock().unlock();
        }
        if (wasChanged) {
            fireInclusionChanged();
        }
    }
}
