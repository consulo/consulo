/*
 * Copyright 2013-2019 consulo.io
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
package consulo.util.collection;

import com.uber.nullaway.annotations.Contract;
import consulo.util.lang.Pair;
import consulo.util.lang.function.Predicates;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Array;
import java.util.*;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * Based on IDEA code
 */
public class ContainerUtil {
    private static final int INSERTION_SORT_THRESHOLD = 10;

    public static <T extends @Nullable Object, V>
    Set<V> map2SetNotNull(Collection<? extends T> collection, Function<T, @Nullable V> mapper) {
        if (collection.isEmpty()) {
            return Collections.emptySet();
        }
        Set<V> set = new HashSet<>(collection.size());
        for (T t : collection) {
            V value = mapper.apply(t);
            if (value != null) {
                set.add(value);
            }
        }
        return set.isEmpty() ? Collections.<V>emptySet() : set;
    }

    public static <T extends @Nullable Object, KEY extends @Nullable Object, VALUE extends @Nullable Object>
    Map<KEY, VALUE> map2Map(T[] collection, Function<T, Pair<KEY, VALUE>> mapper) {
        return map2Map(Arrays.asList(collection), mapper);
    }

    public static <T extends @Nullable Object, KEY extends @Nullable Object, VALUE extends @Nullable Object>
    Map<KEY, VALUE> map2Map(Collection<? extends T> collection, Function<T, Pair<KEY, VALUE>> mapper) {
        Map<KEY, VALUE> set = new HashMap<>(collection.size());
        for (T t : collection) {
            Pair<KEY, VALUE> pair = mapper.apply(t);
            set.put(pair.first, pair.second);
        }
        return set;
    }

