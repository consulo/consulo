// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.logging.Logger;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.MultiMap;
import consulo.util.lang.BeforeAfter;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.ProjectLevelVcsManager;
import consulo.versionControlSystem.change.*;
import consulo.versionControlSystem.history.VcsRevisionNumber;
import consulo.versionControlSystem.impl.internal.change.ui.ChangeListDeltaListener;
import consulo.versionControlSystem.util.VcsUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.status.FileStatus;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Holds the local change lists, and the index of every locally changed path.
 * <p>
 * Should work under the data lock of {@link ChangeListManagerImpl}.
 * Outside {@link ChangeListManagerImpl}, use {@link ChangeListManagerImpl#executeUnderReadActionDataLock}.
 */
public abstract sealed class ChangeListWorker permits ChangeListWorker.Main, ChangeListWorker.ForUpdate {
    private static final Logger LOG = Logger.getInstance(ChangeListWorker.class);
    protected final Project myProject;
    protected final DelayedNotificator myDelayedNotificator;

    protected boolean myChangeListsEnabled = true;

    protected final Set<ListData> myLists = new HashSet<>();
    protected ListData myDefault;

    protected final Map<Change, ListData> myChangeMappings = new HashMap<>();
    protected final Map<FilePath, PartialChangeTracker> myPartialChangeTrackers = new HashMap<>();

    public abstract ChangeListsIndexes getIdx();

    protected @Nullable Map<ListData, Set<Change>> myReadOnlyChangesCache = null;
    protected final AtomicBoolean myReadOnlyChangesCacheInvalidated = new AtomicBoolean(false);

    @SuppressWarnings("NullAway")
    private ChangeListWorker(Project project, DelayedNotificator delayedNotificator) {
        myProject = project;
        myDelayedNotificator = delayedNotificator;
    }

    protected Map<ListData, ListData> copyListsDataFrom(Collection<ListData> lists) {
        myLists.clear();
        myDefault = null;

        Map<ListData, ListData> listMapping = new HashMap<>();
        for (ListData oldList : lists) {
            ListData newList = new ListData(oldList);
            if (newList.isDefault && myDefault != null) {
                LOG.error("multiple default lists found when copy");
                newList.isDefault = false;
            }

            newList = putNewListData(newList);
            if (newList.isDefault) {
                myDefault = newList;
            }
            listMapping.put(oldList, newList);
        }

        ensureDefaultListExists();

        myReadOnlyChangesCache = null;

        return listMapping;
    }

    protected void ensureDefaultListExists() {
        if (myDefault != null) {
            return;
        }

        if (myLists.isEmpty()) {
            putNewListData(new ListData(null, LocalChangeList.getDefaultName()));
        }

        myDefault = myLists.iterator().next();
        myDefault.isDefault = true;
    }

    public LocalChangeList getDefaultList() {
        return toChangeList(myDefault);
    }

    public @Nullable LocalChangeList getChangeListByName(@Nullable String name) {
        if (name == null) {
            return null;
        }
        ListData data = getDataByName(name);
        return data != null ? toChangeList(data) : null;
    }

    public @Nullable LocalChangeList getChangeListById(@Nullable String id) {
        if (id == null) {
            return null;
        }
        ListData data = getDataById(id);
        return data != null ? toChangeList(data) : null;
    }

    public List<LocalChangeList> getChangeLists() {
        List<LocalChangeListImpl> lists = ContainerUtil.map(myLists, this::toChangeList);
        return Collections.unmodifiableList(ContainerUtil.sorted(lists, ChangesUtil.CHANGELIST_COMPARATOR));
    }

    List<LocalChangeListImpl> getChangeListsImpl() {
        List<LocalChangeListImpl> lists = ContainerUtil.map(myLists, this::toChangeList);
        return ContainerUtil.sorted(lists, ChangesUtil.CHANGELIST_COMPARATOR);
    }

    public int getChangeListsNumber() {
        return myLists.size();
    }

    public List<LocalChangeList> getAffectedLists(Collection<? extends Change> changes) {
        return Collections.unmodifiableList(ContainerUtil.map(getAffectedListsData(changes), this::toChangeList));
    }

    private List<ListData> getAffectedListsData(Collection<? extends Change> changes) {
        Set<ListData> result = new HashSet<>();

        for (Change change : changes) {
            ListData list = myChangeMappings.get(change);
            if (list != null) {
                result.add(list);
            }
            else {
                PartialChangeTracker tracker = getChangeTrackerFor(change);
                if (tracker != null) {
                    Set<ListData> affectedLists = getAffectedLists(tracker);
                    if (change instanceof ChangeListChange changeListChange) {
                        String changeListId = changeListChange.getChangeListId();
                        ContainerUtil.addIfNotNull(result, ContainerUtil.find(affectedLists, partialList -> partialList.id.equals(changeListId)));
                    }
                    else {
                        result.addAll(affectedLists);
                    }
                }
            }
        }

        return new ArrayList<>(result);
    }

    protected List<Change> getChangesIn(ListData data) {
        List<Change> changes = new ArrayList<>();

        for (Change change : getIdx().getChanges()) {
            ListData list = myChangeMappings.get(change);
            if (list != null) {
                if (list == data) {
                    changes.add(change);
                }
            }
            else {
                PartialChangeTracker tracker = getChangeTrackerFor(change);
                if (tracker != null && tracker.getAffectedChangeListsIds().contains(data.id)) {
                    changes.add(change);
                }
                else if (LOG.isDebugEnabled()) {
                    LOG.debug("Neither change list nor tracker found for the change: " + change);
                }
            }
        }

        return changes;
    }

    private Map<ListData, Set<Change>> getChangesMapping() {
        Map<ListData, Set<Change>> map = new HashMap<>();

        for (Change change : getIdx().getChanges()) {
            ListData list = myChangeMappings.get(change);
            if (list != null) {
                Set<Change> listChanges = map.computeIfAbsent(list, key -> new HashSet<>());

                AbstractVcs vcs = getIdx().getVcsFor(change);
                if (vcs != null && vcs.arePartialChangelistsSupported()) {
                    listChanges.add(toChangeListChange(change, list));
                }
                else {
                    listChanges.add(change);
                }
            }
            else {
                PartialChangeTracker tracker = getChangeTrackerFor(change);
                if (tracker != null) {
                    Set<ListData> lists = getAffectedLists(tracker);
                    for (ListData partialList : lists) {
                        Set<Change> listChanges = map.computeIfAbsent(partialList, key -> new HashSet<>());
                        listChanges.add(toChangeListChange(change, partialList));
                    }
                }
            }
        }

        return map;
    }

    public @Nullable String setDefaultList(String name) {
        if (!assertChangeListsEnabled()) {
            return null;
        }

        ListData newDefault = getDataByName(name);
        if (newDefault == null || newDefault.isDefault) {
            return null;
        }

        ListData oldDefault = myDefault;

        myDefault.isDefault = false;
        newDefault.isDefault = true;
        myDefault = newDefault;

        fireDefaultListChanged(oldDefault.id, newDefault.id);

        if (LOG.isDebugEnabled()) {
            LOG.debug(String.format("[setDefaultList %s] name: %s id: %s", logSuffix(), name, newDefault.id));
        }

        return oldDefault.name;
    }

    public boolean setReadOnly(String name, boolean value) {
        if (!assertChangeListsEnabled()) {
            return false;
        }

        ListData list = getDataByName(name);
        if (list == null) {
            return false;
        }

        list.isReadOnly = value;

        return true;
    }

    public boolean editName(String fromName, String toName) {
        if (!assertChangeListsEnabled()) {
            return false;
        }

        if (fromName.equals(toName)) {
            return false;
        }
        if (getDataByName(toName) != null) {
            return false;
        }

        ListData list = getDataByName(fromName);
        if (list == null || list.isReadOnly) {
            return false;
        }

        list.name = toName;

        return true;
    }

    public @Nullable String editComment(String name, String newComment) {
        if (!assertChangeListsEnabled()) {
            return null;
        }

        ListData list = getDataByName(name);
        if (list == null) {
            return null;
        }

        String oldComment = list.comment;
        if (!Objects.equals(oldComment, newComment)) {
            list.comment = newComment;
        }

        return oldComment;
    }

    public boolean editData(String name, @Nullable Object newData) {
        if (!assertChangeListsEnabled()) {
            return false;
        }

        ListData list = getDataByName(name);
        if (list == null) {
            return false;
        }

        list.data = newData;

        return true;
    }

    public LocalChangeList addChangeList(String name, @Nullable String description, @Nullable String id, @Nullable Object data) {
        ListData listData = addChangeListEntry(name, description, id, data);
        return toChangeList(listData);
    }

    protected ListData addChangeListEntry(String name, @Nullable String description, @Nullable String id, @Nullable Object data) {
        if (!assertChangeListsEnabled()) {
            return myDefault;
        }

        ListData existingList = getDataByName(name);
        if (existingList != null) {
            LOG.error("Attempt to create duplicate changelist " + name);
            return existingList;
        }

        ListData list = new ListData(id, name);
        list.comment = StringUtil.notNullize(description);
        list.data = data;

        list = putNewListData(list);

        if (LOG.isDebugEnabled()) {
            LOG.debug(String.format("[addChangeList %s] name: %s id: %s", logSuffix(), name, list.id));
        }

        return list;
    }

    public @Nullable List<Change> removeChangeList(String name) {
        if (!assertChangeListsEnabled()) {
            return null;
        }

        ListData removedList = getDataByName(name);
        if (removedList == null) {
            return null;
        }

        if (removedList.isDefault) {
            LOG.error("Cannot remove default changelist");
            return null;
        }

        List<Change> movedChanges = new ArrayList<>();
        myChangeMappings.replaceAll((change, list) -> {
            if (list == removedList) {
                movedChanges.add(change);
                return myDefault;
            }
            return list;
        });

        fireChangeListRemoved(removedList.id);
        myReadOnlyChangesCache = null;

        myLists.remove(removedList);

        if (LOG.isDebugEnabled()) {
            LOG.debug(String.format("[removeChangeList %s] name: %s id: %s", logSuffix(), name, removedList.id));
        }

        return movedChanges;
    }

    public @Nullable MultiMap<LocalChangeList, Change> moveChangesTo(String name, List<? extends Change> changes) {
        if (!assertChangeListsEnabled()) {
            return MultiMap.empty();
        }

        ListData targetList = getDataByName(name);
        if (targetList == null) {
            return null;
        }

        MultiMap<ListData, Change> result = new MultiMap<>();

        for (Change change : changes) {
            ListData list = myChangeMappings.get(change);
            if (list != null) {
                if (list != targetList) {
                    myChangeMappings.replace(change, targetList);

                    result.putValue(list, change);
                }
            }
            else {
                PartialChangeTracker tracker = getChangeTrackerFor(change);
                if (tracker != null) {
                    if (change instanceof ChangeListChange changeListChange) {
                        String fromListId = changeListChange.getChangeListId();
                        ListData fromList = getDataById(fromListId);

                        if (fromList != null && fromList != targetList) {
                            tracker.moveChanges(fromList.id, targetList.id);

                            result.putValue(fromList, change);
                        }
                    }
                    else {
                        Set<ListData> fromLists = getAffectedLists(tracker);
                        fromLists.remove(targetList);

                        if (!fromLists.isEmpty()) {
                            tracker.moveChangesTo(targetList.id);

                            for (ListData fromList : fromLists) {
                                result.putValue(fromList, change);
                            }
                        }
                    }
                }
            }
        }

        myReadOnlyChangesCache = null;

        MultiMap<LocalChangeList, Change> notifications = new MultiMap<>();
        for (Map.Entry<ListData, Collection<Change>> entry : result.entrySet()) {
            notifications.put(toChangeList(entry.getKey()), entry.getValue());
        }

        if (LOG.isDebugEnabled()) {
            LOG.debug(String.format("[moveChangesTo %s] name: %s id: %s, changes: %s", logSuffix(), targetList.name, targetList.id, changes));
        }

        return notifications;
    }

    public boolean areChangeListsEnabled() {
        return myChangeListsEnabled;
    }

    private boolean assertChangeListsEnabled() {
        if (myChangeListsEnabled) {
            return true;
        }
        LOG.error("Changelists are disabled, modification ignored", new Throwable());
        return false;
    }

    protected void fireDefaultListChanged(String oldDefaultId, String newDefaultId) {
        for (PartialChangeTracker tracker : myPartialChangeTrackers.values()) {
            tracker.defaultListChanged(oldDefaultId, newDefaultId);
        }
    }

    protected void fireChangeListRemoved(String listId) {
        for (PartialChangeTracker tracker : myPartialChangeTrackers.values()) {
            tracker.changeListRemoved(listId);
        }
    }

    protected @Nullable ListData removeChangeMapping(Change change) {
        ListData oldList = myChangeMappings.remove(change);
        myReadOnlyChangesCache = null;
        return oldList;
    }

    protected void putChangeMapping(Change change, ListData list) {
        myChangeMappings.put(change, list);
        myReadOnlyChangesCache = null;
    }

    protected ListData putNewListData(ListData list) {
        ListData listWithSameName = getDataByName(list.name);
        if (listWithSameName != null) {
            LOG.error(String.format("Attempt to create changelist with same name: %s - %s", list.name, list.id));
            return listWithSameName;
        }

        ListData listWithSameId = getDataById(list.id);
        if (listWithSameId != null) {
            LOG.error(String.format("Attempt to create changelist with same id: %s - %s", list.name, list.id));
            return listWithSameId;
        }

        myLists.add(list);
        return list;
    }

    protected ListData notNullList(@Nullable ListData listData) {
        if (listData == null) {
            LOG.error("ListData not found");
        }
        return ObjectUtil.notNull(listData, myDefault);
    }

    protected @Nullable ListData getDataById(String id) {
        return ContainerUtil.find(myLists, list -> list.id.equals(id));
    }

    protected @Nullable ListData getDataByName(String name) {
        return ContainerUtil.find(myLists, list -> list.name.equals(name));
    }

    protected @Nullable PartialChangeTracker getChangeTrackerFor(Change change) {
        if (!myChangeListsEnabled) {
            return null;
        }
        if (myPartialChangeTrackers.isEmpty()) {
            return null;
        }

        if (!getIdx().getChanges().contains(change)) {
            return null;
        }
        ContentRevision revision = change.getAfterRevision();
        if (revision == null) {
            return null;
        }
        return myPartialChangeTrackers.get(revision.getFile());
    }

    protected void repairUnknownTrackerList(String listId, PartialChangeTracker tracker) {
    }

    private Set<ListData> getAffectedLists(PartialChangeTracker tracker) {
        Set<ListData> data = new HashSet<>();
        for (String listId : tracker.getAffectedChangeListsIds()) {
            ListData partialList = getDataById(listId);
            if (partialList == null) {
                repairUnknownTrackerList(listId, tracker);
            }
            data.add(partialList != null ? partialList : myDefault);
        }
        return data;
    }

    protected LocalChangeListImpl toChangeList(ListData data) {
        Set<Change> cachedChanges = getCache().get(data);
        Set<Change> changes = cachedChanges != null ? Collections.unmodifiableSet(cachedChanges) : Collections.emptySet();

        return buildChangeListFrom(data)
            .setChangesCollection(changes)
            .build();
    }

    private Map<ListData, Set<Change>> getCache() {
        Map<ListData, Set<Change>> cache = myReadOnlyChangesCache;
        if (cache == null || myReadOnlyChangesCacheInvalidated.get()) {
            myReadOnlyChangesCacheInvalidated.set(false);
            cache = getChangesMapping();
            myReadOnlyChangesCache = cache;
        }

        return cache;
    }

    /**
     * Unlike {@link #toChangeList(ListData)}, will not populate {@link LocalChangeList#getChanges()}.
     */
    protected LocalChangeListImpl toLightChangeList(ListData data) {
        return buildChangeListFrom(data)
            .build();
    }

    private LocalChangeListImpl.Builder buildChangeListFrom(ListData data) {
        return new LocalChangeListImpl.Builder(myProject, data.name)
            .setId(data.id)
            .setComment(data.comment)
            .setData(data.data)
            .setDefault(data.isDefault)
            .setReadOnly(data.isReadOnly);
    }

    private static Change toChangeListChange(Change change, ListData list) {
        if (change.getClass() == Change.class) {
            return new ChangeListChange(change, list.name, list.id);
        }
        return change;
    }

    protected static final class ListData {
        public final String id;

        public String name;
        public String comment = "";
        public @Nullable Object data;

        public boolean isDefault = false;
        public boolean isReadOnly = false; // read-only lists cannot be removed or renamed

        ListData(@Nullable String id, String name) {
            this.id = id != null ? id : LocalChangeListImpl.generateChangelistId();
            this.name = name;
        }

        ListData(LocalChangeListImpl list) {
            this.id = list.getId();
            this.name = list.getName();
            this.comment = list.getComment();
            this.data = list.getData();
            this.isDefault = list.isDefault();
            this.isReadOnly = list.isReadOnly();
        }

        ListData(ListData list) {
            this.id = list.id;
            this.name = list.name;
            this.comment = list.comment;
            this.data = list.data;
            this.isDefault = list.isDefault;
            this.isReadOnly = list.isReadOnly;
        }
    }

    protected String logSuffix() {
        return "";
    }

    @Override
    public String toString() {
        String lists = StringUtil.join(myLists, list -> String.format("list: %s (%s) changes: %s", list.name, list.id,
            StringUtil.join(getChangesIn(list), ", ")), "\n");
        String trackers = StringUtil.join(myPartialChangeTrackers.entrySet(),
            (entry) -> entry.getKey() + " " + entry.getValue().getAffectedChangeListsIds(), ",");
        return String.format("ChangeListWorker{ default = %s, lists = {\n%s }\ntrackers = %s\n}", myDefault.id, lists, trackers);
    }

    public static final class Main extends ChangeListWorker {
        private volatile ChangeListsIndexes.Indexed myIdx = ChangeListsIndexes.EMPTY;

        public Main(Project project, DelayedNotificator delayedNotificator) {
            super(project, delayedNotificator);

            ensureDefaultListExists();
        }

        @Override
        public ChangeListsIndexes.Indexed getIdx() {
            return myIdx;
        }

        @Override
        protected void repairUnknownTrackerList(String listId, PartialChangeTracker tracker) {
            LOG.warn(String.format("Unknown changelist %s for file %s", listId, tracker));
            tracker.initChangeTracking(myDefault.id, ContainerUtil.map(myLists, list -> list.id), null);
        }

        /**
         * Called without external lock
         */
        public void notifyChangelistsChanged(FilePath path, List<String> beforeChangeListsIds, List<String> afterChangeListsIds) {
            myReadOnlyChangesCacheInvalidated.set(true);

            Set<String> removed = new HashSet<>(beforeChangeListsIds);
            afterChangeListsIds.forEach(removed::remove);
            Set<String> added = new HashSet<>(afterChangeListsIds);
            beforeChangeListsIds.forEach(added::remove);

            if (!removed.isEmpty() || !added.isEmpty()) {
                // We can't take CLM.LOCK here, so LocalChangeList will be created in delayed notificator itself
                myDelayedNotificator.changeListsForFileChanged(path, removed, added);
            }

            if (LOG.isDebugEnabled()) {
                LOG.debug(String.format("[notifyChangelistsChanged] path: %s, old lists: %s, new lists: %s", path,
                    beforeChangeListsIds, afterChangeListsIds), LOG.isTraceEnabled() ? new Throwable() : null);
            }
        }

        private @Nullable Change getChangeForAfterPath(FilePath filePath) {
            Change change = getIdx().getChange(filePath);
            if (change == null) {
                return null;
            }

            ContentRevision after = change.getAfterRevision();
            if (after != null && after.getFile().equals(filePath)) {
                return change;
            }
            return null;
        }

        private @Nullable FilePath findTrackerPath(PartialChangeTracker tracker) {
            Map.Entry<FilePath, PartialChangeTracker> entry =
                ContainerUtil.find(myPartialChangeTrackers.entrySet(), it -> it.getValue() == tracker);
            return entry != null ? entry.getKey() : null;
        }

        public void registerChangeTracker(FilePath filePath, PartialChangeTracker tracker) {
            if (myPartialChangeTrackers.containsKey(filePath)) {
                LOG.error(String.format("Attempt to register duplicate trackers: %s; old: %s; new: %s",
                    filePath, myPartialChangeTrackers.get(filePath), tracker));
                return;
            }

            FilePath registeredPath = findTrackerPath(tracker);
            if (registeredPath != null) {
                LOG.error(String.format("Attempt to register a tracker twice: %s; old path: %s; new path: %s",
                    tracker, registeredPath, filePath));
                return;
            }

            myPartialChangeTrackers.put(filePath, tracker);

            ListData oldList = null;
            Change change = getChangeForAfterPath(filePath);
            if (change != null) {
                oldList = removeChangeMapping(change);
            }

            tracker.initChangeTracking(myDefault.id, ContainerUtil.map(myLists, list -> list.id), oldList != null ? oldList.id : null);

            List<String> oldIds = oldList != null ? Collections.singletonList(oldList.id) : Collections.emptyList();
            notifyChangelistsChanged(filePath, oldIds, tracker.getAffectedChangeListsIds());

            if (LOG.isDebugEnabled()) {
                LOG.debug(String.format("[registerChangeTracker] path: %s, old list: %s", filePath, oldList != null ? oldList.id : "null"));
            }
        }

        private @Nullable ListData getDataByIdVerify(String id) {
            ListData list = super.getDataById(id);
            if (list == null) {
                LOG.error(String.format("Unknown changelist %s", id));
            }
            return list;
        }

        private ListData getMainList(PartialChangeTracker tracker) {
            List<String> changelistIds = tracker.getAffectedChangeListsIds();
            if (changelistIds.size() == 1) {
                ListData list = getDataByIdVerify(changelistIds.get(0));
                if (list != null) {
                    return list;
                }
            }
            return myDefault;
        }

        /**
         * Does nothing when the tracker is not registered.
         */
        public void unregisterChangeTracker(PartialChangeTracker tracker) {
            FilePath filePath = findTrackerPath(tracker);
            if (filePath == null) {
                return;
            }

            myPartialChangeTrackers.remove(filePath);

            ListData newList = null;
            Change change = getChangeForAfterPath(filePath);
            if (change != null) {
                newList = getMainList(tracker);
                putChangeMapping(change, newList);
            }

            List<String> newIds = newList != null ? Collections.singletonList(newList.id) : Collections.emptyList();
            notifyChangelistsChanged(filePath, tracker.getAffectedChangeListsIds(), newIds);

            if (LOG.isDebugEnabled()) {
                LOG.debug(String.format("[unregisterChangeTracker] path: %s, new list: %s, tracker lists: %s",
                    filePath, newList != null ? newList.id : "null", tracker.getAffectedChangeListsIds()));
            }
        }

        /**
         * Moves the registration of the tracker to the new path of its file. Does nothing when the tracker is not registered.
         */
        public void changeTrackerPath(PartialChangeTracker tracker, FilePath newFilePath) {
            FilePath oldFilePath = findTrackerPath(tracker);
            if (oldFilePath == null || oldFilePath.equals(newFilePath)) {
                return;
            }

            unregisterChangeTracker(tracker);
            registerChangeTracker(newFilePath, tracker);
        }

        public void setChangeListsEnabled(boolean enabled) {
            if (myChangeListsEnabled == enabled) {
                return;
            }

            LOG.debug("[setChangeListsEnabled] - " + enabled);
            if (enabled) {
                myChangeListsEnabled = true;
                enableChangeLists();
            }
            else {
                disableChangeLists();
                myChangeListsEnabled = false;
            }

            myDelayedNotificator.allChangeListsMappingsChanged();
            myDelayedNotificator.changeListAvailabilityChanged();
            LOG.debug("after [setChangeListsEnabled] - " + enabled);
        }

        private void disableChangeLists() {
            ListData fallbackList = getDataByName(LocalChangeList.getDefaultName());
            if (fallbackList == null) {
                fallbackList = putNewListData(new ListData(null, LocalChangeList.getDefaultName()));
            }

            LocalChangeList oldDefaultList = getDefaultList();

            String oldComment = editComment(fallbackList.name, "");
            boolean readOnlyChanged = setReadOnly(fallbackList.name, true);
            boolean dataChanged = editData(fallbackList.name, null);
            boolean defaultChanged = setDefaultList(fallbackList.name) != null;

            List<LocalChangeList> removedLists = new ArrayList<>();
            for (ListData list : new ArrayList<>(myLists)) {
                if (list.isDefault) {
                    continue;
                }
                removedLists.add(toChangeList(list));
                removeChangeList(list.name);
            }

            LocalChangeListImpl newList = toChangeList(fallbackList);
            if (!StringUtil.isEmpty(oldComment)) {
                myDelayedNotificator.changeListCommentChanged(newList, oldComment);
            }
            if (readOnlyChanged) {
                myDelayedNotificator.changeListChanged(newList);
            }
            if (dataChanged) {
                myDelayedNotificator.changeListDataChanged(newList);
            }
            if (defaultChanged) {
                myDelayedNotificator.defaultListChanged(oldDefaultList, newList, false);
            }

            for (LocalChangeList oldList : removedLists) {
                Collection<Change> movedChanges = oldList.getChanges();
                if (!movedChanges.isEmpty()) {
                    myDelayedNotificator.changesMoved(movedChanges, oldList, newList);
                }
                myDelayedNotificator.changeListRemoved(oldList);
            }
        }

        private void enableChangeLists() {
            LOG.assertTrue(myLists.size() == 1);
            boolean readOnlyChanged = setReadOnly(myDefault.name, false);

            LocalChangeListImpl newList = toChangeList(myDefault);
            if (readOnlyChanged) {
                myDelayedNotificator.changeListChanged(newList);
            }
        }

        private Map<ListData, ListData> doSetChangeLists(Collection<ListData> lists) {
            ListData oldDefault = myDefault;
            List<String> oldIds = ContainerUtil.map(myLists, list -> list.id);

            Map<ListData, ListData> listMapping = super.copyListsDataFrom(lists);

            if (!oldDefault.id.equals(myDefault.id)) {
                fireDefaultListChanged(oldDefault.id, myDefault.id);
            }

            Set<String> removedListIds = new HashSet<>(oldIds);
            for (ListData list : myLists) {
                removedListIds.remove(list.id);
            }

            for (String listId : removedListIds) {
                fireChangeListRemoved(listId);
            }

            return listMapping;
        }

        public void applyChangesFromUpdate(ChangeListWorker.ForUpdate updateWorker, ChangeListDeltaListener deltaListener) {
            assert myChangeListsEnabled == updateWorker.myChangeListsEnabled;
            Map<Change, ListData> oldChangeMappings = new HashMap<>(myChangeMappings);

            notifyPathsChanged(myIdx, updateWorker.myIdx, deltaListener);

            // Publish the index first: getChangeTrackerFor() looks the change up in it.
            myIdx = updateWorker.myIdx.toIndexed();
            myChangeMappings.clear();

            Map<ListData, ListData> listMapping = doSetChangeLists(updateWorker.myLists);

            for (Change change : myIdx.getChanges()) {
                PartialChangeTracker tracker = getChangeTrackerFor(change);
                if (tracker == null) {
                    ListData oldList = updateWorker.myChangeMappings.get(change);

                    ListData newList = null;
                    if (oldList == null) {
                        if (updateWorker.getChangeTrackerFor(change) == null) {
                            LOG.error("Change mapping not found");
                        }
                    }
                    else {
                        newList = listMapping.get(oldList);

                        if (newList == null) {
                            LOG.error("List mapping not found");
                        }
                    }

                    if (newList == null) {
                        ListData oldMappedList = oldChangeMappings.get(change);
                        if (oldMappedList != null) {
                            newList = getDataById(oldMappedList.id);
                        }
                    }
                    if (newList == null) {
                        newList = myDefault;
                    }

                    myChangeMappings.put(change, newList);
                }
            }

            myDelayedNotificator.allChangeListsMappingsChanged();

            if (LOG.isDebugEnabled()) {
                LOG.debug(String.format("[applyChangesFromUpdate] %s", this));
            }
        }

        private static void notifyPathsChanged(ChangeListsIndexes was, ChangeListsIndexes became, ChangeListDeltaListener deltaListener) {
            Set<BaseRevision> toRemove = new HashSet<>();
            Set<BaseRevision> toAdd = new HashSet<>();
            Set<BeforeAfter<BaseRevision>> toModify = new HashSet<>();
            was.getDelta(became, toRemove, toAdd, toModify);

            for (BaseRevision pair : toRemove) {
                deltaListener.removed(pair);
            }
            for (BaseRevision pair : toAdd) {
                deltaListener.added(pair);
            }
            for (BeforeAfter<BaseRevision> beforeAfter : toModify) {
                deltaListener.modified(beforeAfter.getBefore(), beforeAfter.getAfter());
            }
        }

        void setChangeLists(Collection<LocalChangeListImpl> lists) {
            if (!myChangeListsEnabled) {
                return;
            }

            ChangeListsIndexes.Mutable newIdx = new ChangeListsIndexes.Mutable();
            for (LocalChangeListImpl list : lists) {
                for (Change change : list.getChanges()) {
                    if (newIdx.getChanges().contains(change)) {
                        continue;
                    }

                    newIdx.changeAdded(change, null);
                }
            }

            // Publish the index first: getChangeTrackerFor() looks the change up in it.
            myIdx = newIdx.toIndexed();
            myChangeMappings.clear();

            doSetChangeLists(ContainerUtil.map(lists, ListData::new));

            for (LocalChangeListImpl list : lists) {
                ListData listData = notNullList(getDataByIdVerify(list.getId()));

                for (Change change : list.getChanges()) {
                    if (myChangeMappings.containsKey(change)) {
                        continue;
                    }

                    PartialChangeTracker tracker = getChangeTrackerFor(change);
                    if (tracker == null) {
                        myChangeMappings.put(change, listData);
                    }
                }
            }

            myDelayedNotificator.allChangeListsMappingsChanged();
        }

        /**
         * Returns a copy which a local changes update can fill.
         */
        public ChangeListWorker.ForUpdate copyForUpdate() {
            return new ForUpdate(this);
        }
    }

    /**
     * {@link PartialChangeTracker} here is a {@link PartialChangeTrackerDump}, so the refresh never touches a live tracker.
     */
    public static final class ForUpdate extends ChangeListWorker {
        private final ChangeListsIndexes.Mutable myIdx;
        private final ProjectLevelVcsManager myVcsManager;

        private final Map<String, Map<Change, Change>> myChangesBeforeUpdateMap = new HashMap<>();

        private static final String CONFLICT_CHANGELIST_ID = "";
        private final Map<FilePath, String> myListsForPathsBeforeUpdate = new HashMap<>();

        private final Set<String> myListsToDisappear = new HashSet<>();

        private final ChangeListManagerGateImpl myGate;

        private ForUpdate(ChangeListWorker worker) {
            super(worker.myProject, worker.myDelayedNotificator);
            myChangeListsEnabled = worker.myChangeListsEnabled;

            Map<ListData, ListData> listMapping = copyListsDataFrom(worker.myLists);

            worker.myChangeMappings.forEach((change, oldList) -> {
                ListData newList = notNullList(listMapping.get(oldList));
                myChangeMappings.put(change, newList);
            });

            for (Map.Entry<FilePath, PartialChangeTracker> entry : worker.myPartialChangeTrackers.entrySet()) {
                myPartialChangeTrackers.put(entry.getKey(), new PartialChangeTrackerDump(entry.getValue(), myDefault));
            }

            myIdx = worker.getIdx().toMutable();

            myVcsManager = ProjectLevelVcsManager.getInstance(worker.myProject);
            myGate = new ChangeListManagerGateImpl();
        }

        @Override
        public ChangeListsIndexes.Mutable getIdx() {
            return myIdx;
        }

        public ChangeListManagerGate getGate() {
            return myGate;
        }

        private Map<Change, Change> getChangesBeforeUpdate(String listId) {
            return myChangesBeforeUpdateMap.computeIfAbsent(listId, it -> new HashMap<>());
        }

        public void notifyStartProcessingChanges(@Nullable VcsModifiableDirtyScope scope) {
            myChangeMappings.forEach((change, list) -> {
                putPathBeforeUpdate(ChangesUtil.getBeforePath(change), list.id);
                putPathBeforeUpdate(ChangesUtil.getAfterPath(change), list.id);

                getChangesBeforeUpdate(list.id).put(change, change);
            });

            List<Change> removedChanges = removeChangesUnderScope(scope);

            // scope should be modified for correct moves tracking
            if (scope != null) {
                for (Change change : removedChanges) {
                    if (change.isMoved() || change.isRenamed()) {
                        scope.addDirtyFile(change.getBeforeRevision().getFile());
                        scope.addDirtyFile(change.getAfterRevision().getFile());
                    }
                }
            }

            myProject.getExtensionPoint(ChangeListChangeAssigner.class).forEach(extension -> {
                try {
                    extension.beforeChangesProcessing(scope);
                }
                catch (Throwable e) {
                    LOG.error(e);
                }
            });
        }

        private void putPathBeforeUpdate(@Nullable FilePath path, String listId) {
            if (path == null) {
                return;
            }

            String oldListId = myListsForPathsBeforeUpdate.get(path);
            if (CONFLICT_CHANGELIST_ID.equals(oldListId) || listId.equals(oldListId)) {
                return;
            }

            if (oldListId == null) {
                myListsForPathsBeforeUpdate.put(path, listId);
            }
            else {
                myListsForPathsBeforeUpdate.put(path, CONFLICT_CHANGELIST_ID);
            }
        }

        private @Nullable String guessChangeListByPaths(Change change) {
            FilePath bPath = ChangesUtil.getBeforePath(change);
            FilePath aPath = ChangesUtil.getAfterPath(change);

            String bListId = bPath != null ? myListsForPathsBeforeUpdate.get(bPath) : null;
            String aListId = aPath != null ? myListsForPathsBeforeUpdate.get(aPath) : null;
            if (CONFLICT_CHANGELIST_ID.equals(bListId) || CONFLICT_CHANGELIST_ID.equals(aListId)) {
                return null;
            }
            if (bListId == null && aListId == null) {
                return null;
            }
            if (bListId == null) {
                return aListId;
            }
            if (aListId == null) {
                return bListId;
            }
            return bListId.equals(aListId) ? bListId : null;
        }

        private List<Change> removeChangesUnderScope(@Nullable VcsDirtyScope scope) {
            if (LOG.isDebugEnabled()) {
                LOG.debug(String.format("Process scope: %s", scope));
            }

            List<Change> removed = new ArrayList<>();
            for (Change change : getIdx().getChanges()) {
                ContentRevision before = change.getBeforeRevision();
                ContentRevision after = change.getAfterRevision();
                boolean isUnderScope = scope == null ||
                    before != null && scope.belongsTo(before.getFile()) ||
                    after != null && scope.belongsTo(after.getFile()) ||
                    isNotUnderVcs(before) && isNotUnderVcs(after);
                if (isUnderScope) {
                    removed.add(change);
                }
                if (LOG.isDebugEnabled()) {
                    LOG.debug(String.format("under scope - %s, change - %s", isUnderScope, change));
                }
            }

            for (Change change : removed) {
                getIdx().changeRemoved(change);
                removeChangeMapping(change);
            }

            return removed;
        }

        private boolean isNotUnderVcs(@Nullable ContentRevision revision) {
            if (revision == null) {
                return true;
            }
            return myVcsManager.getVcsFor(revision.getFile()) == null;
        }

        public void notifyDoneProcessingChanges(DelayedNotificator dispatcher, @Nullable VcsDirtyScope scope) {
            List<ChangeList> changedLists = new ArrayList<>();
            Map<LocalChangeListImpl, List<Change>> removedChanges = new HashMap<>();
            Map<LocalChangeListImpl, List<Change>> addedChanges = new HashMap<>();
            for (ListData list : myLists) {
                List<Change> removed = new ArrayList<>();
                List<Change> added = new ArrayList<>();
                doneProcessingChanges(list, removed, added);

                LocalChangeListImpl changeList = toChangeList(list);
                if (!removed.isEmpty() || !added.isEmpty()) {
                    changedLists.add(changeList);
                }
                if (!removed.isEmpty()) {
                    removedChanges.put(changeList, removed);
                }
                if (!added.isEmpty()) {
                    addedChanges.put(changeList, added);
                }
            }
            removedChanges.forEach((changeList, changes) -> dispatcher.changesRemoved(changes, changeList));
            addedChanges.forEach((changeList, changes) -> dispatcher.changesAdded(changes, changeList));
            for (ChangeList changeList : changedLists) {
                dispatcher.changeListChanged(changeList);
            }

            for (String name : myListsToDisappear) {
                ListData list = getDataByName(name);
                if (list != null && getChangesIn(list).isEmpty() && !list.isReadOnly && !list.isDefault) {
                    removeChangeList(name);
                }
            }
            myListsToDisappear.clear();

            myChangesBeforeUpdateMap.clear();
            myListsForPathsBeforeUpdate.clear();

            myProject.getExtensionPoint(ChangeListChangeAssigner.class).forEach(extension -> {
                try {
                    extension.markChangesProcessed(scope);
                }
                catch (Throwable e) {
                    LOG.error(e);
                }
            });
        }

        private void doneProcessingChanges(ListData list, List<? super Change> removedChanges, List<? super Change> addedChanges) {
            Map<Change, Change> changesBeforeUpdate = getChangesBeforeUpdate(list.id);

            Set<Change> listChanges = new HashSet<>(getChangesIn(list));

            for (Change newChange : listChanges) {
                Change oldChange = findOldChange(changesBeforeUpdate, newChange);
                if (oldChange == null) {
                    addedChanges.add(newChange);
                }
            }

            Set<Change> removed = new HashSet<>(changesBeforeUpdate.keySet());
            removed.removeAll(listChanges);
            removedChanges.addAll(removed);
        }

        private static @Nullable Change findOldChange(Map<Change, Change> changesBeforeUpdate, Change newChange) {
            Change oldChange = changesBeforeUpdate.get(newChange);
            if (oldChange != null && sameBeforeRevision(oldChange, newChange) &&
                newChange.getFileStatus().equals(oldChange.getFileStatus())) {
                return oldChange;
            }
            return null;
        }

        private static boolean sameBeforeRevision(Change change1, Change change2) {
            ContentRevision b1 = change1.getBeforeRevision();
            ContentRevision b2 = change2.getBeforeRevision();
            if (b1 != null && b2 != null) {
                VcsRevisionNumber rn1 = b1.getRevisionNumber();
                VcsRevisionNumber rn2 = b2.getRevisionNumber();
                return rn1 != VcsRevisionNumber.NULL && rn2 != VcsRevisionNumber.NULL &&
                    b1.getClass() == b2.getClass() && rn1.compareTo(rn2) == 0;
            }
            return b1 == null && b2 == null;
        }

        public void finish() {
            checkForMultipleCopiesNotMove();
        }

        private void checkForMultipleCopiesNotMove() {
            MultiMap<FilePath, Change> moves = new MultiMap<>();

            for (Change change : getIdx().getChanges()) {
                if (change.isMoved() || change.isRenamed()) {
                    moves.putValue(change.getBeforeRevision().getFile(), change);
                }
            }
            for (FilePath filePath : moves.keySet()) {
                List<Change> copies = (List<Change>) moves.get(filePath);
                if (copies.size() == 1) {
                    continue;
                }
                copies.sort(CHANGES_AFTER_REVISION_COMPARATOR);
                for (int i = 0; i < (copies.size() - 1); i++) {
                    Change oldChange = copies.get(i);
                    Change newChange = new Change(null, oldChange.getAfterRevision());

                    AbstractVcs vcs = getIdx().getVcsFor(oldChange);

                    getIdx().changeRemoved(oldChange);
                    getIdx().changeAdded(newChange, vcs);

                    ListData list = removeChangeMapping(oldChange);
                    if (list != null) {
                        putChangeMapping(newChange, list);
                    }
                }
            }
        }

        private static final Comparator<Change> CHANGES_AFTER_REVISION_COMPARATOR = (o1, o2) -> {
            String s1 = o1.getAfterRevision().getFile().getPresentableUrl();
            String s2 = o2.getAfterRevision().getFile().getPresentableUrl();
            return Platform.current().fs().isCaseSensitive() ? s1.compareTo(s2) : s1.compareToIgnoreCase(s2);
        };

        public void addChangeToList(String name, Change change, @Nullable AbstractVcs vcs) {
            if (LOG.isDebugEnabled()) {
                LOG.debug(String.format("[addChangeToList] name: %s change: %s vcs: %s", name, ChangesUtil.getFilePath(change).getPath(),
                    vcs == null ? null : vcs.getName()));
            }

            ListData list = getDataByName(name);
            if (list != null) {
                addChangeToList(list, change, vcs);
            }
            else {
                LOG.error(String.format("Changelist not found: vcs - %s", vcs == null ? null : vcs.getName()));
                addChangeToCorrespondingList(change, vcs);
            }
        }

        public void addChangeToCorrespondingList(Change change, @Nullable AbstractVcs vcs) {
            ListData listData = guessListForChange(change);
            addChangeToList(listData, change, vcs);
        }

        private @Nullable ListData guessListForChange(Change change) {
            if (LOG.isDebugEnabled()) {
                String path = ChangesUtil.getFilePath(change).getPath();
                LOG.debug("[addChangeToCorrespondingList] for change " + path + " type: " + change.getType() +
                    " have before revision: " + (change.getBeforeRevision() != null));
            }

            for (ListData list : myLists) {
                Map<Change, Change> changesBeforeUpdate = getChangesBeforeUpdate(list.id);
                if (changesBeforeUpdate.containsKey(change)) {
                    LOG.debug("[addChangeToCorrespondingList] matched by change: ", list.id);
                    return list;
                }
            }

            String listId = guessChangeListByPaths(change);
            if (listId != null) {
                ListData list = getDataById(listId);
                if (list != null) {
                    LOG.debug("[addChangeToCorrespondingList] matched by paths: ", list.id);
                    return list;
                }
            }

            String assignedChangeListId = myProject.getExtensionPoint(ChangeListChangeAssigner.class).computeSafeIfAny(assigner -> {
                return assigner.getChangeListIdFor(change, myGate);
            });
            if (assignedChangeListId != null) {
                ListData list = getDataById(assignedChangeListId);
                if (list != null) {
                    LOG.debug("[addChangeToCorrespondingList] added to list from assigner: ", list.id);
                    return list;
                }
                else {
                    LOG.debug("[addChangeToCorrespondingList] failed to add to non-existent list from assigner: ", assignedChangeListId);
                }
            }

            ContentRevision revision = change.getAfterRevision();
            if (revision != null && myChangeListsEnabled && myPartialChangeTrackers.get(revision.getFile()) != null) {
                LOG.debug("[addChangeToCorrespondingList] partial tracker found");
                return null;
            }

            LOG.debug("[addChangeToCorrespondingList] added to default list " + myDefault.id);
            return myDefault;
        }

        private void addChangeToList(@Nullable ListData list, Change change, @Nullable AbstractVcs vcs) {
            if (getIdx().getChanges().contains(change)) {
                LOG.warn(String.format("Multiple equal changes added: %s", change));
                return;
            }

            getIdx().changeAdded(change, vcs);
            if (list != null) {
                putChangeMapping(change, list);
            }
            myReadOnlyChangesCache = null;
        }

        public void removeRegisteredChangeFor(FilePath filePath) {
            Change change = getIdx().getChange(filePath);
            if (change == null) {
                return;
            }

            getIdx().changeRemoved(change);
            removeChangeMapping(change);
        }

        private @Nullable LocalChangeList findChangeList(@Nullable String name) {
            if (name == null) {
                return null;
            }
            ListData data = getDataByName(name);
            if (data == null) {
                return null;
            }
            // Skip changes for performance reasons.
            // We're in the middle of filling lists with changes from VCS,
            // while each 'addChangeToList' call clears 'myReadOnlyChangesCache' cache.
            // Thus, a populating list with changes will re-build 'myReadOnlyChangesCache' for each invocation.
            return toLightChangeList(data);
        }

        private LocalChangeList addChangeList(String name, @Nullable String comment) {
            ListData data = addChangeListEntry(name, comment, null, null);
            return toLightChangeList(data);
        }

        public LocalChangeList findOrCreateList(String name, @Nullable String comment) {
            LocalChangeList list = findChangeList(name);
            if (list != null) {
                return list;
            }
            return addChangeList(name, comment);
        }

        @Override
        protected String logSuffix() {
            return "- updater";
        }

        private class ChangeListManagerGateImpl implements ChangeListManagerGate {
            @Override
            public List<LocalChangeList> getListsCopy() {
                return ForUpdate.this.getChangeLists();
            }

            @Override
            public @Nullable LocalChangeList findChangeList(@Nullable String name) {
                return ForUpdate.this.findChangeList(name);
            }

            @Override
            public LocalChangeList addChangeList(String name, @Nullable String comment) {
                return ForUpdate.this.addChangeList(name, comment);
            }

            @Override
            public LocalChangeList findOrCreateList(String name, @Nullable String comment) {
                return ForUpdate.this.findOrCreateList(name, comment);
            }

            @Override
            public void editComment(String name, @Nullable String comment) {
                ForUpdate.this.editComment(name, StringUtil.notNullize(comment));
            }

            @Override
            public void editName(String oldName, String newName) {
                ForUpdate.this.editName(oldName, newName);
            }

            @Override
            public void setListsToDisappear(Collection<String> names) {
                ForUpdate.this.myListsToDisappear.addAll(names);
            }

            @Override
            public FileStatus getStatus(VirtualFile file) {
                return getIdx().getStatus(VcsUtil.getFilePath(file));
            }

            @Deprecated
            @Override
            public FileStatus getStatus(File file) {
                return getIdx().getStatus(VcsUtil.getFilePath(file));
            }

            @Override
            public @Nullable FileStatus getStatus(FilePath filePath) {
                return getIdx().getStatus(filePath);
            }

            @Override
            public void setDefaultChangeList(String list) {
                ForUpdate.this.setDefaultList(list);
            }
        }
    }

    private static class PartialChangeTrackerDump implements PartialChangeTracker {
        private final Set<String> myChangeListsIds;
        private String myDefaultId;

        PartialChangeTrackerDump(PartialChangeTracker tracker, ListData defaultList) {
            myChangeListsIds = new HashSet<>(tracker.getAffectedChangeListsIds());
            myDefaultId = defaultList.id;
        }

        @Override
        public List<String> getAffectedChangeListsIds() {
            return new ArrayList<>(myChangeListsIds);
        }

        @Override
        public void initChangeTracking(String defaultId, List<String> changelistsId, @Nullable String fileChangelistIds) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void defaultListChanged(String oldListId, String newListId) {
            myDefaultId = newListId;
        }

        @Override
        public void changeListRemoved(String listId) {
            myChangeListsIds.remove(listId);
            if (myChangeListsIds.isEmpty()) {
                myChangeListsIds.add(myDefaultId);
            }
        }

        @Override
        public void moveChanges(String fromListId, String toListId) {
            if (myChangeListsIds.remove(fromListId)) {
                myChangeListsIds.add(toListId);
            }
        }

        @Override
        public void moveChangesTo(String toListId) {
            myChangeListsIds.clear();
            myChangeListsIds.add(toListId);
        }
    }

    public interface PartialChangeTracker {
        List<String> getAffectedChangeListsIds();

        void initChangeTracking(String defaultId, List<String> changelistsIds, @Nullable String fileChangelistId);

        void defaultListChanged(String oldListId, String newListId);

        void changeListRemoved(String listId);

        void moveChanges(String fromListId, String toListId);

        void moveChangesTo(String toListId);
    }
}
