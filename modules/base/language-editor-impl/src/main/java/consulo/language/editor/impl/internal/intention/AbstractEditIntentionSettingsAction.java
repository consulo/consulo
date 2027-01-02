// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.intention;

import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.intention.IntentionTool;

public abstract class AbstractEditIntentionSettingsAction implements LocalQuickFix {
    protected final IntentionTool myTool;

    protected AbstractEditIntentionSettingsAction(IntentionTool tool) {
        myTool = tool;
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }
}
