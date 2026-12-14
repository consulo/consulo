// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.util.collection;

import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * When a key is evicted, {@code objectAssociatedWithEvicted} is the corresponding value.
 * When a value is evicted, {@code objectAssociatedWithEvicted} is the corresponding key.
 */
@FunctionalInterface
public interface EvictionListener<K, V, T> {
    void evicted(Map<K, V> map, int keyHashCode, @Nullable T objectAssociatedWithEvicted);
}
