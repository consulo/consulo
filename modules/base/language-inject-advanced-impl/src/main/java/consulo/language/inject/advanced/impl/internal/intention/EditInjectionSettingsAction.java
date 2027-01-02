/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

package consulo.language.inject.advanced.impl.internal.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.Editor;
import consulo.configurable.internal.ShowConfigurableService;
import consulo.fileEditor.util.FileContentUtil;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionHolder;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.intention.LowPriorityAction;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.inject.advanced.LanguageInjectionSupport;
import consulo.language.inject.advanced.impl.internal.InjectionsConfigurable;
import consulo.language.inject.advanced.localize.LanguageInjectAdvancedLocalize;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiLanguageInjectionHost;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;

import java.util.Collections;
import java.util.Objects;

/**
 * @author Gregory.Shrago
 */
@ExtensionImpl
public class EditInjectionSettingsAction extends IntentionTool {
    private static final class EditInjectionSettingsFix implements LocalQuickFix, LowPriorityAction {
        @Override
        public LocalizeValue getName() {
            return LanguageInjectAdvancedLocalize.intentionEditInjectionSettingsActionText();
        }

        @Override
        public boolean startInWriteAction() {
            return false;
        }

        @Override
        @RequiredUIAccess
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            Editor editor = Objects.requireNonNull(descriptor.getEditor());
            project.getApplication().runReadAction(() -> invokeImpl(project, editor, descriptor.getFile()));
        }
    }

    @Override
    public String getId() {
        return "platform.inject.language";
    }

    @Override
    public LocalizeValue getName() {
        return LanguageInjectAdvancedLocalize.intentionEditInjectionSettingsActionText();
    }

    @Override
    public LocalizeValue getDescription() {
        return LanguageInjectAdvancedLocalize.intentionEditInjectionSettingsActionDescription();
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{CodeInsightLocalize.intentionGroupLanguageInjection()};
    }

    @Override
    @RequiredReadAction
    public void buildFixes(IntentionContext context, IntentionHolder holder) {
        PsiFile psiFile = InjectedLanguageManager.getInstance(context.project()).findInjectedPsiNoCommit(context.file(), context.offset());
        if (context.editor() != null && psiFile != null && psiFile.getUserData(LanguageInjectionSupport.SETTINGS_EDITOR) != null) {
            holder.registerFix(context.file(), new EditInjectionSettingsFix());
        }
    }

    @RequiredUIAccess
    private static void invokeImpl(Project project, Editor editor, PsiFile file) {
        InjectedLanguageManager injectedLanguageManager = InjectedLanguageManager.getInstance(project);
        PsiFile psiFile = injectedLanguageManager.findInjectedPsiNoCommit(file, editor.getCaretModel().getOffset());
        if (psiFile == null) {
            return;
        }
        PsiLanguageInjectionHost host = injectedLanguageManager.getInjectionHost(psiFile);
        if (host == null) {
            return;
        }
        LanguageInjectionSupport support = psiFile.getUserData(LanguageInjectionSupport.SETTINGS_EDITOR);
        if (support == null) {
            return;
        }
        try {
            if (!support.editInjectionInPlace(host)) {
                project.getApplication().getInstance(ShowConfigurableService.class).showAndSelect(project, InjectionsConfigurable.class);
            }
        }
        finally {
            FileContentUtil.reparseFiles(project, Collections.<VirtualFile>emptyList(), true);
        }
    }
}
