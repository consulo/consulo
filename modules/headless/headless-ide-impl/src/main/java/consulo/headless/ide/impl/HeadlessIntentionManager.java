/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.headless.ide.impl;

import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.intention.IntentionManager;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.ui.ex.action.AnAction;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The production {@code IntentionManagerImpl} lives in {@code consulo.ide.impl}, together with the settings and the
 * option actions it offers. Headlessly every registered intention is enabled and offers no options, which is enough
 * for the alt-enter computation to query them.
 *
 * @author VISTALL
 */
public class HeadlessIntentionManager extends IntentionManager {
    private final Application myApplication;

    public HeadlessIntentionManager(Application application) {
        myApplication = application;
    }

    @Override
    public List<IntentionTool> getAvailableIntentionTools() {
        return myApplication.getExtensionList(IntentionTool.class);
    }

    @Override
    public List<LocalQuickFix> getStandardIntentionOptions(HighlightDisplayKey displayKey, PsiElement context) {
        return List.of();
    }

    @Override
    public @Nullable LocalQuickFix createFixAllIntention(InspectionToolWrapper toolWrapper, QuickFix<?> fix) {
        return null;
    }

    @Override
    public List<AnAction> createActions(IntentionTool tool, Editor editor, PsiFile file) {
        return List.of();
    }

    @Override
    public LocalQuickFix createCleanupAllIntention() {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<LocalQuickFix> getCleanupIntentionOptions() {
        return List.of();
    }
}
