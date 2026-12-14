// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.util.collection;

/**
 * A data structure holding references that can be garbage-collected.
 */
public interface ReferenceQueueable {
    /**
     * Process internal reference queues and remove stale references from the datastructures inside.
     * E.g., in the case of a soft-key map, this method will remove key/value associations where the key was garbage-collected.
     * @return true if some references were collected, false otherwise
     */
    boolean processQueue();
}
