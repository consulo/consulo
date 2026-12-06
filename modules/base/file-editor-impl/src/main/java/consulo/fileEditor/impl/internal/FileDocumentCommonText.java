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

import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

/**
 * The text that the file and the document last had in common - when the document was loaded, reloaded or saved.
 * {@link MemoryDiskConflictResolver} merges against it.
 */
final class FileDocumentCommonText {
    private static final Key<CharSequence> LAST_COMMON_TEXT_KEY = Key.create("LAST_COMMON_TEXT_KEY");

    private FileDocumentCommonText() {
    }

    static void rememberLastCommonText(VirtualFile file, Document document) {
        if (!MemoryDiskConflictResolver.isMergeEnabled()) {
            return;
        }
        // the text comes first: an edit landing here then fails the stamp check, instead of becoming the common text
        CharSequence text = document.getImmutableCharSequence();
        if (document.getModificationStamp() != file.getModificationStamp()) {
            return;
        }
        // a preview holds only a prefix of the file, which would silently truncate everything past it once merged
        if (FileDocumentManager.getInstance().isPartialPreviewOfALargeFile(document)) {
            return;
        }
        // the document text is a persistent rope, so this snapshot shares its structure with subsequent revisions
        // and only the edited parts are retained twice
        document.putUserData(LAST_COMMON_TEXT_KEY, text);
    }

    static @Nullable CharSequence getLastKnownCommonText(Document document) {
        return document.getUserData(LAST_COMMON_TEXT_KEY);
    }
}
