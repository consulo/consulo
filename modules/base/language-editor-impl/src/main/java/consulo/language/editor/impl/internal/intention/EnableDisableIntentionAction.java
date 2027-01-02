// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.intention;

import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.internal.intention.IntentionManagerSettings;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

public class EnableDisableIntentionAction extends AbstractEditIntentionSettingsAction {
    public EnableDisableIntentionAction(IntentionTool tool) {
        super(tool);
    }

    @Override
    public LocalizeValue getName() {
        return IntentionManagerSettings.getInstance().isEnabled(myTool)
            ? CodeInsightLocalize.disableIntentionAction(myTool.getName())
            : CodeInsightLocalize.enableIntentionAction(myTool.getName());
    }

    @Override
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        IntentionManagerSettings settings = IntentionManagerSettings.getInstance();
        settings.setEnabled(myTool, !settings.isEnabled(myTool));
    }

    @Override
    public String toString() {
        return getName().get();
    }
}
