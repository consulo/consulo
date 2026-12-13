// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal;

import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

public interface LineStatusTrackerContentLoader extends LocalLineStatusTrackerProvider {
    @Nullable ContentInfo getContentInfo(VirtualFile file);

    boolean shouldBeUpdated(@Nullable ContentInfo oldInfo, ContentInfo newInfo);

    @Nullable TrackerContent loadContent(ContentInfo info);

    void setLoadedContent(LocalLineStatusTrackerImpl tracker, TrackerContent content);

    void handleLoadingError(LocalLineStatusTrackerImpl tracker);

    interface ContentInfo {
    }

    interface TrackerContent {
    }
}
