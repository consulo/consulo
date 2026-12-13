// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.diff.impl.internal.CacheDiffRequestProcessor;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.FilePath;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A diff request processor that shows one change out of many.
 */
public abstract class UpdatableMultipleChangesDiffRequestProcessor extends CacheDiffRequestProcessor.Simple implements DiffPreviewUpdateProcessor {
    @RequiredUIAccess
    public UpdatableMultipleChangesDiffRequestProcessor(@Nullable Project project, String place) {
        super(project, place);
    }

    /**
     * The presentable name of the change that the processor shows now, or {@code null} if it shows no change.
     * The diff editor tab uses this name as its title.
     * <p>
     * An implementation must publish the name safely. The editor tab title provider reads it off the UI thread.
     * A caller outside the UI thread can get a stale name, because the shown change can change right after the read.
     */
    public abstract @Nullable String getCurrentChangeName();

    /**
     * The 0-based position of the change that the processor shows now among the changes that the diff toolbar reaches.
     * The value is {@code -1} if the position is unknown.
     */
    @RequiredUIAccess
    public abstract int getCurrentChangeIndex();

    /**
     * The paths of all the changes that the processor can show, in navigation order.
     * The value is {@code null} if the processor cannot list its changes.
     */
    @RequiredUIAccess
    public @Nullable List<FilePath> getAllChangePaths() {
        return null;
    }

    /**
     * Shows the first change at {@code path} and selects it in the view that the processor follows.
     * Returns {@code false} if there is no such change, or the processor cannot switch to it.
     */
    @RequiredUIAccess
    public boolean showChange(FilePath path) {
        return false;
    }
}
