/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors.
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
package consulo.fileEditor.impl.internal;

/**
 * The merge of one conflict, from the preparation of a VFS change to the application of the change.
 */
sealed interface MergeAttempt permits ResolvedConflict, MergeAttempt.Failed {
    /**
     * Call it after the reload, because the reload applies a resolved conflict.
     */
    AutomergeResult result();

    /**
     * The merge did not run, or it found no resolution.
     */
    record Failed(AutomergeResult result) implements MergeAttempt {
    }

    enum AutomergeResult {
        MERGED,
        /**
         * A merge was found, but the document or the file changed before it could be applied.
         */
        NOT_APPLIED,
        NOT_FROM_REFRESH,
        NOT_PREFETCHED,
        NO_COMMON_TEXT,
        CONFLICTING_CHANGES
    }
}
