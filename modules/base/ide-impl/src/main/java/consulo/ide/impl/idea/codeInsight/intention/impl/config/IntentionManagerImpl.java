/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.ide.impl.idea.codeInsight.intention.impl.config;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.ide.impl.idea.codeInsight.daemon.impl.CleanupOnScopeIntention;
import consulo.ide.impl.idea.codeInsight.daemon.impl.EditCleanupProfileIntentionAction;
import consulo.ide.impl.idea.codeInspection.actions.CleanupAllIntention;
import consulo.ide.impl.idea.codeInspection.actions.CleanupInspectionIntention;
import consulo.ide.impl.idea.codeInspection.actions.RunInspectionIntention;
import consulo.ide.impl.idea.codeInspection.ex.DisableInspectionToolAction;
import consulo.ide.impl.idea.codeInspection.ex.EditInspectionToolsSettingsAction;
import consulo.ide.impl.idea.ide.actions.ApplyIntentionAction;
import consulo.language.editor.inspection.GlobalSimpleInspectionTool;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.inspection.scheme.GlobalInspectionToolWrapper;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.inspection.scheme.LocalInspectionToolWrapper;
import consulo.language.editor.intention.IntentionManager;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.internal.intention.IntentionManagerSettings;
import consulo.language.editor.internal.intention.IntentionToolItem;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.ui.ex.action.AnAction;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

import java.util.ArrayList;
import java.util.List;

/**
 * @author dsl
 */
@Singleton
@ServiceImpl
public class IntentionManagerImpl extends IntentionManager {
    private final Application myApplication;
    private final Provider<IntentionManagerSettings> mySettingsProvider;

    @Inject
    public IntentionManagerImpl(Application application, Provider<IntentionManagerSettings> settingsProvider) {
        myApplication = application;
        mySettingsProvider = settingsProvider;
    }

    @Override
    public List<LocalQuickFix> getStandardIntentionOptions(HighlightDisplayKey displayKey, PsiElement context) {
        List<LocalQuickFix> options = new ArrayList<>();
        options.add(new EditInspectionToolsSettingsAction(displayKey));
        options.add(new RunInspectionIntention(displayKey));
        options.add(new DisableInspectionToolAction(displayKey));
        return options;
    }

    @Override
    public @Nullable LocalQuickFix createFixAllIntention(InspectionToolWrapper toolWrapper, QuickFix<?> fix) {
        if (toolWrapper instanceof LocalInspectionToolWrapper) {
            return new CleanupInspectionIntention(toolWrapper, fix.getClass(), fix.getName());
        }
        if (toolWrapper instanceof GlobalInspectionToolWrapper globalToolWrapper) {
            return globalToolWrapper.getTool() instanceof GlobalSimpleInspectionTool && fix instanceof LocalQuickFix
                ? new CleanupInspectionIntention(toolWrapper, fix.getClass(), fix.getName())
                : null;
        }
        throw new AssertionError("unknown tool: " + toolWrapper);
    }

    @Override
    public List<IntentionTool> getAvailableIntentionTools() {
        IntentionManagerSettings settings = mySettingsProvider.get();
        List<IntentionTool> result = new ArrayList<>();
        myApplication.getExtensionPoint(IntentionTool.class).forEachExtensionSafe(tool -> {
            if (settings.isEnabled(tool)) {
                result.add(tool);
            }
        });
        return result;
    }

    @Override
    @RequiredReadAction
    public List<AnAction> createActions(IntentionTool tool, Editor editor, PsiFile file) {
        List<AnAction> result = new ArrayList<>();
        for (IntentionToolItem item : IntentionToolItem.collect(tool, file.getProject(), editor, file)) {
            result.add(new ApplyIntentionAction(item, item.getText(), editor, file));
        }
        return result;
    }

    @Override
    public LocalQuickFix createCleanupAllIntention() {
        return CleanupAllIntention.INSTANCE;
    }

    @Override
    public List<LocalQuickFix> getCleanupIntentionOptions() {
        return List.of(EditCleanupProfileIntentionAction.INSTANCE, CleanupOnScopeIntention.INSTANCE);
    }
}
