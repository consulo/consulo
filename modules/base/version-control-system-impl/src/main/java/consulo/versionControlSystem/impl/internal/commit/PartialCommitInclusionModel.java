// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.impl.internal.commit;

import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.ThreeState;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.ChangeListChange;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.ui.BaseInclusionModel;
import consulo.versionControlSystem.impl.internal.change.ui.PartiallyExcludedFilesStateHolder;
import consulo.versionControlSystem.lineStatus.PartialChangesUtil;
import consulo.versionControlSystem.lineStatus.PartialLocalLineStatusTracker;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public class PartialCommitInclusionModel extends BaseInclusionModel implements Disposable {
    private final Project myProject;
    private Collection<LocalChangeList> myChangeLists = List.of();

    private final StateHolder myStateHolder;

    @RequiredUIAccess
    public PartialCommitInclusionModel(Project project) {
        myProject = project;
        myStateHolder = new StateHolder();
        Disposer.register(this, myStateHolder);
    }

    public Collection<LocalChangeList> getChangeLists() {
        return myChangeLists;
    }

    @RequiredUIAccess
    public void setChangeLists(Collection<LocalChangeList> changeLists) {
        myChangeLists = changeLists;
        myStateHolder.updateExclusionStates();
    }

    @Override
    public Set<Object> getInclusion() {
        return myStateHolder.getIncludedSet();
    }

    @Override
    public ThreeState getInclusionState(Object item) {
        return PartialChangesUtil.convertExclusionState(myStateHolder.getExclusionState(item));
    }

    @Override
    public boolean isInclusionEmpty() {
        return getInclusion().isEmpty();
    }

    @Override
    @RequiredUIAccess
    public void addInclusion(Collection<?> items) {
        myStateHolder.includeElements(new ArrayList<>(items));
    }

    @Override
    @RequiredUIAccess
    public void removeInclusion(Collection<?> items) {
        myStateHolder.excludeElements(new ArrayList<>(items));
    }

    @Override
    @RequiredUIAccess
    public void setInclusion(Collection<?> items) {
        myStateHolder.setIncludedElements(new ArrayList<>(items));
    }

    @Override
    @RequiredUIAccess
    public void retainInclusion(Collection<?> items) {
        myStateHolder.retainElements(new ArrayList<>(items));
    }

    @Override
    @RequiredUIAccess
    public void clearInclusion() {
        if (!getInclusion().isEmpty()) {
            setInclusion(Set.of());
        }
    }

    @Override
    public void dispose() {
    }

    private class StateHolder extends PartiallyExcludedFilesStateHolder<Object> {
        @RequiredUIAccess
        StateHolder() {
            super(myProject, ChangeListChange.HASHING_STRATEGY);
        }

        @Override
        protected Iterable<Object> getTrackableElements() {
            List<Object> result = new ArrayList<>();
            for (LocalChangeList changeList : myChangeLists) {
                result.addAll(changeList.getChanges());
            }
            return result;
        }

        @Override
        protected @Nullable String getChangeListId(Object element) {
            return element instanceof ChangeListChange change ? change.getChangeListId() : null;
        }

        @Override
        protected @Nullable Object findElementFor(PartialLocalLineStatusTracker tracker, String changeListId) {
            for (LocalChangeList changeList : myChangeLists) {
                if (changeList.getId().equals(changeListId)) {
                    for (Change change : changeList.getChanges()) {
                        if (Objects.equals(tracker.getVirtualFile(), PartialChangesUtil.getVirtualFile(change))) {
                            return change;
                        }
                    }
                    return null;
                }
            }
            return null;
        }

        @Override
        protected @Nullable PartialLocalLineStatusTracker findTrackerFor(Object element) {
            return element instanceof Change change ? PartialChangesUtil.getPartialTracker(myProject, change) : null;
        }

        @Override
        protected void fireInclusionChanged() {
            PartialCommitInclusionModel.this.fireInclusionChanged();
        }
    }
}
