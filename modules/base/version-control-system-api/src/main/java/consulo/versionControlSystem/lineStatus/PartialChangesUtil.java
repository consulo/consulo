// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.lineStatus;

import consulo.application.Application;
import consulo.diff.util.Side;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.collection.MultiMap;
import consulo.util.lang.ThreeState;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.VcsException;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.ChangeListChange;
import consulo.versionControlSystem.change.ContentRevision;
import consulo.versionControlSystem.change.CurrentContentRevision;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.internal.ChangeListManagerEx;
import consulo.versionControlSystem.history.VcsRevisionNumber;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

public final class PartialChangesUtil {
    private static final Logger LOG = Logger.getInstance(PartialChangesUtil.class);

    private PartialChangesUtil() {
    }

    public static @Nullable PartialLocalLineStatusTracker getPartialTracker(Project project, Change change) {
        VirtualFile file = getVirtualFile(change);
        if (file == null) {
            return null;
        }
        return getPartialTracker(project, file);
    }

    public static @Nullable PartialLocalLineStatusTracker getPartialTracker(Project project, VirtualFile file) {
        LineStatusTrackerI tracker = LineStatusTrackerManagerI.getInstance(project).getLineStatusTracker(file);
        return tracker instanceof PartialLocalLineStatusTracker partialTracker ? partialTracker : null;
    }

    public static @Nullable VirtualFile getVirtualFile(Change change) {
        return change.getAfterRevision() instanceof CurrentContentRevision revision ? revision.getVirtualFile() : null;
    }

    public static List<Change> processPartialChanges(Project project,
                                                     Collection<Change> changes,
                                                     boolean executeOnEDT,
                                                     BiPredicate<? super List<ChangeListChange>, ? super PartialLocalLineStatusTracker> partialProcessor) {
        if (!LineStatusTrackerManagerI.getInstance(project).arePartialChangelistsEnabled() ||
            changes.stream().noneMatch(it -> it instanceof ChangeListChange)) {
            return new ArrayList<>(changes);
        }

        List<Change> otherChanges = new ArrayList<>();
        Runnable task = () -> {
            MultiMap<VirtualFile, ChangeListChange> partialChangesMap = new MultiMap<>();
            for (Change change : changes) {
                if (change instanceof ChangeListChange changeListChange) {
                    VirtualFile virtualFile = getVirtualFile(changeListChange);
                    if (virtualFile != null) {
                        partialChangesMap.putValue(virtualFile, changeListChange);
                    }
                    else {
                        otherChanges.add(changeListChange.getChange());
                    }
                }
                else {
                    otherChanges.add(change);
                }
            }

            LineStatusTrackerManagerI lstManager = LineStatusTrackerManagerI.getInstance(project);
            for (Map.Entry<VirtualFile, Collection<ChangeListChange>> entry : partialChangesMap.entrySet()) {
                List<ChangeListChange> partialChanges = new ArrayList<>(entry.getValue());
                Change actualChange = partialChanges.get(0).getChange();
                if (!(lstManager.getLineStatusTracker(entry.getKey()) instanceof PartialLocalLineStatusTracker tracker) ||
                    !partialProcessor.test(partialChanges, tracker)) {
                    otherChanges.add(actualChange);
                }
            }
        };

        Application application = Application.get();
        if (executeOnEDT && !application.isDispatchThread()) {
            application.invokeAndWait(task);
        }
        else {
            task.run();
        }
        return otherChanges;
    }

    public static void runUnderChangeList(Project project,
                                          @Nullable LocalChangeList targetChangeList,
                                          Runnable task) {
        computeUnderChangeList(project, targetChangeList, () -> {
            task.run();
            return null;
        });
    }

    public static <T> T computeUnderChangeList(Project project,
                                               @Nullable LocalChangeList targetChangeList,
                                               Supplier<T> task) {
        ChangeListManagerEx changeListManager = ChangeListManagerEx.getInstanceEx(project);
        LocalChangeList oldDefaultList = changeListManager.getDefaultChangeList();
        if (targetChangeList == null ||
            targetChangeList.equals(oldDefaultList) ||
            !changeListManager.areChangeListsEnabled()) {
            if (targetChangeList != null) {
                LOG.debug("Active changelist unchanged: " + targetChangeList.getName());
            }
            return task.get();
        }

        switchChangeList(changeListManager, targetChangeList, oldDefaultList);
        try {
            changeListManager.setIgnoreConflictModifications(true);
            return task.get();
        }
        finally {
            changeListManager.setIgnoreConflictModifications(false);
            restoreChangeList(changeListManager, targetChangeList, oldDefaultList);
        }
    }

