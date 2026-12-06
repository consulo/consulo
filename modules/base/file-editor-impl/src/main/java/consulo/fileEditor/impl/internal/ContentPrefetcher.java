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

import consulo.annotation.access.RequiredReadAction;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.logging.Logger;
import consulo.virtualFileSystem.FileSystemInterface;
import consulo.virtualFileSystem.RawFileLoader;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.event.VFileContentChangeEvent;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One instance serves one VFS event batch, so the content of one batch never reaches another batch.
 */
final class ContentPrefetcher {
    private static final Logger LOG = Logger.getInstance(ContentPrefetcher.class);

    /**
     * Without the limit a large batch, such as a branch switch, holds every changed file in memory.
     */
    private static final long MAX_PREFETCHED_CONTENT_BYTES = 50L * 1024 * 1024;

    private final FileDocumentManager myFileDocumentManager;
    private final Map<VirtualFile, PrefetchedContent> myPrefetchedContents = new HashMap<>();
    private long myPrefetchBudget = MAX_PREFETCHED_CONTENT_BYTES;

    ContentPrefetcher(FileDocumentManager fileDocumentManager) {
        myFileDocumentManager = fileDocumentManager;
    }

    @RequiredReadAction
    @Nullable PrefetchedContent prefetch(VFileContentChangeEvent event, List<VirtualFile> toRecompute) {
        PrefetchedContent prefetched = readContent(event, toRecompute);
        if (prefetched != null) {
            myPrefetchedContents.put(event.getFile(), prefetched);
            myPrefetchBudget -= prefetched.sizeInBytes();
        }
        return prefetched;
    }

    @Nullable PrefetchedContent getPrefetched(VirtualFile file) {
        return myPrefetchedContents.get(file);
    }

    /**
     * Reads through the file system, because the VFS content cache still holds the old content at this point.
     */
    private @Nullable PrefetchedContent readContent(VFileContentChangeEvent event, List<VirtualFile> toRecompute) {
        if (myPrefetchBudget <= 0 || event.isFromSave()) {
            return null;
        }
        if (!event.isFromRefresh()) {
            // a write through VfsUtil.saveText changes the file only after the before events fire.
            // the disk still holds the old content here, so a preload is meaningless
            return null;
        }
        VirtualFile file = event.getFile();
        Document document = myFileDocumentManager.getCachedDocument(file);
        if (document == null) {
            // document is not strongly reachable; no need to read
            return null;
        }
        if (toRecompute.contains(file)) {
            // the file type changes together with the content, so the reload path is still unknown
            return null;
        }
        if (file.getFileType().isBinary()) {
            // a decompiler loads its own text
            return null;
        }
        // the event carries UNDEFINED_TIMESTAMP_OR_LENGTH when it doesn't know the new length
        long newLength = event.getNewLength();
        boolean newLengthKnown = newLength != VFileContentChangeEvent.UNDEFINED_TIMESTAMP_OR_LENGTH;
        long expectedLength = newLengthKnown ? newLength : file.getLength();
        if (expectedLength > myPrefetchBudget) {
            return null;
        }
        if (RawFileLoader.getInstance().isTooLarge(expectedLength)) {
            return null;
        }
        if (!(file.getFileSystem() instanceof FileSystemInterface fileSystem)) {
            return null;
        }
        // a stream and not contentsToByteArray: that reads as many bytes as the file had before this change
        try (InputStream stream = fileSystem.getInputStream(file)) {
            byte[] content = stream.readNBytes((int) expectedLength + 1);
            if (content.length > expectedLength || newLengthKnown && content.length != newLength) {
                // the file changed again after the event appeared; let the write action read it
                return null;
            }
            return new PrefetchedContent(content, event.getModificationStamp());
        }
        catch (IOException e) {
            LOG.debug(e);
            return null;
        }
    }
}