    public static <T extends @Nullable Object>
    boolean intersects(Collection<? extends T> collection1, Collection<? extends T> collection2) {
        if (collection1.size() <= collection2.size()) {
            for (T t : collection1) {
                if (collection2.contains(t)) {
                    return true;
                }
            }
        }
        else {
            for (T t : collection2) {
                if (collection1.contains(t)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static <T extends @Nullable Object> List<T> subList(List<T> list, int from) {
        return list.subList(from, list.size());
    }

    /**
     * @return read-only set consisting of the elements from collection converted by mapper
     */
    public static <T extends @Nullable Object, V extends @Nullable Object> Set<V> map2Set(T[] collection, Function<T, V> mapper) {
        return map2Set(Arrays.asList(collection), mapper);
    }

    /**
     * @return read-only set consisting of the elements from collection converted by mapper
     */
    public static <T extends @Nullable Object, V extends @Nullable Object>
    Set<V> map2Set(Collection<? extends T> collection, Function<T, V> mapper) {
        if (collection.isEmpty()) {
            return Collections.emptySet();
        }
        Set<V> set = new HashSet<>(collection.size());
        for (T t : collection) {
            set.add(mapper.apply(t));
        }
        return set;
    }

    public static <T extends @Nullable Object> boolean and(T[] iterable, Predicate<? super T> condition) {
        return and(Arrays.asList(iterable), condition);
    }

    public static <T extends @Nullable Object> boolean and(Iterable<? extends T> iterable, Predicate<? super T> condition) {
        for (T t : iterable) {
            if (!condition.test(t)) {
                return false;
            }
        }
        return true;
    }

    public static <K extends @Nullable Object, V extends @Nullable Object>
    Map<K, V> union(Map<? extends K, ? extends V> map, Map<? extends K, ? extends V> map2) {
        Map<K, V> result = new HashMap<>(map.size() + map2.size());
        result.putAll(map);
        result.putAll(map2);
        return result;
    }

    public static <T extends @Nullable Object> Set<T> union(Set<T> set, Set<T> set2) {
        Set<T> result = new HashSet<>(set.size() + set2.size());
        result.addAll(set);
        result.addAll(set2);
        return result;
    }

    public static <T extends @Nullable Object> List<T> collect(Iterator<T> iterator) {
        if (!iterator.hasNext()) {
            return Collections.emptyList();
        }
        List<T> list = new ArrayList<>();
        addAll(list, iterator);
        return list;
    }

    public static <T extends @Nullable Object, U extends T>
    @Nullable U findInstance(Iterable<? extends T> iterable, Class<? extends U> aClass) {
        return findInstance(iterable.iterator(), aClass);
    }

    public static <T extends @Nullable Object, U extends T>
    @Nullable U findInstance(T[] array, Class<U> aClass) {
        return findInstance(Arrays.asList(array), aClass);
    }

    public static <T extends @Nullable Object, U extends T>
    @Nullable U findInstance(Iterator<? extends T> iterator, Class<? extends U> aClass) {
        //noinspection unchecked
        return (U) find(iterator, FilteringIterator.instanceOf(aClass));
    }

    public static <T extends @Nullable Object, L extends List<T>> @Nullable T getLastItem(@Nullable L list, @Nullable T def) {
        return isEmpty(list) ? def : list.get(list.size() - 1);
    }

    public static <T extends @Nullable Object, L extends List<T>> @Nullable T getLastItem(@Nullable L list) {
        return getLastItem(list, null);
    }

    public static <E extends @Nullable Object> void swapElements(List<E> list, int index1, int index2) {
        E e1 = list.get(index1);
        E e2 = list.get(index2);
        list.set(index1, e2);
        list.set(index2, e1);
    }

    public static <T extends Comparable<? super T>> List<T> sorted(Collection<? extends T> list) {
        return sorted(list, Comparator.naturalOrder());
    }

    public static <T extends @Nullable Object> List<T> sorted(Collection<? extends T> list, Comparator<? super T> comparator) {
        return sorted((Iterable<? extends T>) list, comparator);
    }

    @SuppressWarnings("deprecation")
    public static <T extends @Nullable Object> List<T> sorted(Iterable<? extends T> list, Comparator<? super T> comparator) {
        List<T> sorted = newArrayList(list);
        sort(sorted, comparator);
        return sorted;
    }

    public static <T> void sort(T[] a, Comparator<T> comparator) {
        int size = a.length;

        if (size < 2) {
            return;
        }
        if (size == 2) {
            T t0 = a[0];
            T t1 = a[1];

            if (comparator.compare(t0, t1) > 0) {
                a[0] = t1;
                a[1] = t0;
            }
        }
        else {
            if (size < INSERTION_SORT_THRESHOLD) {
                for (int i = 0; i < size; i++) {
                    for (int j = 0; j < i; j++) {
                        T ti = a[i];
                        T tj = a[j];

                        if (comparator.compare(ti, tj) < 0) {
                            a[i] = tj;
                            a[j] = ti;
                        }
                    }
                }
            }
            else {
                Arrays.sort(a, comparator);
            }
        }
    }

    public static <T extends @Nullable Object> List<T> createMaybeSingletonList(@Nullable T element) {
        return element == null ? List.of() : Collections.singletonList(element);
    }

    public static <E extends @Nullable Object> List<E> reverse(List<E> elements) {
        if (elements.isEmpty()) {
            return Collections.emptyList();
        }

        return new AbstractList<>() {
            @Override
            public E get(int index) {
                return elements.get(elements.size() - 1 - index);
            }

            @Override
            public int size() {
                return elements.size();
            }
        };
    }

    public static <T extends @Nullable Object> boolean exists(T[] iterable, Predicate<? super T> condition) {
        return or(Arrays.asList(iterable), condition);
    }

    public static <T extends @Nullable Object> boolean exists(Iterable<? extends T> iterable, Predicate<? super T> condition) {
        return or(iterable, condition);
    }

    public static <T extends @Nullable Object> boolean or(T[] iterable, Predicate<? super T> condition) {
        return or(Arrays.asList(iterable), condition);
    }

    public static <T extends @Nullable Object> boolean or(Iterable<? extends T> iterable, Predicate<? super T> condition) {
        for (T t : iterable) {
            if (condition.test(t)) {
                return true;
            }
        }
        return false;
    }

    public static <T extends @Nullable Object, V extends @Nullable Object>
    V[] map2Array(T[] collection, V[] to, Function<? super T, ? extends V> mapper) {
        return map(collection, mapper).toArray(to);
    }

    public static <T extends @Nullable Object> Object[] map2Array(T[] array, Function<T, Object> mapper) {
        return map2Array(array, Object.class, mapper);
    }

    public static <T extends @Nullable Object> Object[] map2Array(Collection<T> array, Function<T, Object> mapper) {
        return map2Array(array, Object.class, mapper);
    }

    public static <T extends @Nullable Object, V extends @Nullable Object>
    V[] map2Array(T[] array, Class<? super V> aClass, Function<T, V> mapper) {
        return map2Array(Arrays.asList(array), aClass, mapper);
    }

    public static <T extends @Nullable Object, V extends @Nullable Object>
    V[] map2Array(Collection<? extends T> collection, Class<? super V> aClass, Function<T, V> mapper) {
        List<V> list = map2List(collection, mapper);
        @SuppressWarnings("unchecked") V[] array = (V[]) Array.newInstance(aClass, list.size());
        return list.toArray(array);
    }

    public static <T extends @Nullable Object, V extends @Nullable Object>
    V[] map2Array(Collection<? extends T> collection, V[] to, Function<T, V> mapper) {
        return map2List(collection, mapper).toArray(to);
    }

    /**
     * @return read-only list consisting of the elements from array converted by mapper
     */
    public static <T extends @Nullable Object, V extends @Nullable Object> List<V> map2List(T[] array, Function<T, V> mapper) {
        return map2List(Arrays.asList(array), mapper);
    }

    /**
     * @return read-only list consisting of the elements from collection converted by mapper
     */
    public static <T extends @Nullable Object, V extends @Nullable Object>
    List<V> map2List(Collection<? extends T> collection, Function<T, V> mapper) {
        if (collection.isEmpty()) {
            return Collections.emptyList();
        }
        List<V> list = new ArrayList<>(collection.size());
        for (T t : collection) {
            list.add(mapper.apply(t));
        }
        return list;
    }

    public static <T extends @Nullable Object, V extends @Nullable Object>
    Set<V> map2LinkedSet(Collection<? extends T> collection, Function<T, V> mapper) {
        if (collection.isEmpty()) {
            return Collections.emptySet();
        }
        Set<V> set = new LinkedHashSet<>(collection.size());
        for (T t : collection) {
            set.add(mapper.apply(t));
        }
        return set;
    }

    public static <T extends Comparable<T>> void sort(List<T> list) {
        int size = list.size();

        if (size < 2) {
            return;
        }
        if (size == 2) {
            T t0 = list.get(0);
            T t1 = list.get(1);

            if (t0.compareTo(t1) > 0) {
                list.set(0, t1);
                list.set(1, t0);
            }
        }
        else if (size < INSERTION_SORT_THRESHOLD) {
            for (int i = 0; i < size; i++) {
                for (int j = 0; j < i; j++) {
                    T ti = list.get(i);
                    T tj = list.get(j);

                    if (ti.compareTo(tj) < 0) {
                        list.set(i, tj);
                        list.set(j, ti);
                    }
                }
            }
        }
        else {
            Collections.sort(list);
        }
    }

    public static <T extends @Nullable Object> void sort(List<T> list, Comparator<? super T> comparator) {
        int size = list.size();

        if (size < 2) {
            return;
        }
        if (size == 2) {
            T t0 = list.get(0);
            T t1 = list.get(1);

            if (comparator.compare(t0, t1) > 0) {
                list.set(0, t1);
                list.set(1, t0);
            }
        }
        else if (size < INSERTION_SORT_THRESHOLD) {
            for (int i = 0; i < size; i++) {
                for (int j = 0; j < i; j++) {
                    T ti = list.get(i);
                    T tj = list.get(j);

                    if (comparator.compare(ti, tj) < 0) {
                        list.set(i, tj);
                        list.set(j, ti);
                    }
                }
            }
        }
        else {
            Collections.sort(list, comparator);
        }
    }

    public static <T extends @Nullable Object> List<T> filter(Collection<? extends T> collection, Predicate<? super T> condition) {
        return findAll(collection, condition);
    }

    public static <K extends @Nullable Object, V extends @Nullable Object>
    Map<K, V> filter(Map<K, ? extends V> map, Predicate<? super K> keyFilter) {
        Map<K, V> result = new HashMap<>();
        for (Map.Entry<K, ? extends V> entry : map.entrySet()) {
            if (keyFilter.test(entry.getKey())) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    /**
     * @return read-only list consisting of the elements from the iterable converted by mapping
     */
    public static <T extends @Nullable Object, V extends @Nullable Object>
    List<V> map(Iterable<? extends T> iterable, Function<T, V> mapping) {
        List<V> result = new ArrayList<>();
        for (T t : iterable) {
            result.add(mapping.apply(t));
        }
        return result.isEmpty() ? List.of() : result;
    }

    public static <T extends @Nullable Object, V extends @Nullable Object> V[] map(T[] arr, Function<T, V> mapping, V[] emptyArray) {
        if (arr.length == 0) {
            assert emptyArray.length == 0 : "You must pass an empty array";
            return emptyArray;
        }

        List<V> result = new ArrayList<>(arr.length);
        for (T t : arr) {
            result.add(mapping.apply(t));
        }
        return result.toArray(emptyArray);
    }

    /**
     * @return read-only list consisting of the elements from the iterable converted by mapping
     */
    public static <T extends @Nullable Object, V extends @Nullable Object>
    List<V> map(Collection<? extends T> iterable, Function<T, V> mapping) {
        if (iterable.isEmpty()) {
            return Collections.emptyList();
        }
        List<V> result = new ArrayList<>(iterable.size());
        for (T t : iterable) {
            result.add(mapping.apply(t));
        }
        return result;
    }

    /**
     * @return read-only list consisting of the elements from the array converted by mapping
     */
    public static <T extends @Nullable Object, V extends @Nullable Object> List<V> map(T[] array, Function<T, V> mapping) {
        List<V> result = new ArrayList<>(array.length);
        for (T t : array) {
            result.add(mapping.apply(t));
        }
        return result.isEmpty() ? List.of() : result;
    }

    @Deprecated
    public static <T> Set<T> newConcurrentSet() {
        return Sets.newConcurrentHashSet();
    }

    public static <T> List<T> skipNulls(Collection<? extends @Nullable T> collection) {
        return findAll(collection, Objects::nonNull);
    }

    public static <T extends @Nullable Object> List<T> filter(T[] collection, Predicate<? super T> condition) {
        return findAll(collection, condition);
    }

    public static <T extends @Nullable Object> List<T> findAll(T[] collection, Predicate<? super T> condition) {
        List<T> result = new SmartList<>();
        for (T t : collection) {
            if (condition.test(t)) {
                result.add(t);
            }
        }
        return result;
    }

    public static <T extends @Nullable Object, V> List<V> findAll(T[] collection, Class<V> instanceOf) {
        return findAll(Arrays.asList(collection), instanceOf);
    }

    public static <T extends @Nullable Object, V> List<V> findAll(Collection<? extends T> collection, Class<V> instanceOf) {
        List<V> result = new SmartList<>();
        for (T t : collection) {
            if (instanceOf.isInstance(t)) {
                @SuppressWarnings("unchecked") V v = (V) t;
                result.add(v);
            }
        }
        return result;
    }

    public static <T extends @Nullable Object> List<T> findAll(Collection<? extends T> collection, Predicate<? super T> condition) {
        if (collection.isEmpty()) {
            return Collections.emptyList();
        }
        List<T> result = new ArrayList<>();
        for (T t : collection) {
            if (condition.test(t)) {
                result.add(t);
            }
        }
        return result;
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> newConcurrentMap() {
        return Maps.newConcurrentHashMap();
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> newConcurrentMap(int initialCapacity) {
        return Maps.newConcurrentHashMap(initialCapacity);
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> newConcurrentMap(int initialCapacity, float loadFactor, int concurrencyLevel) {
        return Maps.newConcurrentHashMap(initialCapacity, loadFactor, concurrencyLevel);
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> createConcurrentWeakValueMap() {
        return Maps.newConcurrentWeakValueHashMap();
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> createConcurrentSoftValueMap() {
        return Maps.newConcurrentSoftValueHashMap();
    }

    /**
     * Adds all not-null elements from the {@code elements}, ignoring nulls
     */
    public static <T> void addAllNotNull(Collection<T> collection, Iterable<? extends @Nullable T> elements) {
        addAllNotNull(collection, elements.iterator());
    }

    /**
     * Adds all not-null elements from the {@code elements}, ignoring nulls
     */
    @SafeVarargs
    public static <T, A extends T, C extends Collection<T>> C addAllNotNull(C collection, @Nullable A... elements) {
        for (T element : elements) {
            if (element != null) {
                collection.add(element);
            }
        }
        return collection;
    }

    /**
     * Adds all not-null elements from the {@code elements}, ignoring nulls
     */
    public static <T> void addAllNotNull(Collection<T> collection, Iterator<? extends @Nullable T> elements) {
        while (elements.hasNext()) {
            T o = elements.next();
            if (o != null) {
                collection.add(o);
            }
        }
    }

    /**
     * Soft keys hard values hash map.
     * Null keys are NOT allowed
     * Null values are allowed
     */
    @Deprecated
    public static <K, V extends @Nullable Object> Map<K, V> createSoftMap() {
        return Maps.newSoftHashMap();
    }

    @Deprecated
    public static <K, V extends @Nullable Object> Map<K, V> createSoftMap(HashingStrategy<? super K> strategy) {
        return Maps.newSoftHashMap(strategy);
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> createConcurrentSoftKeySoftValueMap() {
        return Maps.newConcurrentSoftKeySoftValueHashMap();
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> createConcurrentSoftKeySoftValueMap(
        int initialCapacity,
        float loadFactor,
        int concurrencyLevel,
        HashingStrategy<K> hashingStrategy
    ) {
        return Maps.newConcurrentSoftKeySoftValueHashMap(initialCapacity, loadFactor, concurrencyLevel, hashingStrategy);
    }

    @Deprecated
    public static <T extends @Nullable Object> HashingStrategy<T> canonicalStrategy() {
        return HashingStrategy.canonical();
    }

    @Deprecated
    public static <T extends @Nullable Object> HashingStrategy<T> identityStrategy() {
        return HashingStrategy.identity();
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> createConcurrentWeakKeySoftValueMap(
        int initialCapacity,
        float loadFactor,
        int concurrencyLevel,
        HashingStrategy<K> hashingStrategy
    ) {
        return Maps.newConcurrentWeakKeySoftValueHashMap(initialCapacity, loadFactor, concurrencyLevel, hashingStrategy);
    }

    /**
     * Hard keys soft values hash map.
     * Null keys are NOT allowed
     * Null values are allowed
     */
    @Deprecated
    public static <K, V> Map<K, V> createSoftValueMap() {
        return Maps.newSoftValueHashMap();
    }

    /**
     * Weak keys hard values hash map.
     * Null keys are NOT allowed
     * Null values are allowed
     */
    @Deprecated
    public static <K, V> Map<K, V> createWeakMap() {
        return Maps.newWeakHashMap(4);
    }

    @Deprecated
    public static <K, V> Map<K, V> createWeakMap(int initialCapacity) {
        return Maps.newWeakHashMap(initialCapacity, 0.8f, HashingStrategy.canonical());
    }

    @Deprecated
    public static <K, V> Map<K, V> createWeakMap(int initialCapacity, float loadFactor, HashingStrategy<? super K> strategy) {
        return Maps.newWeakHashMap(initialCapacity, loadFactor, strategy);
    }

    @Deprecated
    public static <K, V> Map<K, V> createWeakKeyWeakValueMap() {
        return Maps.newWeakKeyWeakValueHashMap();
    }

    public static <T extends @Nullable Object> void addAll(Collection<T> collection, Iterable<? extends T> appendix) {
        addAll(collection, appendix.iterator());
    }

    public static <T extends @Nullable Object> void addAll(Collection<T> collection, Iterator<? extends T> iterator) {
        while (iterator.hasNext()) {
            T o = iterator.next();
            collection.add(o);
        }
    }

    public static <T extends @Nullable Object> void addAll(Collection<T> collection, Enumeration<? extends T> enumeration) {
        while (enumeration.hasMoreElements()) {
            T element = enumeration.nextElement();
            collection.add(element);
        }
    }

    @SafeVarargs
    public static <T extends @Nullable Object, A extends T, C extends Collection<T>> C addAll(C collection, A... elements) {
        //noinspection ManualArrayToCollectionCopy
        for (T element : elements) {
            collection.add(element);
        }
        return collection;
    }

    public static <T extends @Nullable Object> @Nullable T find(Iterable<T> iterable, Predicate<? super T> condition) {
        return find(iterable.iterator(), condition);
    }

    public static <T extends @Nullable Object> @Nullable T find(T[] array, Predicate<? super T> condition) {
        for (T element : array) {
            if (condition.test(element)) {
                return element;
            }
        }
        return null;
    }

    public static <T> @Nullable T find(Iterable<? extends T> iterable, T equalTo) {
        return find(iterable, object -> equalTo == object || equalTo.equals(object));
    }

    public static <T> @Nullable T find(Iterator<? extends T> iterator, T equalTo) {
        return find(iterator, object -> equalTo == object || equalTo.equals(object));
    }

    @Deprecated
    public static <K, V> Map<K, V> createWeakKeySoftValueMap() {
        return Maps.newWeakKeySoftValueHashMap();
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> createConcurrentWeakKeyWeakValueMap() {
        return Maps.newConcurrentWeakKeyWeakValueHashMap();
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> createConcurrentWeakKeyWeakValueMap(HashingStrategy<K> strategy) {
        return Maps.newConcurrentWeakKeyWeakValueHashMap(strategy);
    }

    public static <T extends @Nullable Object> @Nullable T find(Iterator<T> iterator, Predicate<? super T> condition) {
        while (iterator.hasNext()) {
            T value = iterator.next();
            if (condition.test(value)) {
                return value;
            }
        }
        return null;
    }

    @Deprecated
    public static <T extends @Nullable Object> ArrayList<T> newArrayList() {
        return new ArrayList<>();
    }

    @SafeVarargs
    public static <T extends @Nullable Object> ArrayList<T> newArrayList(T... elements) {
        ArrayList<T> list = new ArrayList<>(elements.length);
        Collections.addAll(list, elements);
        return list;
    }

    public static <K> Set<K> newIdentityTroveSet() {
        return Sets.newIdentityHashSet();
    }

    public static <K> Set<K> newIdentityTroveSet(int initialCapacity) {
        return Sets.newIdentityHashSet(initialCapacity);
    }

    @Deprecated
    public static <K> Set<K> newIdentityTroveSet(Collection<K> collection) {
        return Sets.newHashSet(collection, HashingStrategy.<K>identity());
    }

    public static <T extends @Nullable Object> void weightSort(List<T> list, Function<T, Integer> weigherFunc) {
        Collections.sort(list, (o1, o2) -> weigherFunc.apply(o2) - weigherFunc.apply(o1));
    }

    private static <T extends @Nullable Object, C extends Collection<T>> C copy(C collection, Iterable<? extends T> elements) {
        for (T element : elements) {
            collection.add(element);
        }
        return collection;
    }

    @Deprecated
    public static <T extends @Nullable Object> ArrayList<T> newArrayList(Iterable<? extends T> elements) {
        if (elements instanceof Collection) {
            @SuppressWarnings("unchecked") Collection<? extends T> collection = (Collection<? extends T>) elements;
            return new ArrayList<>(collection);
        }
        return copy(new ArrayList<>(), elements);
    }

    @Deprecated
    public static <T> ArrayList<T> newArrayListWithCapacity(int size) {
        return new ArrayList<>(size);
    }

    /**
     * Hard keys weak values hash map.
     * Null keys are NOT allowed
     * Null values are allowed
     */
    @Deprecated
    public static <K, V> Map<K, V> createWeakValueMap() {
        return Maps.newWeakValueHashMap();
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> createConcurrentSoftMap() {
        return Maps.newConcurrentSoftHashMap();
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> createConcurrentWeakMap() {
        return Maps.newConcurrentWeakHashMap();
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> createConcurrentSoftMap(
        int initialCapacity,
        float loadFactor,
        int concurrencyLevel,
        HashingStrategy<K> hashingStrategy
    ) {
        return Maps.newConcurrentSoftHashMap(initialCapacity, loadFactor, concurrencyLevel, hashingStrategy);
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> createConcurrentWeakMap(
        int initialCapacity,
        float loadFactor,
        int concurrencyLevel,
        HashingStrategy<K> hashingStrategy
    ) {
        return Maps.newConcurrentWeakHashMap(initialCapacity, loadFactor, concurrencyLevel, hashingStrategy);
    }

    @Deprecated
    public static <K, V> ConcurrentMap<K, V> createConcurrentWeakMap(HashingStrategy<K> hashingStrategy) {
        return Maps.newConcurrentWeakHashMap(hashingStrategy);
    }

    public static <T> void addIfNotNull(Collection<T> result, @Nullable T element) {
        if (element != null) {
            result.add(element);
        }
    }

    @Contract("null -> true")
    public static <T extends @Nullable Object> boolean isEmpty(@Nullable Collection<T> collection) {
        return collection == null || collection.isEmpty();
    }

    @Contract("null -> true")
    public static boolean isEmpty(@Nullable Map map) {
        return map == null || map.isEmpty();
    }

    public static <T extends @Nullable Object> List<T> newArrayList(T[] elements, int start, int end) {
        if (start < 0 || start > end || end > elements.length) {
            throw new IllegalArgumentException("start:" + start + " end:" + end + " length:" + elements.length);
        }

        return new AbstractList<>() {
            private final int size = end - start;

            @Override
            public T get(int index) {
                if (index < 0 || index >= size) {
                    throw new IndexOutOfBoundsException("index:" + index + " size:" + size);
                }
                return elements[start + index];
            }

            @Override
            public int size() {
                return size;
            }
        };
    }

    /**
     * @return iterator with elements from the original {@param iterator} which are valid according to {@param filter} predicate.
     */
    public static <T extends @Nullable Object> Iterator<T> filterIterator(Iterator<? extends T> iterator, Predicate<? super T> filter) {
        return new Iterator<>() {
            @Nullable T next = null;
            boolean hasNext;

            {
                findNext();
            }

            @Override
            public boolean hasNext() {
                return hasNext;
            }

            private void findNext() {
                hasNext = false;
                while (iterator.hasNext()) {
                    T t = iterator.next();
                    if (filter.test(t)) {
                        next = t;
                        hasNext = true;
                        break;
                    }
                }
            }

            @Override
            public @Nullable T next() {
                T result;
                if (hasNext) {
                    result = next;
                    findNext();
                }
                else {
                    throw new NoSuchElementException();
                }
                return result;
            }

            @Override
            public void remove() {
                iterator.remove();
            }
        };
    }

    @Deprecated
    public static <U extends @Nullable Object> Iterator<U> mapIterator(PrimitiveIterator.OfInt iterator, IntFunction<? extends U> mapper) {
        return Iterators.mapIterator(iterator, mapper);
    }

    @Deprecated
    public static <T extends @Nullable Object, U extends @Nullable Object>
    Iterator<U> mapIterator(Iterator<? extends T> iterator, Function<? super T, ? extends U> mapper) {
        return Iterators.mapIterator(iterator, mapper);
    }

    @SafeVarargs
    public static <T> Iterable<T> concat(Iterable<? extends T>... iterables) {
        return new Iterable<>() {
            @Override
            public Iterator<T> iterator() {
                Iterator[] iterators = new Iterator[iterables.length];
                for (int i = 0; i < iterables.length; i++) {
                    Iterable<? extends T> iterable = iterables[i];
                    iterators[i] = iterable.iterator();
                }
                @SuppressWarnings("unchecked") Iterator<T> i = concatIterators(iterators);
                return i;
            }
        };
    }

    /**
     * @return read-only list consisting of the lists added together
     */
    @SafeVarargs
    public static <T extends @Nullable Object> List<T> concat(List<? extends T>... lists) {
        int size = 0;
        for (List<? extends T> each : lists) {
            size += each.size();
        }
        if (size == 0) {
            return Collections.emptyList();
        }
        int finalSize = size;
        return new AbstractList<>() {
            @Override
            public T get(int index) {
                if (index >= 0 && index < finalSize) {
                    int from = 0;
                    for (List<? extends T> each : lists) {
                        if (from <= index && index < from + each.size()) {
                            return each.get(index - from);
                        }
                        from += each.size();
                    }
                    if (from != finalSize) {
                        throw new ConcurrentModificationException("The list has changed. Its size was " + finalSize + "; now it's " + from);
                    }
                }
                throw new IndexOutOfBoundsException("index: " + index + "size: " + size());
            }

            @Override
            public int size() {
                return finalSize;
            }
        };
    }

    /**
     * @return read-only list consisting of the two lists added together
     */
    public static <T extends @Nullable Object> List<T> concat(List<? extends T> list1, List<? extends T> list2) {
        if (list1.isEmpty() && list2.isEmpty()) {
            return Collections.emptyList();
        }
        if (list1.isEmpty()) {
            //noinspection unchecked
            return (List<T>) list2;
        }
        if (list2.isEmpty()) {
            //noinspection unchecked
            return (List<T>) list1;
        }

        int size1 = list1.size();
        int size = size1 + list2.size();

        return new AbstractList<>() {
            @Override
            public T get(int index) {
                if (index < size1) {
                    return list1.get(index);
                }

                return list2.get(index - size1);
            }

            @Override
            public int size() {
                return size;
            }
        };
    }

    @SafeVarargs
    public static <T extends @Nullable Object> Iterator<T> concatIterators(Iterator<T>... iterators) {
        return new SequenceIterator<>(iterators);
    }

    public static <T extends @Nullable Object> Iterator<T> concatIterators(Collection<Iterator<T>> iterators) {
        return new SequenceIterator<>(iterators);
    }

    public static <T extends @Nullable Object, V extends @Nullable Object>
    List<T> concat(V[] array, Function<V, Collection<? extends T>> fun) {
        return concat(Arrays.asList(array), fun);
    }

    /**
     * @return read-only list consisting of the elements from the collections stored in list added together
     */
    public static <T extends @Nullable Object> List<T> concat(Iterable<? extends Collection<T>> list) {
        List<T> result = new ArrayList<>();
        for (Collection<T> ts : list) {
            result.addAll(ts);
        }
        return result.isEmpty() ? Collections.<T>emptyList() : result;
    }

    /**
     * @param appendTail specify whether additional values should be appended in front or after the list
     * @return read-only list consisting of the elements from specified list with some additional values
     * @deprecated Use {@link #append(List, Object[])} or {@link #prepend(List, Object[])} instead
     */
    @Deprecated
    @SafeVarargs
    public static <T extends @Nullable Object> List<T> concat(boolean appendTail, List<? extends T> list, T... values) {
        return appendTail ? concat(list, list(values)) : concat(list(values), list);
    }

    /**
     * @return read-only list consisting of the lists added together
     */
    public static <T extends @Nullable Object> List<T> concat(List<List<? extends T>> lists) {
        @SuppressWarnings("unchecked") List<? extends T>[] array = lists.toArray(new List[lists.size()]);
        return concat(array);
    }

    /**
     * @return read-only list consisting of the lists (made by listGenerator) added together
     */
    public static <T extends @Nullable Object, V extends @Nullable Object>
    List<T> concat(Iterable<? extends V> list, Function<V, Collection<? extends T>> listGenerator) {
        List<T> result = new ArrayList<>();
        for (V v : list) {
            result.addAll(listGenerator.apply(v));
        }
        return result.isEmpty() ? List.of() : result;
    }

    @SafeVarargs
    public static <T extends @Nullable Object> List<T> list(T... items) {
        return Arrays.asList(items);
    }

    public static <T extends @Nullable Object> T[] toArray(@Nullable Collection<T> c, IntFunction<? extends T[]> factory) {
        return c != null ? c.toArray(factory.apply(c.size())) : factory.apply(0);
    }

    public static <T> @Nullable T getFirstItem(@Nullable Collection<T> items) {
        return getFirstItem(items, null);
    }

    public static <T> @Nullable T getFirstItem(@Nullable List<T> items) {
        return isEmpty(items) ? null : items.get(0);
    }

    public static <T> @Nullable T getFirstItem(@Nullable Collection<T> items, @Nullable T defaultResult) {
        return isEmpty(items) ? defaultResult : items.iterator().next();
    }

    /**
     * @return read-only list consisting of the elements from the array converted by mapping with nulls filtered out
     */
    public static <T extends @Nullable Object, V> List<V> mapNotNull(T[] array, Function<T, @Nullable V> mapping) {
        return mapNotNull(Arrays.asList(array), mapping);
    }

    /**
     * @return read-only list consisting of the elements from the array converted by mapping with nulls filtered out
     */
    public static <T extends @Nullable Object, V>
    List<V> mapNotNull(Collection<? extends T> iterable, Function<T, @Nullable V> mapping) {
        if (iterable.isEmpty()) {
            return Collections.emptyList();
        }

        List<V> result = new ArrayList<>(iterable.size());
        for (T t : iterable) {
            V o = mapping.apply(t);
            if (o != null) {
                result.add(o);
            }
        }
        return result.isEmpty() ? List.of() : result;
    }

    /**
     * @return read-only list consisting of the elements from the array converted by mapping with nulls filtered out
     */
    public static <T extends @Nullable Object, V> V[] mapNotNull(T[] array, Function<T, @Nullable V> mapping, V[] emptyArray) {
        List<V> result = new ArrayList<>(array.length);
        for (T t : array) {
            V v = mapping.apply(t);
            if (v != null) {
                result.add(v);
            }
        }
        if (result.isEmpty()) {
            assert emptyArray.length == 0 : "You must pass an empty array";
            return emptyArray;
        }
        return result.toArray(emptyArray);
    }

    public static <T extends @Nullable Object> boolean process(Iterable<? extends T> iterable, Predicate<T> processor) {
        for (T t : iterable) {
            if (!processor.test(t)) {
                return false;
            }
        }
        return true;
    }

    public static <T extends @Nullable Object> boolean process(List<? extends T> list, Predicate<T> processor) {
        //noinspection ForLoopReplaceableByForEach
        for (int i = 0, size = list.size(); i < size; i++) {
            T t = list.get(i);
            if (!processor.test(t)) {
                return false;
            }
        }
        return true;
    }

    public static <T extends @Nullable Object> boolean process(T[] iterable, Predicate<? super T> processor) {
        for (T t : iterable) {
            if (!processor.test(t)) {
                return false;
            }
        }
        return true;
    }

    public static <T extends @Nullable Object> boolean process(Iterator<T> iterator, Predicate<? super T> processor) {
        while (iterator.hasNext()) {
            if (!processor.test(iterator.next())) {
                return false;
            }
        }
        return true;
    }

    public static <K, V> Map<K, V> newMapFromValues(Iterator<V> values, Function<V, K> keyConverter) {
        return fillMapWithValues(new HashMap<>(), values, keyConverter);
    }

    public static <K, V> Map<K, V> fillMapWithValues(Map<K, V> map, Iterator<V> values, Function<V, K> keyConverter) {
        while (values.hasNext()) {
            V value = values.next();
            map.put(keyConverter.apply(value), value);
        }
        return map;
    }

    public static <K extends @Nullable Object, V extends @Nullable Object>
    Map<K, Set<V>> classify(Iterator<V> iterator, Function<V, K> keyConverter) {
        Map<K, Set<V>> hashMap = new LinkedHashMap<>();
        while (iterator.hasNext()) {
            V value = iterator.next();
            K key = keyConverter.apply(value);
            Set<V> set = hashMap.get(key);
            if (set == null) {
                hashMap.put(key, set = new LinkedHashSet<>()); // ordered set!!
            }
            set.add(value);
        }
        return hashMap;
    }

    public static <T> int indexOf(List<? extends T> list, T object) {
        return indexOf(list, t -> t.equals(object));
    }

    public static <T extends @Nullable Object> int indexOf(List<? extends T> list, Predicate<? super T> condition) {
        for (int i = 0, listSize = list.size(); i < listSize; i++) {
            T t = list.get(i);
            if (condition.test(t)) {
                return i;
            }
        }
        return -1;
    }

    public static <T extends @Nullable Object> int lastIndexOf(List<T> list, Predicate<? super T> condition) {
        for (int i = list.size() - 1; i >= 0; i--) {
            T t = list.get(i);
            if (condition.test(t)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * @return read-only list consisting of the elements from all of the collections
     */
    public static <E extends @Nullable Object> List<E> flatten(Iterable<? extends Collection<? extends E>> collections) {
        int totalSize = 0;
        for (Collection<? extends E> list : collections) {
            totalSize += list.size();
        }
        List<E> result = new ArrayList<>(totalSize);
        for (Collection<? extends E> list : collections) {
            result.addAll(list);
        }

        return result.isEmpty() ? List.of() : result;
    }

    public static <K extends @Nullable Object, V extends @Nullable Object>
    MultiMap<K, V> groupBy(Iterable<V> collection, Function<V, K> grouper) {
        MultiMap<K, V> result = MultiMap.createLinked();
        for (V data : collection) {
            K key = grouper.apply(data);
            if (key == null) {
                continue;
            }
            result.putValue(key, data);
        }

        if (!result.isEmpty() && result.keySet().iterator().next() instanceof Comparable) {
            return new KeyOrderedMultiMap<>(result);
        }
        return result;
    }

    // returns true if the collection was modified
    public static <T extends @Nullable Object> boolean retainAll(Collection<T> collection, Predicate<? super T> condition) {
        boolean modified = false;

        for (Iterator<T> iterator = collection.iterator(); iterator.hasNext(); ) {
            T next = iterator.next();
            if (!condition.test(next)) {
                iterator.remove();
                modified = true;
            }
        }

        return modified;
    }

    private static class KeyOrderedMultiMap<K, V extends @Nullable Object> extends MultiMap<K, V> {
        public KeyOrderedMultiMap() {
            super(new TreeMap<>());
        }

        public KeyOrderedMultiMap(MultiMap<? extends K, ? extends V> toCopy) {
            super(new TreeMap<>());
            putAllValues(toCopy);
        }

        public NavigableSet<K> navigableKeySet() {
            //noinspection unchecked
            return ((TreeMap) myMap).navigableKeySet();
        }
    }

    public static <T> @Nullable T iterateAndGetLastItem(Iterable<T> items) {
        Iterator<T> itr = items.iterator();
        T res = null;
        while (itr.hasNext()) {
            res = itr.next();
        }

        return res;
    }

    public static <T extends @Nullable Object> T[] copyAndClear(Collection<T> collection, ArrayFactory<T> factory, boolean clear) {
        int size = collection.size();
        T[] a = factory.create(size);
        if (size > 0) {
            a = collection.toArray(a);
            if (clear) {
                collection.clear();
            }
        }
        return a;
    }

    /**
     * Returns the only item from the collection or null if collection is empty or contains more than one item
     *
     * @param items collection to get the item from
     * @param <T>   type of collection element
     * @return the only collection element or null
     */
    public static <T> @Nullable T getOnlyItem(@Nullable Collection<? extends T> items) {
        return getOnlyItem(items, null);
    }

    public static <T> @Nullable T getOnlyItem(@Nullable Collection<? extends T> items, @Nullable T defaultResult) {
        return items == null || items.size() != 1 ? defaultResult : items.iterator().next();
    }

    /**
     * @return read-only collection consisting of elements from both collections
     */
    public static <T extends @Nullable Object>
    Collection<T> intersection(Collection<? extends T> collection1, Collection<? extends T> collection2) {
        List<T> result = new ArrayList<>();
        for (T t : collection1) {
            if (collection2.contains(t)) {
                result.add(t);
            }
        }
        return result.isEmpty() ? List.of() : result;
    }

    public static <T extends @Nullable Object> boolean all(T[] collection, Predicate<? super T> condition) {
        for (T t : collection) {
            if (!condition.test(t)) {
                return false;
            }
        }
        return true;
    }

    public static <T extends @Nullable Object> boolean all(Collection<? extends T> collection, Predicate<? super T> condition) {
        for (T t : collection) {
            if (!condition.test(t)) {
                return false;
            }
        }
        return true;
    }

    public static <V extends @Nullable Object> boolean any(Iterable<V> items, Predicate<? super V> predicate) {
        for (V item : items) {
            if (predicate.test(item)) {
                return true;
            }
        }
        return false;
    }

    public static <K extends @Nullable Object, V extends @Nullable Object>
    boolean any(Map<K, V> map, Predicate<Map.Entry<K, V>> predicate) {
        if (map.isEmpty()) {
            return false;
        }

        for (Map.Entry<K, V> element : map.entrySet()) {
            if (predicate.test(element)) {
                return true;
            }
        }
        return false;
    }

    /**
     * prepend values in front of the list
     *
     * @return read-only list consisting of values and the elements from specified list
     */
    @SafeVarargs
    public static <T extends @Nullable Object> List<T> prepend(List<? extends T> list, T... values) {
        return concat(list(values), list);
    }

    public static <T extends @Nullable Object> List<T> filterIsInstance(Collection<?> collection, Class<? extends T> aClass) {
        //noinspection unchecked
        return filter((Collection<T>) collection, Predicates.instanceOf(aClass));
    }

    public static <T extends @Nullable Object> List<T> filterIsInstance(Object[] collection, Class<? extends T> aClass) {
        //noinspection unchecked
        return (List<T>) filter(collection, Predicates.instanceOf(aClass));
    }

    public static <T extends @Nullable Object> void removeDuplicates(Collection<T> collection) {
        Set<T> collected = new HashSet<>();
        for (Iterator<T> iterator = collection.iterator(); iterator.hasNext(); ) {
            T t = iterator.next();
            if (!collected.contains(t)) {
                collected.add(t);
            }
            else {
                iterator.remove();
            }
        }
    }

    public static <T extends @Nullable Object, E extends @Nullable Object>
    Iterable<Pair<T, E>> zip(Iterable<T> iterable1, Iterable<E> iterable2) {
        return () -> new Iterator<>() {
            private final Iterator<T> i1 = iterable1.iterator();
            private final Iterator<E> i2 = iterable2.iterator();

            @Override
            public boolean hasNext() {
                return i1.hasNext() && i2.hasNext();
            }

            @Override
            public Pair<T, E> next() {
                return Pair.create(i1.next(), i2.next());
            }

            @Override
            public void remove() {
                i1.remove();
                i2.remove();
            }
        };
    }

    /**
     * @return read-only list consisting of the elements from the iterable converted by mapping with nulls filtered out
     */
    public static <T extends @Nullable Object, V> List<V> mapNotNull(Iterable<? extends T> iterable, Function<T, @Nullable V> mapping) {
        List<V> result = new ArrayList<>();
        for (T t : iterable) {
            V o = mapping.apply(t);
            if (o != null) {
                result.add(o);
            }
        }
        return result.isEmpty() ? List.of() : result;
    }

    public static <T extends @Nullable Object> int count(Iterable<T> iterable, Predicate<? super T> condition) {
        int count = 0;
        for (T t : iterable) {
            if (condition.test(t)) {
                count++;
            }
        }
        return count;
    }

    public static <T extends @Nullable Object> List<T> dropWhile(Iterable<T> target, Predicate<T> predicate) {
        boolean yielding = false;
        List<T> list = new ArrayList<>();
        for (T item : target) {
            if (yielding) {
                list.add(item);
            }
            else if (!predicate.test(item)) {
                list.add(item);
                yielding = true;
            }
        }
        return list;
    }

    public static <T> Collection<T> toCollection(Iterable<T> iterable) {
        return iterable instanceof Collection ? (Collection<T>) iterable : copy(new ArrayList<>(), iterable);
    }

    @SafeVarargs
    public static <T> boolean removeAll(Collection<T> collection, T... elements) {
        boolean modified = false;
        for (T element : elements) {
            modified |= collection.remove(element);
        }
        return modified;
    }

    public static <T extends @Nullable Object> void processSortedListsInOrder(
        List<? extends T> list1,
        List<? extends T> list2,
        Comparator<? super T> comparator,
        boolean mergeEqualItems,
        Consumer<? super T> processor
    ) {
        int index1 = 0;
        int index2 = 0;
        while (index1 < list1.size() || index2 < list2.size()) {
            T e;
            if (index1 >= list1.size()) {
                e = list2.get(index2++);
            }
            else if (index2 >= list2.size()) {
                e = list1.get(index1++);
            }
            else {
                T element1 = list1.get(index1);
                T element2 = list2.get(index2);
                int c = comparator.compare(element1, element2);
                if (c == 0) {
                    index1++;
                    index2++;
                    if (mergeEqualItems) {
                        e = element1;
                    }
                    else {
                        processor.accept(element1);
                        e = element2;
                    }
                }
                else if (c < 0) {
                    e = element1;
                    index1++;
                }
                else {
                    e = element2;
                    index2++;
                }
            }
            processor.accept(e);
        }
    }

    /**
     * @return read-only collection consisting of elements from the 'from' collection which are absent from the 'what' collection
     */
    public static <T extends @Nullable Object> Collection<T> subtract(Collection<T> from, Collection<T> what) {
        Set<T> set = new HashSet<>(from);
        set.removeAll(what);
        return set.isEmpty() ? List.of() : set;
    }
}
