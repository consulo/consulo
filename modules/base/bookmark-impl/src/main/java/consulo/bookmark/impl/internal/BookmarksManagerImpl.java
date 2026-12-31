// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.

/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.bookmark.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ServiceImpl;
import consulo.application.ReadAction;
import consulo.bookmark.AbstractUrlFavoriteConverter;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarkProvider;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.FavoriteUrl;
import consulo.bookmark.FileBookmark;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.impl.internal.provider.FileBookmarkImpl;
import consulo.bookmark.impl.internal.provider.InvalidBookmark;
import consulo.bookmark.impl.internal.provider.LineBookmarkImpl;
import consulo.bookmark.impl.internal.provider.LineBookmarkProvider;
import consulo.bookmark.impl.internal.state.BookmarkState;
import consulo.bookmark.impl.internal.state.BookmarksViewState;
import consulo.bookmark.impl.internal.state.GroupState;
import consulo.bookmark.impl.internal.state.ManagerState;
import consulo.bookmark.impl.internal.ui.GroupCreateDialog;
import consulo.bookmark.impl.internal.ui.GroupSelectDialog;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.component.persist.PersistentStateComponentWithModificationTracker;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageButtonRole;
import consulo.ui.ex.util.Invoker;
import consulo.ui.ex.util.InvokerFactory;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

