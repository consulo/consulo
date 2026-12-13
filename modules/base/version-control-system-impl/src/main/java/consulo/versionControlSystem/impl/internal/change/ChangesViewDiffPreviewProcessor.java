// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.diff.DiffPlaces;
import consulo.diff.internal.DiffImplUtil;
import consulo.diff.internal.DiffUserDataKeysEx;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.impl.internal.LineStatusTrackerSettingListener;
import consulo.versionControlSystem.impl.internal.change.diff.lst.LocalChangeListDiffTool;
import consulo.versionControlSystem.impl.internal.change.ui.TreeHandlerChangesTreeTracker;
import consulo.versionControlSystem.impl.internal.change.ui.TreeHandlerDiffRequestProcessor;
import consulo.versionControlSystem.impl.internal.change.ui.UnifiedChangesTree;

public class ChangesViewDiffPreviewProcessor extends TreeHandlerDiffRequestProcessor {
    private final boolean myIsInEditor;

    private boolean myAllowExcludeFromCommit = false;

    @RequiredUIAccess
    public ChangesViewDiffPreviewProcessor(UnifiedChangesTree changesView, boolean isInEditor) {
        super(isInEditor ? DiffPlaces.DEFAULT : DiffPlaces.CHANGES_VIEW, changesView, ChangesViewDiffPreviewHandler.INSTANCE);
        myIsInEditor = isInEditor;

        putContextUserData(DiffUserDataKeysEx.LAST_REVISION_WITH_LOCAL, true);

        getProject().getMessageBus().connect(this)
            .subscribe(LineStatusTrackerSettingListener.class, new MyLineStatusTrackerSettingsListener());

        new TreeHandlerChangesTreeTracker(myTree, this, myHandler).track();
    }

    public boolean isInEditor() {
        return myIsInEditor;
    }

    @Override
    public boolean forceKeepCurrentFileWhileFocused() {
        return true;
    }

    @RequiredUIAccess
    public void setAllowExcludeFromCommit(boolean value) {
        myAllowExcludeFromCommit = value;
        updateAllowExcludeFromCommit();
    }

    @RequiredUIAccess
    private void updateAllowExcludeFromCommit() {
        boolean value = myAllowExcludeFromCommit;
        if (DiffImplUtil.isUserDataFlagSet(LocalChangeListDiffTool.ALLOW_EXCLUDE_FROM_COMMIT, getContext()) == value) {
            return;
        }
        getContext().putUserData(LocalChangeListDiffTool.ALLOW_EXCLUDE_FROM_COMMIT, value);
        fireDiffSettingsChanged();
    }

    @RequiredUIAccess
    private void fireDiffSettingsChanged() {
        dropCaches();
        updateRequest(true);
    }

    private class MyLineStatusTrackerSettingsListener implements LineStatusTrackerSettingListener {
        @Override
        public void settingsUpdated() {
            fireDiffSettingsChanged();
        }
    }
}
