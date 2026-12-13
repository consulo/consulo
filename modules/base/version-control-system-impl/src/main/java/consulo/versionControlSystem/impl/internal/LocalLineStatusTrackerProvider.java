// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.document.Document;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

/**
 * Allows overriding created trackers for particular files.
 * <p>
 * Trackers are created on UI thread on request (ex: when editor is opened).
 * Providers may implement {@link LineStatusTrackerContentLoader} to use {@link LineStatusTrackerManager} mechanism for loading necessary
 * information on a pooled thread.
 *
 * @see LineStatusTrackerSettingListener
 * @see consulo.versionControlSystem.VcsBaseContentProvider
 */
@ExtensionAPI(ComponentScope.PROJECT)
public interface LocalLineStatusTrackerProvider {
    boolean isTrackedFile(VirtualFile file);

    boolean isMyTracker(LocalLineStatusTrackerImpl tracker);

    /**
     * @param document the document of the {@code file}, which the new tracker follows
     */
    @RequiredUIAccess
    @Nullable LocalLineStatusTrackerImpl createTracker(VirtualFile file, Document document);
}