    public static <T> T computeUnderChangeListSync(Project project,
                                                   @Nullable LocalChangeList targetChangeList,
                                                   Supplier<T> task) {
        ChangeListManagerEx changeListManager = ChangeListManagerEx.getInstanceEx(project);
        LocalChangeList oldDefaultList = changeListManager.getDefaultChangeList();
        if (targetChangeList == null ||
            targetChangeList.equals(oldDefaultList) ||
            !changeListManager.areChangeListsEnabled()) {
            if (targetChangeList != null) {
                LOG.debug("Active changelist unchanged: " + targetChangeList.getName());
            }
            return task.get();
        }

        waitForChangeListManagerUpdate(project);

        switchChangeList(changeListManager, targetChangeList, oldDefaultList);
        try {
            changeListManager.setIgnoreConflictModifications(true);
            return task.get();
        }
        finally {
            changeListManager.setIgnoreConflictModifications(false);
            waitForChangeListManagerUpdate(project);
            restoreChangeList(changeListManager, targetChangeList, oldDefaultList);
        }
    }

    private static void waitForChangeListManagerUpdate(Project project) {
        if (Application.get().isReadAccessAllowed()) {
            LOG.warn("Can't wait till changes are applied while holding read lock", new Throwable());
        }
        else {
            ChangeListManagerEx.getInstanceEx(project).waitForUpdate();
        }
    }

    private static void switchChangeList(ChangeListManagerEx clm,
                                         LocalChangeList targetChangeList,
                                         LocalChangeList oldDefaultList) {
        clm.setDefaultChangeList(targetChangeList, true);
        LOG.debug("Active changelist changed: " + oldDefaultList.getName() + " -> " + targetChangeList.getName());
    }

    private static void restoreChangeList(ChangeListManagerEx clm,
                                          LocalChangeList targetChangeList,
                                          LocalChangeList oldDefaultList) {
        LocalChangeList defaultChangeList = clm.getDefaultChangeList();
        if (defaultChangeList.getId().equals(targetChangeList.getId())) {
            clm.setDefaultChangeList(oldDefaultList, true);
            LOG.debug("Active changelist restored: " + targetChangeList.getName() + " -> " + oldDefaultList.getName());
        }
        else {
            LOG.warn(new Throwable("Active changelist was changed during the operation. " +
                "Expected: " + targetChangeList.getName() + " -> " + oldDefaultList.getName() + ", " +
                "actual default: " + defaultChangeList.getName()));
        }
    }

    public static ThreeState convertExclusionState(ExclusionState exclusionState) {
        return switch (exclusionState) {
            case ALL_INCLUDED -> ThreeState.YES;
            case ALL_EXCLUDED -> ThreeState.NO;
            default -> ThreeState.UNSURE;
        };
    }

    public static boolean isPartialChange(Change change) {
        return change.getAfterRevision() instanceof PartialContentRevision;
    }

    public static List<Change> wrapPartialChanges(Project project, List<Change> changes) {
        List<Change> result = new ArrayList<>(changes.size());
        for (Change change : changes) {
            Change wrapped = wrapPartialChangeIfNeeded(project, change);
            result.add(wrapped != null ? wrapped : change);
        }
        return result;
    }

    private static @Nullable Change wrapPartialChangeIfNeeded(Project project, Change change) {
        if (!(change instanceof ChangeListChange changeListChange)) {
            return null;
        }

        if (!(changeListChange.getAfterRevision() instanceof CurrentContentRevision afterRevision)) {
            return null;
        }

        PartialLocalLineStatusTracker tracker = getPartialTracker(project, changeListChange);
        if (tracker == null || !tracker.isOperational() || !tracker.hasPartialChangesToCommit()) {
            return null;
        }

        VirtualFile virtualFile = tracker.getVirtualFile();
        if (virtualFile == null) {
            return null;
        }

        PartialContentRevision partialAfterRevision =
            new PartialContentRevision(project, virtualFile, changeListChange.getChangeListId(), afterRevision);
        return ChangeListChange.replaceChangeContents(changeListChange, changeListChange.getBeforeRevision(), partialAfterRevision);
    }

    private static final class PartialContentRevision implements ContentRevision {
        private final Project myProject;
        private final VirtualFile myVirtualFile;
        private final String myChangeListId;
        private final ContentRevision myDelegate;

        private PartialContentRevision(Project project, VirtualFile virtualFile, String changeListId, ContentRevision delegate) {
            myProject = project;
            myVirtualFile = virtualFile;
            myChangeListId = changeListId;
            myDelegate = delegate;
        }

        @Override
        public FilePath getFile() {
            return myDelegate.getFile();
        }

        @Override
        public VcsRevisionNumber getRevisionNumber() {
            return myDelegate.getRevisionNumber();
        }

        @Override
        public @Nullable String getContent() throws VcsException {
            PartialLocalLineStatusTracker tracker = getPartialTracker(myProject, myVirtualFile);
            if (tracker != null && tracker.isOperational() && tracker.hasPartialChangesToCommit()) {
                String partialContent = tracker.getChangesToBeCommitted(Side.LEFT, List.of(myChangeListId), true);
                if (partialContent != null) {
                    return partialContent;
                }
                LOG.warn("PartialContentRevision - missing partial content for " + tracker);
            }
            return myDelegate.getContent();
        }
    }
}
