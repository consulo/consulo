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
package consulo.language.editor.impl.internal.completion;

/**
 * A copy of a file is reparsed for a new text first, and its PSI is changed later: the reparse can run in a read action of
 * a background thread, the change is short.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
@FunctionalInterface
public interface CopyFileUpdateTask {
    /**
     * Changes the PSI of the copy and returns the offsets in it.
     */
    OffsetsInFile ensureUpdatedAndGetNewOffsets();
}
