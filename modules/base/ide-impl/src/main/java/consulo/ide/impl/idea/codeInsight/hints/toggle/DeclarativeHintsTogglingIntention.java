// Copyright 2000-2022 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.ide.impl.idea.codeInsight.hints.toggle;

import consulo.application.dumb.DumbAware;
import consulo.codeEditor.Editor;
import consulo.codeEditor.localize.CodeEditorLocalize;
import consulo.language.editor.impl.internal.inlay.DeclarativeInlayHintsPassFactory;
import consulo.language.editor.inlay.DeclarativeInlayHintsSettings;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.LowPriorityAction;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

public class DeclarativeHintsTogglingIntention implements LocalQuickFix, LowPriorityAction, DumbAware {
    private final String myProviderId;
    private final LocalizeValue myProviderName;
    private final boolean myProviderEnabledNow;

    public DeclarativeHintsTogglingIntention(String providerId, LocalizeValue providerName, boolean providerEnabledNow) {
        myProviderId = providerId;
        myProviderName = providerName;
        myProviderEnabledNow = providerEnabledNow;
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }

    @Override
    public LocalizeValue getName() {
        if (myProviderEnabledNow) {
            return CodeEditorLocalize.inlayHintsDeclarativeDisableActionText(myProviderName);
        }
        else {
            return CodeEditorLocalize.inlayHintsDeclarativeEnableActionText(myProviderName);
        }
    }

    @Override
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        Editor editor = descriptor.getEditor();
        DeclarativeInlayHintsSettings settings = DeclarativeInlayHintsSettings.getInstance();
        settings.setProviderEnabled(myProviderId, !myProviderEnabledNow);
        DeclarativeInlayHintsPassFactory.scheduleRecompute(editor, project);
    }
}