@Singleton
@ServiceImpl
@State(name = "BookmarksManager", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
public class BookmarksManagerImpl implements BookmarksManager, PersistentStateComponentWithModificationTracker<ManagerState> {
    private static final Logger LOG = Logger.getInstance(BookmarksManager.class);

    private final Project myProject;

    private final Invoker myInvoker;
    private final ModificationNotifier notifier;
    private final Map<Bookmark, InManagerInfo> allBookmarks = new LinkedHashMap<>();
    private final List<Group> allGroups = new ArrayList<>();
    private @Nullable Group myDefaultGroup;
    private boolean myStateLoaded;

    @Inject
    public BookmarksManagerImpl(Project project) {
        myProject = project;
        myInvoker = InvokerFactory.getInstance().forBackgroundThreadWithReadAction(project);
        notifier = new ModificationNotifier(project);
    }

    private void changeDefaultGroup(@Nullable Group group) {
        synchronized (notifier) {
            Group old = myDefaultGroup;
            if (old == group) {
                return; // nothing to change
            }
            if (group != null) {
                int index = allGroups.indexOf(group);
                if (index < 0) {
                    return; // group is not added
                }
                if (index > 0) {
                    moveGroup(index, 0); // rearrange groups
                }
            }
            myDefaultGroup = group;
            notifier.defaultGroupChanged(old, group);
        }
    }

    private boolean isGroupLineBookmarks() {
        return BookmarksViewStateComponent.getState(myProject).groupLineBookmarks;
    }

    private List<BookmarkProvider> getSortedProviders() {
        if (myProject.isDisposed()) {
            return List.of();
        }
        List<BookmarkProvider> providers = new ArrayList<>(myProject.getExtensionPoint(BookmarkProvider.class).getExtensionList());
        providers.sort(Comparator.comparingInt(BookmarkProvider::getWeight).reversed());
        return providers;
    }

    public List<BookmarkOccurrence> getSnapshot() {
        synchronized (notifier) {
            List<BookmarkOccurrence> snapshot = notifier.snapshot;
            if (snapshot == null) {
                snapshot = new ArrayList<>();
                notifier.snapshot = snapshot; // update cached snapshot
                for (Group group : allGroups) {
                    for (Bookmark bookmark : group.getBookmarks()) {
                        snapshot.add(new BookmarkOccurrence(group, bookmark, snapshot.size(), snapshot));
                    }
                }
            }
            return snapshot;
        }
    }

    @Override
    public long getStateModificationCount() {
        return notifier.getCount();
    }

    @Override
    public ManagerState getState() {
        ManagerState state = new ManagerState();
        synchronized (notifier) {
            for (Group group : allGroups) {
                state.groups.add(group.getState());
            }
        }
        return state;
    }

    private static BookmarkType getType(BookmarkState state) {
        for (BookmarkType type : BookmarkType.values()) {
            if (type.name().equals(state.type)) {
                return type;
            }
        }
        return BookmarkType.DEFAULT;
    }

    @Override
    public void loadState(ManagerState state) {
        myStateLoaded = true;
        for (GroupState it : state.groups) {
            Group group = addOrReuseGroup(it.name, it.isDefault);
            for (BookmarkState bookmark : it.bookmarks) {
                group.addLater(bookmark, getType(bookmark), bookmark.description);
            }
        }
    }

    @Override
    public void afterLoad(boolean first) {
        if (first && !myStateLoaded) {
            noStateLoaded();
        }
    }

    /**
     * Reads the bookmarks and the favorites as they were saved before, there is no other state then.
     */
    private void noStateLoaded() {
        Group group = addOrReuseGroup(myProject.getName(), null);
        LOG.info("no state loaded for new bookmarks");
        Element bookmarks = myProject.getInstance(LegacyBookmarks.class).take();
        if (bookmarks != null) {
            // the last added bookmark was saved first
            for (Element element : bookmarks.getChildren("bookmark").reversed()) {
                BookmarkState state = new BookmarkState();
                state.provider = LineBookmarkProvider.class.getName();
                state.attributes.put("url", element.getAttributeValue("url", ""));
                state.attributes.put("line", element.getAttributeValue("line", "-1"));
                String mnemonic = element.getAttributeValue("mnemonic", "");
                BookmarkType type = mnemonic.length() == 1 ? BookmarkType.get(mnemonic.charAt(0)) : BookmarkType.DEFAULT;
                String description = element.getAttributeValue("description", "");
                group.addLater(state, type, description.isEmpty() ? null : description);
            }
        }
        Element favorites = myProject.getInstance(LegacyFavorites.class).take();
        if (favorites != null) {
            for (Element list : favorites.getChildren("favorites_list")) {
                List<FavoriteUrl> urls = new ArrayList<>();
                collectFavorites(list, urls);
                // an empty list with the name of the project was there in every project
                if (!urls.isEmpty()) {
                    Group favoritesGroup = addOrReuseGroup(list.getAttributeValue("name", myProject.getName()), null);
                    for (FavoriteUrl url : urls) {
                        favoritesGroup.addLater(url, BookmarkType.DEFAULT, null);
                    }
                }
            }
        }
    }

    private static void collectFavorites(Element parent, List<FavoriteUrl> urls) {
        for (Element element : parent.getChildren("favorite_root")) {
            urls.add(new FavoriteUrl(
                element.getAttributeValue("type", ""),
                element.getAttributeValue("url", ""),
                element.getAttributeValue("module")
            ));
            collectFavorites(element, urls);
        }
    }

    private @Nullable Group findGroup(String name) {
        synchronized (notifier) {
            for (Group group : allGroups) {
                if (group.myName.equals(name)) {
                    return group;
                }
            }
            return null;
        }
    }

    @Override
    @RequiredReadAction
    public @Nullable Bookmark createBookmark(@Nullable Object context) {
        List<BookmarkProvider> providers = getSortedProviders();
        if (context instanceof BookmarkState state) {
            for (BookmarkProvider provider : providers) {
                if (provider.getClass().getName().equals(state.provider)) {
                    return provider.createBookmark(state.attributes);
                }
            }
            return null;
        }
        if (context instanceof FavoriteUrl url) {
            AbstractUrlFavoriteConverter converter = myProject.getExtensionPoint(AbstractUrlFavoriteConverter.class)
                .findFirstSafe(it -> it.getFavoriteTypeId().equals(url.type()));
            if (converter != null) {
                Object element = converter.createBookmarkContext(url.url(), url.moduleName());
                return element == null ? null : createBookmark(element);
            }
        }
        for (BookmarkProvider provider : providers) {
            Bookmark bookmark = provider.createBookmark(context);
            if (bookmark != null) {
                return bookmark;
            }
        }
        return null;
    }

    private static String createDescription(Bookmark bookmark) {
        String text = bookmark instanceof LineBookmark lineBookmark
            ? LineBookmarkProvider.readLineText(lineBookmark)
            : bookmark instanceof InvalidBookmark invalidBookmark ? invalidBookmark.getExpectedText() : null;
        return text == null ? "" : text.trim();
    }

    @Override
    public List<Bookmark> getBookmarks() {
        synchronized (notifier) {
            return List.copyOf(allBookmarks.keySet());
        }
    }

    @Override
    public @Nullable BookmarkGroup getDefaultGroup() {
        synchronized (notifier) {
            return myDefaultGroup;
        }
    }

    @Override
    public @Nullable BookmarkGroup getGroup(String name) {
        return findGroup(name);
    }

    @Override
    public List<BookmarkGroup> getGroups() {
        synchronized (notifier) {
            return List.copyOf(allGroups);
        }
    }

    @Override
    public List<BookmarkGroup> getGroups(Bookmark bookmark) {
        return List.copyOf(findGroups(bookmark));
    }

    private List<Group> findGroups(Bookmark bookmark) {
        synchronized (notifier) {
            InManagerInfo info = allBookmarks.get(bookmark);
            if (info == null) {
                return List.of();
            }
            List<Group> groups = new ArrayList<>(allGroups);
            groups.retainAll(info.groups);
            return groups;
        }
    }

    @Override
    public @Nullable BookmarkGroup addGroup(String name, boolean isDefault) {
        if (name.isBlank()) {
            return null;
        }
        Group group;
        synchronized (notifier) {
            if (findGroup(name) != null) {
                return null;
            }
            group = createGroup(name, isDefault, true);
        }
        notifier.selectLater(view -> view.select(group));
        return group;
    }

    private Group addOrReuseGroup(String name, @Nullable Boolean isDefaultState) {
        synchronized (notifier) {
            Group group = findGroup(name);
            if (group == null) {
                return createGroup(name, isDefaultState != null && isDefaultState, false);
            }
            if (isDefaultState != null) {
                group.setDefault(isDefaultState);
            }
            return group;
        }
    }

    private Group createGroup(String name, boolean isDefault, boolean asFirst) {
        Group group = new Group(name);
        int index;
        if (isDefault) {
            index = 0;
        }
        else if (!asFirst) {
            index = allGroups.size();
        }
        else if (myDefaultGroup == null) {
            index = 0;
        }
        else {
            index = Math.min(allGroups.size(), 1);
        }
        addGroupTo(index, group);
        group.setDefault(isDefault);
        return group;
    }

    @Override
    public @Nullable Bookmark getBookmark(BookmarkType type) {
        synchronized (notifier) {
            InManagerInfo info = findInfo(type);
            return info == null ? null : info.bookmark;
        }
    }

    private @Nullable InManagerInfo findInfo(BookmarkType type) {
        if (type != BookmarkType.DEFAULT) {
            for (InManagerInfo info : allBookmarks.values()) {
                if (info.type == type) {
                    return info;
                }
            }
        }
        return null;
    }

    @Override
    public Set<BookmarkType> getAssignedTypes() {
        synchronized (notifier) {
            Set<BookmarkType> types = EnumSet.noneOf(BookmarkType.class);
            for (InManagerInfo info : allBookmarks.values()) {
                types.add(info.type);
            }
            types.remove(BookmarkType.DEFAULT);
            return types;
        }
    }

    @Override
    public @Nullable BookmarkType getType(Bookmark bookmark) {
        synchronized (notifier) {
            InManagerInfo info = allBookmarks.get(bookmark);
            return info == null ? null : info.type;
        }
    }

    @Override
    public void setType(Bookmark bookmark, BookmarkType type) {
        whenCanRewriteType(type, bookmark, () -> {
            synchronized (notifier) {
                InManagerInfo info = allBookmarks.get(bookmark);
                if (info == null || info.type == type) {
                    return;
                }
                rewriteType(type, bookmark);
                info.changeType(type);
            }
        });
    }

    @Override
    public void toggle(Bookmark bookmark, BookmarkType type) {
        BookmarkType current = getType(bookmark);
        if (current == null) {
            add(bookmark, type);
        }
        else if (current != type) {
            setType(bookmark, type);
        }
        else {
            remove(bookmark);
        }
    }

    @Override
    public void add(Bookmark bookmark, BookmarkType type) {
        synchronized (notifier) {
            // if all groups are removed we should add default group
            if (allGroups.isEmpty()) {
                addOrReuseGroup(myProject.getName(), null);
            }
        }
        List<Group> groups = findGroupsToAdd(bookmark);
        if (groups == null) {
            return;
        }
        chooseGroupToAdd(groups, group -> group.add(bookmark, type, bookmark.prepareDefaultDescription()));
    }

    private @Nullable List<Group> findGroupsToAdd(Bookmark bookmark) {
        synchronized (notifier) {
            InManagerInfo info = allBookmarks.get(bookmark);
            if (info == null) {
                return myDefaultGroup != null ? List.of(myDefaultGroup) : List.copyOf(allGroups);
            }
            if (bookmark instanceof LineBookmark) {
                return null;
            }
            List<Group> groups = new ArrayList<>(allGroups);
            groups.removeAll(info.groups);
            return groups;
        }
    }

    private void chooseGroupToAdd(List<Group> groups, Consumer<BookmarkGroup> addHandler) {
        if (groups.size() == 1) {
            addHandler.accept(groups.getFirst());
            return;
        }

        myProject.getUIAccess().give(() -> {
            CompletableFuture<BookmarkGroup> group = groups.isEmpty()
                ? new GroupCreateDialog(myProject, null, this).showAndGetGroup(true)
                : new GroupSelectDialog(myProject, null, this, groups).showAndGetGroup(true);
            group.thenAccept(addHandler);
        });
    }

    @Override
    public void remove(Bookmark bookmark) {
        List<Group> groups = findGroups(bookmark);
        if (groups.size() == 1) {
            Removed removed = removeFromGroup(groups.getFirst(), bookmark);
            if (removed != null) {
                removeMemorialsOf(removed.info().bookmark, null);
            }
        }
        // a bookmark which is in several groups is removed from one of them in the window
    }

    private void removeFromAllGroups(Bookmark bookmark) {
        synchronized (notifier) {
            for (Group group : findGroups(bookmark)) {
                removeFromGroup(group, bookmark);
            }
        }
    }

    private void removeMemorialsOf(Bookmark bookmark, @Nullable Bookmark except) {
        String key = bookmark instanceof LineBookmarkImpl lineBookmark
            ? lineBookmark.getMemorialKey()
            : bookmark instanceof InvalidBookmark invalidBookmark ? invalidBookmark.getRestoredMemorialKey() : null;
        if (key == null) {
            return;
        }
        synchronized (notifier) {
            if (allBookmarks.containsKey(bookmark)) {
                return;
            }
            for (Bookmark it : getBookmarks()) {
                if (it instanceof InvalidBookmark memorial
                    && memorial.isMemorial()
                    && key.equals(memorial.getMemorialKey())
                    && !it.equals(except)) {
                    removeFromAllGroups(it);
                }
            }
        }
    }

    private record Removed(InManagerInfo info, @Nullable InGroupInfo groupInfo) {
    }

    private @Nullable Removed removeFromGroup(Group group, Bookmark bookmark) {
        synchronized (notifier) {
            InManagerInfo info = allBookmarks.get(bookmark);
            if (info == null || !info.groups.remove(group)) {
                return null;
            }
            boolean removed = info.groups.isEmpty();
            if (removed) {
                allBookmarks.remove(bookmark);
            }
            Removed result = new Removed(info, group.removeInfo(bookmark));
            info.bookmarkRemoved(group, removed);
            return result;
        }
    }

    @Override
    public void remove() {
        synchronized (notifier) {
            while (!allGroups.isEmpty()) {
                allGroups.getFirst().remove();
            }
        }
    }

    private boolean canRewriteType(BookmarkType type, Bookmark allowed) {
        if (BookmarksViewStateComponent.getState(myProject).rewriteBookmarkType) {
            return true;
        }
        Bookmark bookmark = getBookmark(type);
        return bookmark == null || bookmark.equals(allowed);
    }

    /**
     * Asks the user when the type belongs to another bookmark.
     *
     * @return whether the action is run already
     */
    private boolean whenCanRewriteType(BookmarkType type, Bookmark allowed, Runnable action) {
        if (canRewriteType(type, allowed)) {
            action.run();
            return true;
        }
        myProject.getUIAccess().give(() -> {
            Bookmark bookmark = getBookmark(type);
            LocalizeValue text = bookmark instanceof LineBookmark lineBookmark
                ? BookmarkLocalize.bookmarkTypeConfirmationLineBookmark(
                    type.getMnemonic(), lineBookmark.getFile().getPresentableName(), lineBookmark.getLine() + 1)
                : bookmark instanceof FileBookmark fileBookmark
                    ? BookmarkLocalize.bookmarkTypeConfirmationFileBookmark(type.getMnemonic(), fileBookmark.getFile().getPresentableName())
                    : BookmarkLocalize.bookmarkTypeConfirmationBookmark(type.getMnemonic());
            BookmarksViewState state = BookmarksViewStateComponent.getState(myProject);
            MessageBoxBuilder.<Boolean>create()
                .id("bookmark.rewrite.type")
                .asWarning()
                .title(BookmarkLocalize.bookmarkTypeConfirmationTitle())
                .text(text)
                .button(MessageButtonRole.YES, BookmarkLocalize.bookmarkTypeConfirmationButton(), true)
                .asDefaultButton()
                .button(MessageButtonRole.CANCEL, CommonLocalize.buttonCancel(), false)
                .asExitButton()
                .remember(new BookmarkRemember(() -> state.rewriteBookmarkType, () -> state.rewriteBookmarkType = true))
                .showAsync(myProject)
                .whenComplete((rewrite, error) -> {
                    if (Boolean.TRUE.equals(rewrite)) {
                        action.run();
                    }
                });
        });
        return false;
    }

    private void rewriteType(BookmarkType type, Bookmark allowed) {
        synchronized (notifier) {
            InManagerInfo info = findInfo(type);
            if (info == null || info.bookmark.equals(allowed)) {
                return;
            }
            if (info.bookmark instanceof LineBookmark
                || info.bookmark instanceof InvalidBookmark invalidBookmark && invalidBookmark.getLine() >= 0) {
                removeFromAllGroups(info.bookmark);
            }
            else {
                info.changeType(BookmarkType.DEFAULT);
            }
            removeMemorialsOf(info.bookmark, allowed);
        }
    }

    public void sort(BookmarkGroup group) {
        if (group instanceof Group it) {
            it.sortLater();
        }
    }

    private void addGroupTo(int index, Group group) {
        allGroups.add(index, group);
        notifier.groupAdded(group);
    }

    private Group removeGroupFrom(int index) {
        Group group = allGroups.remove(index);
        notifier.groupRemoved(group);
        return group;
    }

    private void moveGroup(int fromIndex, int toIndex) {
        addGroupTo(toIndex, removeGroupFrom(fromIndex));
    }

    public void move(BookmarkGroup group, BookmarkGroup anchor) {
        synchronized (notifier) {
            if (group == myDefaultGroup || anchor == myDefaultGroup) {
                return; // cannot move default group
            }
            int fromIndex = allGroups.indexOf(group);
            if (fromIndex < 0) {
                return; // first group does not exist
            }
            int toIndex = allGroups.indexOf(anchor);
            if (toIndex < 0 || toIndex == fromIndex) {
                return; // second group does not exist or equal the first one
            }
            moveGroup(fromIndex, toIndex);
        }
    }

    public void move(BookmarkGroup group, Bookmark bookmark, Bookmark anchor) {
        if (group instanceof Group it) {
            it.move(bookmark, anchor);
        }
    }

    @Override
    public void update(Map<Bookmark, @Nullable Bookmark> updates) {
        Map<Bookmark, @Nullable Bookmark> map = new HashMap<>(updates);
        while (!map.isEmpty()) {
            int size = map.size();
            Iterator<Map.Entry<Bookmark, @Nullable Bookmark>> iterator = map.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<Bookmark, @Nullable Bookmark> entry = iterator.next();
                Bookmark value = entry.getValue();
                if (value == null) {
                    removeFromAllGroups(entry.getKey());
                    iterator.remove();
                }
                else if (updateInAllGroups(entry.getKey(), value, map)) {
                    iterator.remove();
                }
            }
            if (map.size() == size) {
                break;
            }
        }
    }

    private boolean updateInAllGroups(Bookmark old, Bookmark updated, Map<Bookmark, @Nullable Bookmark> updatesMap) {
        synchronized (notifier) {
            InManagerInfo oldInfo = allBookmarks.get(old);
            if (oldInfo == null) {
                return true;
            }
            InManagerInfo existingInfo = allBookmarks.get(updated);
            if (existingInfo != null && existingInfo != oldInfo) {
                if (updatesMap.containsKey(existingInfo.bookmark)) {
                    return false;
                }
                mergeBookmarkIntoExisting(oldInfo, existingInfo);
            }
            else {
                replaceBookmarkInAllGroups(oldInfo, old, updated);
            }
            return true;
        }
    }

    private void mergeBookmarkIntoExisting(InManagerInfo oldInfo, InManagerInfo existingInfo) {
        Iterator<Group> oldIterator = oldInfo.groups.iterator();
        while (oldIterator.hasNext()) {
            Group group = oldIterator.next();
            boolean groupContainsNew = group.indexOf(existingInfo.bookmark) >= 0;

            if (groupContainsNew) {
                group.removeInfo(oldInfo.bookmark);
            }
            else if (group.updateInfo(oldInfo.bookmark, existingInfo.bookmark) && !existingInfo.groups.contains(group)) {
                boolean initial = existingInfo.groups.isEmpty();
                existingInfo.groups.add(group);
                existingInfo.bookmarkAdded(group, initial);
            }

            oldIterator.remove();
            oldInfo.bookmarkRemoved(group, !oldIterator.hasNext());
        }
        allBookmarks.remove(oldInfo.bookmark);
    }

    private void replaceBookmarkInAllGroups(InManagerInfo oldInfo, Bookmark old, Bookmark updated) {
        allBookmarks.remove(old);
        InManagerInfo newInfo = new InManagerInfo(updated, oldInfo.type);

        Iterator<Group> oldIterator = oldInfo.groups.iterator();
        while (oldIterator.hasNext()) {
            Group group = oldIterator.next();
            if (group.updateInfo(old, updated)) {
                newInfo.groups.add(group);
            }
            oldIterator.remove();
            oldInfo.bookmarkRemoved(group, !oldIterator.hasNext());
        }

        if (!newInfo.groups.isEmpty()) {
            allBookmarks.put(updated, newInfo);
            boolean initial = true;
            for (Group group : newInfo.groups) {
                newInfo.bookmarkAdded(group, initial);
                initial = false;
            }
        }
    }

    private boolean contains(BookmarkGroup group) {
        return group instanceof Group && allGroups.contains(group);
    }

    private boolean canDragOccurrenceInto(BookmarkGroup to, BookmarkOccurrence occurrence) {
        if (!(to instanceof Group) || !(occurrence.getGroup() instanceof Group from)) {
            return false;
        }
        InManagerInfo info = allBookmarks.get(occurrence.getBookmark());
        if (info == null) {
            return isGroupLineBookmarks(); // fake file node
        }
        return info.groups.contains(from) && (from == to || !info.groups.contains(to));
    }

    public boolean canDragInto(BookmarkGroup group, List<BookmarkOccurrence> occurrences) {
        synchronized (notifier) {
            return contains(group) && occurrences.stream().allMatch(it -> canDragOccurrenceInto(group, it));
        }
    }

    public boolean dragInto(BookmarkGroup group, List<BookmarkOccurrence> occurrences) {
        synchronized (notifier) {
            return canDragInto(group, occurrences) && drag((Group) group, occurrences, it -> 0);
        }
    }

    public boolean canDrag(boolean above, BookmarkOccurrence occurrence, List<BookmarkOccurrence> occurrences) {
        synchronized (notifier) {
            if (!contains(occurrence.getGroup())) {
                return false;
            }
            if (!occurrences.stream().allMatch(it -> !it.equals(occurrence) && canDragOccurrenceInto(occurrence.getGroup(), it))) {
                return false;
            }
            if (!isGroupLineBookmarks()) {
                return true;
            }
            if (!above) {
                VirtualFile file = getFileGrouping(occurrence.getBookmark());
                if (file != null && occurrences.stream().allMatch(it -> isLineGrouping(it.getBookmark(), file))) {
                    return true;
                }
            }
            VirtualFile file = getLineGrouping(occurrence.getBookmark());
            if (file != null) {
                return occurrences.stream().allMatch(it -> isLineGrouping(it.getBookmark(), file));
            }
            return occurrences.stream().noneMatch(it -> it.getBookmark() instanceof LineBookmarkImpl);
        }
    }

    public boolean drag(boolean above, BookmarkOccurrence occurrence, List<BookmarkOccurrence> occurrences) {
        synchronized (notifier) {
            return canDrag(above, occurrence, occurrences) && drag((Group) occurrence.getGroup(), occurrences, it -> {
                int index = it.indexWithGrouping(occurrence.getBookmark());
                return index < 0 || above ? index : index + 1;
            });
        }
    }

    public boolean canDrag(boolean above, BookmarkGroup group, List<BookmarkGroup> groups) {
        synchronized (notifier) {
            return (!above || group != myDefaultGroup)
                && contains(group)
                && groups.stream().allMatch(it -> it != myDefaultGroup && it != group && contains(it));
        }
    }

    public boolean drag(boolean above, BookmarkGroup group, List<BookmarkGroup> groups) {
        synchronized (notifier) {
            if (!canDrag(above, group, groups)) {
                return false;
            }
            Set<Group> set = new LinkedHashSet<>();
            groups.forEach(it -> set.add((Group) it));
            if (groups.size() != set.size()) {
                return false;
            }
            allGroups.removeAll(set);
            set.forEach(notifier::groupRemoved);
            int index = Math.max(allGroups.indexOf(group), 0); // see #canDrag(boolean, BookmarkGroup, List)
            if (!above) {
                index++;
            }
            allGroups.addAll(index, set);
            set.forEach(notifier::groupAdded);
            return true;
        }
    }

    public boolean canDragAddInto(BookmarkGroup group, Collection<String> paths) {
        synchronized (notifier) {
            if (!contains(group)) {
                return false;
            }
            Set<String> set = new HashSet<>(paths);
            return group.getBookmarks().stream()
                .noneMatch(it -> it instanceof FileBookmarkImpl fileBookmark && set.contains(fileBookmark.getFile().getPath()));
        }
    }

    public boolean dragAddInto(BookmarkGroup group, List<VirtualFile> files) {
        synchronized (notifier) {
            return canDragAddInto(group, files.stream().map(VirtualFile::getPath).toList()) && dragAdd((Group) group, files, it -> 0);
        }
    }

    public boolean dragAdd(boolean above, BookmarkOccurrence occurrence, List<VirtualFile> files) {
        synchronized (notifier) {
            BookmarkGroup group = occurrence.getGroup();
            return canDragAddInto(group, files.stream().map(VirtualFile::getPath).toList()) && dragAdd((Group) group, files, it -> {
                int index = it.indexWithGrouping(occurrence.getBookmark());
                return index < 0 || above ? index : index + 1;
            });
        }
    }

    private boolean dragAdd(Group group, List<VirtualFile> files, ToIntFunction<Group> indexSupplier) {
        LineBookmarkProvider provider = LineBookmarkProvider.find(myProject);
        if (provider == null || files.isEmpty()) {
            return false;
        }
        int index = Math.max(indexSupplier.applyAsInt(group), 0);
        for (VirtualFile file : files) {
            Bookmark bookmark = provider.createBookmark(file, -1);
            if (bookmark != null) {
                group.add(bookmark, BookmarkType.DEFAULT, null, index);
            }
        }
        return true;
    }

    private boolean drag(Group group, List<BookmarkOccurrence> occurrences, ToIntFunction<Group> indexSupplier) {
        List<Removed> pairs = new ArrayList<>();
        occurrences.forEach(it -> ((Group) it.getGroup()).removeWithGrouping(it.getBookmark(), pairs::addFirst));
        int index = Math.max(indexSupplier.applyAsInt(group), 0);
        for (Removed it : pairs) {
            InGroupInfo groupInfo = it.groupInfo();
            group.add(it.info().bookmark, it.info().type, groupInfo == null ? null : groupInfo.description, index);
        }
        return true;
    }

    // see file-line grouping in LineBookmarkGroupingProvider.prepareGroup
    private static @Nullable VirtualFile getFileGrouping(Bookmark bookmark) {
        return bookmark instanceof FileBookmarkImpl fileBookmark ? fileBookmark.getFile() : null;
    }

    private static @Nullable VirtualFile getLineGrouping(Bookmark bookmark) {
        return bookmark instanceof LineBookmarkImpl lineBookmark ? lineBookmark.getFile() : null;
    }

    private static boolean isLineGrouping(Bookmark bookmark, VirtualFile file) {
        return bookmark instanceof LineBookmarkImpl lineBookmark && lineBookmark.getFile().equals(file);
    }

    class Group implements BookmarkGroup {
        private String myName;
        private final List<InGroupInfo> groupBookmarks = new ArrayList<>();

        private Group(String name) {
            myName = name;
        }

        @Override
        public String getName() {
            return myName;
        }

        @Override
        public void setName(String value) {
            synchronized (notifier) { // do not allow to use an empty name or the name of an existing group
                if (!value.isBlank() && findGroup(value) == null) {
                    myName = value; // notify only if the group is added
                    if (contains(this)) {
                        notifier.groupRenamed(this);
                    }
                }
            }
        }

        @Override
        public boolean isDefault() {
            return this == myDefaultGroup;
        }

        @Override
        public void setDefault(boolean value) {
            synchronized (notifier) {
                if (value) {
                    changeDefaultGroup(this);
                }
                else if (isDefault()) {
                    changeDefaultGroup(null);
                }
            }
        }

        private int indexOf(Bookmark bookmark) {
            for (int i = 0; i < groupBookmarks.size(); i++) {
                if (groupBookmarks.get(i).bookmark.equals(bookmark)) {
                    return i;
                }
            }
            return -1;
        }

        private int indexWithGrouping(Bookmark bookmark) {
            int index = indexOf(bookmark);
            if (index >= 0) {
                return index;
            }
            VirtualFile file = isGroupLineBookmarks() ? getFileGrouping(bookmark) : null;
            if (file != null) {
                for (int i = 0; i < groupBookmarks.size(); i++) {
                    if (isLineGrouping(groupBookmarks.get(i).bookmark, file)) {
                        return i;
                    }
                }
            }
            return -1;
        }

        private void removeWithGrouping(Bookmark bookmark, Consumer<Removed> process) {
            Removed removed = removeFromGroup(this, bookmark);
            if (removed != null) {
                process.accept(removed);
            }
            VirtualFile file = isGroupLineBookmarks() ? getFileGrouping(bookmark) : null;
            if (file == null) {
                return;
            }
            for (Bookmark it : getBookmarks()) {
                Removed removedLine = isLineGrouping(it, file) ? removeFromGroup(this, it) : null;
                if (removedLine != null) {
                    process.accept(removedLine);
                }
            }
        }

        private @Nullable InGroupInfo getInfo(Bookmark bookmark) {
            int index = indexOf(bookmark);
            return index < 0 ? null : groupBookmarks.get(index);
        }

        private @Nullable InGroupInfo removeInfo(Bookmark bookmark) {
            int index = indexOf(bookmark);
            return index < 0 ? null : groupBookmarks.remove(index);
        }

        private boolean updateInfo(Bookmark old, Bookmark updated) {
            int index = indexOf(old);
            if (index < 0) {
                return false;
            }
            InGroupInfo info = groupBookmarks.get(index);
            String description = info.isCustomDescription ? info.description : null;
            groupBookmarks.set(index, new InGroupInfo(updated, description, info.isCustomDescription));
            return true;
        }

        @Override
        public List<Bookmark> getBookmarks() {
            synchronized (notifier) {
                return groupBookmarks.stream().map(it -> it.bookmark).toList();
            }
        }

        @Override
        public @Nullable String getDescription(Bookmark bookmark) {
            InGroupInfo info;
            synchronized (notifier) {
                info = getInfo(bookmark);
                if (info == null || info.description != null) {
                    return info == null ? null : info.description;
                }
            }
            // create description on first request if it is not initialized,
            // it reads the document, so it is not done under the lock
            String description = ReadAction.compute(() -> createDescription(info.bookmark));
            synchronized (notifier) {
                if (info.description == null) {
                    info.description = description;
                }
                return info.description;
            }
        }

        @Override
        public void setDescription(Bookmark bookmark, String description) {
            synchronized (notifier) {
                InGroupInfo info = getInfo(bookmark);
                if (info == null || info.isCustomDescription && description.equals(info.description)) {
                    return;
                }
                info.description = description;
                info.isCustomDescription = true;
                notifier.bookmarkChanged(this, bookmark);
            }
        }

        @Override
        public boolean canAdd(Bookmark bookmark) {
            synchronized (notifier) {
                return contains(this) && indexOf(bookmark) < 0 && !(bookmark instanceof LineBookmark && allBookmarks.containsKey(bookmark));
            }
        }

        @Override
        public boolean add(Bookmark bookmark, BookmarkType type, @Nullable String description) {
            boolean[] added = new boolean[1];
            whenCanRewriteType(type, bookmark, () -> {
                if (add(bookmark, type, description, 0)) {
                    added[0] = true;
                    notifier.selectLater(view -> view.select(this, bookmark));
                }
            });
            return added[0];
        }

        private boolean add(Bookmark bookmark, BookmarkType type, @Nullable String description, int index) {
            synchronized (notifier) {
                if (!canAdd(bookmark)) {
                    return false; // bookmark is already exist
                }
                rewriteType(type, bookmark);
                InManagerInfo info = allBookmarks.computeIfAbsent(bookmark, it -> new InManagerInfo(it, type));
                // the bookmarks may have been removed with the type
                int position = index < 0 ? groupBookmarks.size() : Math.min(index, groupBookmarks.size());
                groupBookmarks.add(position, new InGroupInfo(info.bookmark, description, description != null));
                boolean added = info.groups.isEmpty();
                info.groups.add(this);
                info.bookmarkAdded(this, added);
                info.changeType(type);
                return true;
            }
        }

        /**
         * Creates a bookmark from the specified context and adds it to the group if possible.
         * It is intended to restore bookmark state or to migrate old bookmarks and favorites.
         * Each bookmark is created separately that allows to wait for the end of indexing.
         */
        void addLater(Object context, BookmarkType type, @Nullable String description) {
            myInvoker.invokeLater(() -> {
                Bookmark bookmark = createBookmark(context);
                if (bookmark == null) {
                    LOG.info("cannot create bookmark for " + context);
                }
                else if (!add(bookmark, type, description, -1)) {
                    LOG.info("cannot add bookmark for " + context);
                }
            });
        }

        @Override
        public boolean canRemove(Bookmark bookmark) {
            synchronized (notifier) {
                InManagerInfo info = allBookmarks.get(bookmark);
                return info != null && info.groups.contains(this);
            }
        }

        @Override
        public boolean remove(Bookmark bookmark) {
            Removed removed = removeFromGroup(this, bookmark);
            if (removed == null) {
                return false;
            }
            removeMemorialsOf(removed.info().bookmark, null);
            return true;
        }

        @Override
        public void remove() {
            synchronized (notifier) {
                int index = allGroups.indexOf(this);
                if (index >= 0) {
                    if (isDefault()) {
                        changeDefaultGroup(null);
                    }
                    for (Bookmark bookmark : getBookmarks()) {
                        removeFromGroup(this, bookmark);
                    }
                    removeGroupFrom(index);
                }
            }
        }

        private void sortLater() {
            myInvoker.invokeLater(this::sort);
        }

        private void sort() {
            synchronized (notifier) {
                if (groupBookmarks.isEmpty() || !contains(this)) {
                    return;
                }
                List<InGroupInfo> list = new ArrayList<>(groupBookmarks);
                list.sort(this::compare);
                if (list.equals(groupBookmarks)) {
                    return;
                }
                groupBookmarks.clear();
                groupBookmarks.addAll(list);
                notifier.bookmarksSorted(this);
            }
        }

        private int compare(InGroupInfo info1, InGroupInfo info2) {
            int weight1 = info1.bookmark.getProvider().getWeight();
            int weight2 = info2.bookmark.getProvider().getWeight();
            if (weight1 != weight2) {
                return weight1 > weight2 ? -1 : 1;
            }
            return info1.bookmark.getProvider().compare(info1.bookmark, info2.bookmark);
        }

        private void move(Bookmark bookmark, Bookmark anchor) {
            synchronized (notifier) {
                int fromIndex = indexWithGrouping(bookmark);
                if (fromIndex < 0) {
                    return; // first bookmark does not exist
                }
                int toIndex = indexWithGrouping(anchor);
                if (toIndex < 0 || toIndex == fromIndex) {
                    return; // second bookmark does not exist or equal the first one
                }
                InGroupInfo info = groupBookmarks.remove(Math.max(fromIndex, toIndex));
                notifier.bookmarkRemoved(this, info.bookmark);
                groupBookmarks.add(Math.min(toIndex, fromIndex), info);
                notifier.bookmarkAdded(this, info.bookmark);
            }
        }

        private GroupState getState() {
            GroupState state = new GroupState();
            state.name = myName;
            state.isDefault = isDefault();
            for (InGroupInfo info : groupBookmarks) {
                state.bookmarks.add(info.getState());
            }
            return state;
        }

        @Override
        public String toString() {
            return myName;
        }
    }

    private class InGroupInfo {
        private final Bookmark bookmark;
        private @Nullable String description;
        private boolean isCustomDescription;

        private InGroupInfo(Bookmark bookmark, @Nullable String description, boolean isCustomDescription) {
            this.bookmark = bookmark;
            this.description = description;
            this.isCustomDescription = isCustomDescription;
        }

        private BookmarkState getState() {
            BookmarkState state = new BookmarkState();
            state.provider = bookmark.getProvider().getClass().getName();
            state.description = isCustomDescription ? description : null;
            InManagerInfo info = allBookmarks.get(bookmark);
            state.type = (info == null ? BookmarkType.DEFAULT : info.type).name();
            state.attributes.putAll(bookmark.getAttributes());
            return state;
        }
    }

    public @Nullable RangeHighlighter findLineHighlighter(Bookmark bookmark) {
        GutterLineBookmarkRenderer renderer;
        synchronized (notifier) {
            InManagerInfo info = allBookmarks.get(bookmark);
            renderer = info == null ? null : info.renderer;
        }
        return renderer == null ? null : renderer.getHighlighter();
    }

    void refreshRenderers(VirtualFile file) {
        synchronized (notifier) {
            for (InManagerInfo info : allBookmarks.values()) {
                if (info.renderer != null && info.renderer.getBookmark().getFile().equals(file)) {
                    info.refreshRenderer();
                }
            }
        }
    }

    private class InManagerInfo {
        private final Bookmark bookmark;
        private BookmarkType type;
        private final @Nullable GutterLineBookmarkRenderer renderer;
        private final Set<Group> groups = new LinkedHashSet<>();

        private InManagerInfo(Bookmark bookmark, BookmarkType type) {
            this.bookmark = bookmark;
            this.type = type;
            renderer = bookmark instanceof LineBookmark lineBookmark ? new GutterLineBookmarkRenderer(lineBookmark) : null;
        }

        private void refreshRenderer() {
            if (renderer != null) {
                renderer.refreshHighlighter(() -> {
                    synchronized (notifier) {
                        return groups.isEmpty();
                    }
                });
            }
        }

        private void bookmarkAdded(BookmarkGroup group, boolean initial) {
            notifier.bookmarkAdded(group, bookmark);
            if (initial) {
                refreshRenderer();
            }
        }

        private void bookmarkRemoved(BookmarkGroup group, boolean completely) {
            notifier.bookmarkRemoved(group, bookmark);
            if (completely) {
                refreshRenderer();
            }
        }

        private void changeType(BookmarkType type) {
            if (this.type == type) {
                return;
            }
            this.type = type;
            notifier.bookmarkTypeChanged(bookmark);
            refreshRenderer();
        }
    }
}
