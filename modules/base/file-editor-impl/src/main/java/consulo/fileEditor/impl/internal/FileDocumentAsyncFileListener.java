/*
 * Copyright 2013-2022 consulo.io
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

import consulo.annotation.component.ExtensionImpl;
import consulo.application.progress.ProgressManager;
import consulo.document.Document;
import consulo.document.internal.RecomputeFileTypeMarker;
import consulo.document.FileDocumentManager;
import consulo.document.impl.DocumentImpl;
import consulo.logging.Logger;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.ObjectUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.event.*;
import consulo.virtualFileSystem.fileType.FileTypeRegistry;
import consulo.virtualFileSystem.fileType.UnknownFileType;
import consulo.virtualFileSystem.internal.PersistentFS;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@ExtensionImpl
public final class FileDocumentAsyncFileListener implements AsyncFileListener {
    private static final Logger LOG = Logger.getInstance(FileDocumentAsyncFileListener.class);

    private final FileDocumentManagerImpl myFileDocumentManager;

    private final FileTypeRegistry myFileTypeRegistry;

    @Inject
    FileDocumentAsyncFileListener(FileTypeRegistry fileTypeRegistry, FileDocumentManager fileDocumentManager) {
        myFileTypeRegistry = fileTypeRegistry;
        myFileDocumentManager = (FileDocumentManagerImpl) fileDocumentManager;
    }

    @Override
    public ChangeApplier prepareChange(List<? extends VFileEvent> events) {
        MemoryDiskConflictResolver conflictResolver = myFileDocumentManager.myConflictResolver;
        ContentPrefetcher prefetcher = new ContentPrefetcher(myFileDocumentManager);
        List<VirtualFile> toRecompute = new ArrayList<>();
        Map<VirtualFile, Document> strongRefsToDocuments = new HashMap<>();
        Map<VirtualFile, MergeAttempt> mergeAttempts = new HashMap<>();
        List<VFileContentChangeEvent> contentChanges = ContainerUtil.findAll(events, VFileContentChangeEvent.class);
        for (VFileContentChangeEvent event : contentChanges) {
            ProgressManager.checkCanceled();
            VirtualFile virtualFile = event.getFile();

            // when an empty unknown file is written into, re-run file type detection
            long lastRecordedLength = PersistentFS.getInstance().getLastRecordedLength(virtualFile);
            if (lastRecordedLength == 0 && myFileTypeRegistry.isFileOfType(virtualFile, UnknownFileType.INSTANCE)) { // check file type last to avoid content detection running
                toRecompute.add(virtualFile);
            }

            prepareForRangeMarkerUpdate(strongRefsToDocuments, virtualFile);
            // read the new content here, in a read action, to keep the disk read out of the write action below
            PrefetchedContent prefetched = prefetcher.prefetch(event, toRecompute);

            MergeAttempt attempt = conflictResolver.tryMerge(event, prefetched);
            if (attempt != null) {
                mergeAttempts.put(virtualFile, attempt);
            }
        }

        return new ChangeApplier() {
            @Override
            public void beforeVfsChange() {
                for (VFileContentChangeEvent event : contentChanges) {
                    // new range markers could've appeared after "prepareChange" in some read action
                    prepareForRangeMarkerUpdate(strongRefsToDocuments, event.getFile());
                    if (FileDocumentManagerImpl.ourConflictsSolverEnabled) {
                        conflictResolver.scheduleConflictDialog(event);
                    }
                }

                for (VirtualFile file : toRecompute) {
                    file.putUserData(RecomputeFileTypeMarker.MUST_RECOMPUTE_FILE_TYPE, Boolean.TRUE);
                }
            }

            @Override
            @RequiredUIAccess
            public void afterVfsChange() {
                for (VFileEvent event : events) {
                    if (event instanceof VFileContentChangeEvent cce && cce.getFile().isValid()) {
                        VirtualFile changedFile = cce.getFile();
                        PrefetchedContent prefetched = prefetcher.getPrefetched(changedFile);
                        // removes, so that each attempt reports once
                        MergeAttempt attempt = mergeAttempts.remove(changedFile);
                        ResolvedConflict resolved = attempt instanceof ResolvedConflict conflict ? conflict : null;
                        myFileDocumentManager.contentsChanged(cce, prefetched, resolved);
                        if (attempt != null) {
                            LOG.info("automerge of " + changedFile.getName() + ": " + attempt.result());
                        }
                    }
                    else if (event instanceof VFileDeleteEvent de && de.getFile().isValid()) {
                        myFileDocumentManager.fileDeleted(de);
                    }
                    else if (event instanceof VFilePropertyChangeEvent pce && pce.getFile().isValid()) {
                        myFileDocumentManager.propertyChanged(pce);
                    }
                }
                ObjectUtil.reachabilityFence(strongRefsToDocuments);
            }
        };
    }

    private void prepareForRangeMarkerUpdate(Map<VirtualFile, Document> strongRefsToDocuments, VirtualFile virtualFile) {
        Document document = myFileDocumentManager.getCachedDocument(virtualFile);
        if (document == null && DocumentImpl.areRangeMarkersRetainedFor(virtualFile)) {
            // re-create document with the old contents prior to this event
            // then contentChanged() will diff the document with the new contents and update the markers
            document = myFileDocumentManager.getDocument(virtualFile);
        }
        // save document strongly to make it live until contentChanged()
        if (document != null) {
            strongRefsToDocuments.put(virtualFile, document);
        }
    }
}
