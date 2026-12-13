// Copyright 2000-2022 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.lineStatus;

import consulo.diff.util.Side;
import consulo.disposer.Disposable;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.change.LocalChangeList;
import org.jspecify.annotations.Nullable;

import java.util.BitSet;
import java.util.EventListener;
import java.util.List;

/**
 * Tracker that is used for "Partial Changelist" and "Partial Commit" features, allowing to commit a subset of file's changed lines.
 * <p>
 * The tracker stores changelists ids, see {@code ChangeListWorker.PartialChangeTracker}.
 *
 * @see PartialChangesUtil
 * @see LineStatusTrackerManagerI#arePartialChangelistsEnabled()
 */
public interface PartialLocalLineStatusTracker extends LineStatusTrackerI {
    List<String> getAffectedChangeListsIds();

    void moveToChangelist(VcsRange range, LocalChangeList changelist);

    void moveToChangelist(BitSet lines, LocalChangeList changelist);


    ExclusionState getExcludedFromCommitState(String changelistId);

    void setExcludedFromCommit(boolean isExcluded);

    void setExcludedFromCommit(String changelistId, boolean isExcluded);

    void setExcludedFromCommit(VcsRange range, boolean isExcluded);

    void setExcludedFromCommit(BitSet lines, boolean isExcluded);

    void setPartiallyExcludedFromCommit(BitSet lines, Side side, boolean isExcluded);

    /**
     * @return {@code false} if file can be committed as is
     */
    boolean hasPartialChangesToCommit();

    @RequiredUIAccess
    PartialCommitHelper handlePartialCommit(Side side, List<String> changelistIds, boolean honorExcludedFromCommit);

    @Nullable String getChangesToBeCommitted(Side side, List<String> changelistIds, boolean honorExcludedFromCommit);

    @Nullable PartialCommitContent getPartialCommitContent(List<String> changelistIds, boolean honorExcludedFromCommit);

    @RequiredUIAccess
    void rollbackChanges(List<String> changelistsIds, boolean honorExcludedFromCommit);


    void addListener(Listener listener, Disposable disposable);

    void addListener(LineStatusTrackerListener listener, Disposable disposable);

    /**
     * The threading of the events is VERY delicate. Take no additional locks inside to avoid deadlocks.
     */
    interface Listener extends EventListener {
        default void onBecomingValid(PartialLocalLineStatusTracker tracker) {
        }

        default void onChangeListsChange(PartialLocalLineStatusTracker tracker) {
        }

        default void onChangeListMarkerChange(PartialLocalLineStatusTracker tracker) {
        }

        default void onExcludedFromCommitChange(PartialLocalLineStatusTracker tracker) {
        }
    }
}
