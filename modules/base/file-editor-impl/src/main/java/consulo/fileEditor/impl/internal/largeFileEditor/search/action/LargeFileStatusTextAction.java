// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.fileEditor.impl.internal.largeFileEditor.search.action;

import consulo.fileEditor.impl.internal.search.StatusTextAction;
import consulo.fileEditor.internal.largeFileEditor.LfeSearchManager;
import consulo.localize.LocalizeValue;
import consulo.ui.Label;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.util.lang.StringUtil;

public final class LargeFileStatusTextAction extends StatusTextAction {
    private final LfeSearchManager searchManager;

    public LargeFileStatusTextAction(LfeSearchManager searchManager) {
        super();
        this.searchManager = searchManager;
    }

    @Override
    @RequiredUIAccess
    public void update(AnActionEvent e) {
        searchManager.updateStatusText();
        String statusText = searchManager.getStatusText();

        if (e.getPresentation().getClientProperty(COMPONENT_KEY) instanceof Label label) {
            label.setText(LocalizeValue.of(statusText));
            label.setVisible(StringUtil.isNotEmpty(statusText));
        }
    }
}
