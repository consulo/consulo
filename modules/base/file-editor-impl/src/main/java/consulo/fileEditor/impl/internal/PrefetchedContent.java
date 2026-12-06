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

import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.internal.LoadTextUtil;

/**
 * Read in the read part of a VFS refresh, so the write part does not stall on IO.
 */
final class PrefetchedContent {
    private final byte[] myContent;
    private final long myExpectedModificationStamp;

    PrefetchedContent(byte[] content, long expectedModificationStamp) {
        myContent = content;
        myExpectedModificationStamp = expectedModificationStamp;
    }

    long sizeInBytes() {
        return myContent.length;
    }

    /**
     * A detection would store the charset on the file, and this runs before the change reaches the VFS.
     * The line separators become {@code \n}, as {@code LoadTextUtil.loadText} makes them, so the result compares with a document.
     */
    CharSequence decodeText(VirtualFile file) {
        return LoadTextUtil.getTextByBinaryPresentation(myContent, file.getCharset());
    }

    boolean isUpToDate(VirtualFile file) {
        return myExpectedModificationStamp == file.getModificationStamp();
    }
}
