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
package consulo.language.inject.advanced.impl.internal;

import consulo.fileEditor.util.FileContentUtil;
import consulo.language.inject.advanced.BaseInjection;
import consulo.language.inject.advanced.Configuration;
import consulo.language.inject.advanced.InjectedLanguage;
import consulo.language.inject.advanced.InjectorUtils;
import consulo.language.inject.advanced.internal.ProjectInjectionConfiguration;
import consulo.util.collection.HashingStrategy;
import consulo.util.collection.Sets;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * The injections of the IDE and of the project, as they are edited in the settings.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public final class InjectionsModel {
    /**
     * An injection with the scope it is stored in.
     */
    public static final class Item {
        private final BaseInjection myInjection;
        private final Scope myScope;
        private final boolean myBundled;

        private Item(BaseInjection injection, Scope scope, boolean bundled) {
            myInjection = injection;
            myScope = scope;
            myBundled = bundled;
        }

        public BaseInjection getInjection() {
            return myInjection;
        }

        public boolean isGlobal() {
            return !myScope.myProjectScope;
        }

        /**
         * @return whether a plugin brings the injection. It can be turned off and changed, but not removed
         */
        public boolean isBundled() {
            return myBundled;
        }
    }

    private static final class Scope {
        private final Configuration myConfiguration;
        private final boolean myProjectScope;
        private final Collection<String> mySupportIds;
        private final Set<BaseInjection> myBundledInjections = Sets.newHashSet(new SameParametersAndPlaces());
        private final List<BaseInjection> myOriginalInjections = new ArrayList<>();
        private final List<Item> myItems = new ArrayList<>();

        private Scope(Configuration configuration, boolean projectScope, Collection<String> supportIds) {
            myConfiguration = configuration;
            myProjectScope = projectScope;
            mySupportIds = supportIds;
            myBundledInjections.addAll(configuration.getDefaultInjections());
            reset();
        }

        private void readInjections() {
            myOriginalInjections.clear();
            for (String supportId : mySupportIds) {
                List<BaseInjection> injections = myConfiguration instanceof ProjectInjectionConfiguration projectConfiguration
                    ? projectConfiguration.getOwnInjections(supportId)
                    : myConfiguration.getInjections(supportId);
                for (BaseInjection injection : injections) {
                    if (InjectedLanguage.findLanguageById(injection.getInjectedLanguageId()) != null) {
                        myOriginalInjections.add(injection);
                    }
                }
            }
            myOriginalInjections.sort(COMPARATOR);
        }

        private void reset() {
            readInjections();
            myItems.clear();
            for (BaseInjection injection : myOriginalInjections) {
                myItems.add(new Item(injection.copy(), this, myBundledInjections.contains(injection)));
            }
        }

        private List<BaseInjection> getInjections() {
            List<BaseInjection> injections = new ArrayList<>(myItems.size());
            for (Item item : myItems) {
                injections.add(item.myInjection);
            }
            return injections;
        }

        private boolean isModified() {
            List<BaseInjection> injections = getInjections();
            injections.sort(COMPARATOR);
            return !myOriginalInjections.equals(injections);
        }

        private void apply() {
            // only what was changed here, the others can be changed from another window meanwhile
            List<BaseInjection> removed = new ArrayList<>(myOriginalInjections);
            List<BaseInjection> added = new ArrayList<>();
            for (BaseInjection injection : getInjections()) {
                if (!removed.remove(injection)) {
                    added.add(injection);
                }
            }
            myConfiguration.replaceInjections(added, removed, true);
        }
    }

    private static final class SameParametersAndPlaces implements HashingStrategy<BaseInjection> {
        @Override
        public int hashCode(BaseInjection injection) {
            return injection.hashCode();
        }

        @Override
        public boolean equals(BaseInjection o1, BaseInjection o2) {
            return o1.sameLanguageParameters(o2) && o1.samePlaces(o2, false);
        }
    }

    private static final Comparator<BaseInjection> COMPARATOR = Comparator.comparing(BaseInjection::getSupportId)
        .thenComparing(BaseInjection::getInjectedLanguageId)
        .thenComparing(injection -> StringUtil.notNullize(injection.getDisplayName()));

    private final List<Scope> myScopes;

    /**
     * @param configuration the one of the project, or the one of the IDE for its injections alone
     */
    public InjectionsModel(Configuration configuration) {
        this(configuration, InjectorUtils.getActiveInjectionSupportIds());
    }

    public InjectionsModel(Configuration configuration, Collection<String> supportIds) {
        myScopes = configuration instanceof ProjectInjectionConfiguration projectConfiguration
            ? List.of(new Scope(projectConfiguration.getParentConfiguration(), false, supportIds), new Scope(configuration, true, supportIds))
            : List.of(new Scope(configuration, false, supportIds));
    }

    public boolean hasProjectScope() {
        return myScopes.size() > 1;
    }

    /**
     * New injections belong to the IDE until they are moved.
     */
    private Scope getDefaultScope() {
        return myScopes.getFirst();
    }

    public List<Item> getItems() {
        List<Item> items = new ArrayList<>();
        myScopes.forEach(scope -> items.addAll(scope.myItems));
        return items;
    }

    public Item add(BaseInjection injection) {
        Scope scope = getDefaultScope();
        Item item = new Item(injection, scope, false);
        scope.myItems.add(item);
        return item;
    }

    /**
     * @return what stands for the injection from now on
     */
    public Item replace(Item item, BaseInjection injection) {
        Item newItem = new Item(injection, item.myScope, item.myBundled);
        item.myScope.myItems.replaceAll(each -> each == item ? newItem : each);
        return newItem;
    }

    public void remove(Collection<Item> items) {
        for (Item item : items) {
            if (!item.myBundled) {
                item.myScope.myItems.remove(item);
            }
        }
    }

    /**
     * @return whether the items would be moved to the IDE, null when there is nothing to move
     */
    public @Nullable Boolean isMovedToGlobal(Collection<Item> items) {
        if (!hasProjectScope()) {
            return null;
        }
        Scope first = null;
        for (Item item : items) {
            if (item.myBundled) {
                continue;
            }
            if (first == null) {
                first = item.myScope;
            }
            else if (first != item.myScope) {
                // from both, the later ones say where to
                return !item.myScope.myProjectScope;
            }
        }
        return first == null ? null : first.myProjectScope;
    }

    /**
     * @return the items after they were moved, the ones which stayed included
     */
    public List<Item> move(Collection<Item> items) {
        Boolean toGlobal = isMovedToGlobal(items);
        if (toGlobal == null) {
            return List.copyOf(items);
        }

        Scope target = toGlobal ? myScopes.getFirst() : myScopes.getLast();
        List<Item> result = new ArrayList<>();
        for (Item item : items) {
            if (item.myBundled || item.myScope == target) {
                result.add(item);
                continue;
            }
            item.myScope.myItems.remove(item);
            Item moved = new Item(item.myInjection, target, false);
            target.myItems.add(moved);
            result.add(moved);
        }
        return result;
    }

    /**
     * Adds what is new in the configuration to the injections of the IDE.
     *
     * @return how many injections were added or changed
     */
    public int importFrom(Configuration configuration) {
        Scope scope = getDefaultScope();
        List<BaseInjection> replaced = new ArrayList<>();
        List<BaseInjection> added = new ArrayList<>();
        for (String supportId : scope.mySupportIds) {
            List<BaseInjection> current = new ArrayList<>();
            for (BaseInjection injection : scope.getInjections()) {
                if (injection.getSupportId().equals(supportId)) {
                    current.add(injection);
                }
            }
            Configuration.importInjections(current, configuration.getInjections(supportId), replaced, added);
        }

        scope.myItems.removeIf(item -> replaced.contains(item.myInjection));
        for (BaseInjection injection : added) {
            scope.myItems.add(new Item(injection, scope, scope.myBundledInjections.contains(injection)));
        }
        return added.size();
    }

    public boolean isModified() {
        return myScopes.stream().anyMatch(Scope::isModified);
    }

    public void apply() {
        myScopes.forEach(Scope::apply);
        FileContentUtil.reparseOpenedFiles();
        reset();
    }

    public void reset() {
        myScopes.forEach(Scope::reset);
    }

    static List<Item> sorted(Collection<Item> items) {
        List<Item> result = new ArrayList<>(items);
        result.sort(Comparator.comparing(Item::getInjection, COMPARATOR));
        return result;
    }
}
