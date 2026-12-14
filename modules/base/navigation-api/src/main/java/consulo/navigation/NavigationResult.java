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
package consulo.navigation;

import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a navigation gives: whether it was done, and what it has to show for it - kept by key. A navigation into an editor
 * keeps the editor there, so whoever started the navigation can go on working with it:
 * <pre>
 * NavigationRunner.navigate(project, target, true).thenCompose(result -> result.getAsync(Editor.KEY))
 * </pre>
 * A value may come later than the result itself, so it is asked for as a future.
 *
 * @author VISTALL
 * @since 2026-12-14
 */
public final class NavigationResult {
    private final boolean myNavigated;
    private final Map<Key<?>, CompletableFuture<?>> myValues = new ConcurrentHashMap<>();

    private NavigationResult(boolean navigated) {
        myNavigated = navigated;
    }

    public static NavigationResult done() {
        return new NavigationResult(true);
    }

    public static NavigationResult notDone() {
        return new NavigationResult(false);
    }

    public boolean isNavigated() {
        return myNavigated;
    }

    /**
     * Keeps a value for whoever started the navigation.
     */
    public <T> NavigationResult hold(Key<T> key, T value) {
        myValues.put(key, CompletableFuture.completedFuture(value));
        return this;
    }

    /**
     * Keeps a value which is not there yet.
     */
    public <T> NavigationResult holdAsync(Key<T> key, CompletableFuture<T> value) {
        myValues.put(key, value);
        return this;
    }

    public boolean holds(Key<?> key) {
        return myValues.containsKey(key);
    }

    /**
     * @return the value kept by the key; a future done with {@code null} when the navigation kept none
     */
    @SuppressWarnings({"unchecked", "NullAway"})
    public <T> CompletableFuture<@Nullable T> getAsync(Key<T> key) {
        CompletableFuture<?> value = myValues.get(key);
        return value == null ? CompletableFuture.completedFuture(null) : (CompletableFuture<T>) value;
    }
}
