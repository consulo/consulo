// Copyright 2000-2022 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal;

import consulo.codeEditor.Editor;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.util.ActionUtil;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerI;
import consulo.versionControlSystem.lineStatus.VcsRange;
import org.jspecify.annotations.Nullable;

public final class LineStatusMarkerPopupActions {
    private LineStatusMarkerPopupActions() {
    }

    public abstract static class RangeMarkerAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private final Editor myEditor;
        private final LineStatusTrackerI myRangesSource;
        private final VcsRange myRange;

        public RangeMarkerAction(Editor editor, LineStatusTrackerI rangesSource, VcsRange range, @Nullable String actionId) {
            myEditor = editor;
            myRangesSource = rangesSource;
            myRange = range;
            if (actionId != null) {
                ActionUtil.copyFrom(this, actionId);
            }
        }

        @Override
        public void update(AnActionEvent e) {
            VcsRange newRange = myRangesSource.findRange(myRange);
            e.getPresentation().setEnabled(newRange != null && !myEditor.isDisposed() && isEnabled(myEditor, newRange));
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            VcsRange newRange = myRangesSource.findRange(myRange);
            if (newRange != null) {
                actionPerformed(myEditor, newRange);
            }
        }

        protected abstract boolean isEnabled(Editor editor, VcsRange range);

        @RequiredUIAccess
        protected abstract void actionPerformed(Editor editor, VcsRange range);
    }
}
