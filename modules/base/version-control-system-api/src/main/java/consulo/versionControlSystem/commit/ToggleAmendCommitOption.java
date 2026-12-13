// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.commit;

import consulo.disposer.Disposable;
import consulo.ui.CheckBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.checkin.CheckinProjectPanel;
import consulo.versionControlSystem.localize.VcsLocalize;

public class ToggleAmendCommitOption {
    private final AmendCommitHandler myAmendCommitHandler;
    private final CheckBox myCheckBox;

    @RequiredUIAccess
    public ToggleAmendCommitOption(CheckinProjectPanel commitPanel, Disposable parent) {
        myAmendCommitHandler = commitPanel.getCommitWorkflowHandler().getAmendCommitHandler();

        myCheckBox = CheckBox.create(VcsLocalize.commitAmendCommit());
        myCheckBox.setToolTipText(VcsLocalize.commitTooltipMergeThisCommitWithThePreviousOne());

        myCheckBox.addValueListener(event -> myAmendCommitHandler.setCommitToAmend(
            Boolean.TRUE.equals(event.getValue()) ? CommitToAmend.Last.Unknown.INSTANCE : CommitToAmend.None.INSTANCE
        ));
        myAmendCommitHandler.addAmendCommitModeListener(
            () -> myCheckBox.setValue(myAmendCommitHandler.getCommitToAmend() instanceof CommitToAmend.Last),
            parent
        );
    }

    public CheckBox getComponent() {
        return myCheckBox;
    }

    public static boolean isAmendCommitOptionSupported(CheckinProjectPanel commitPanel, AmendCommitAware amendAware) {
        return !commitPanel.isNonModalCommit() && amendAware.isAmendCommitSupported();
    }
}
