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
import consulo.application.util.HtmlChunk;
import consulo.codeEditor.Editor;
import consulo.document.util.TextRange;
import consulo.fileEditor.util.FileContentUtil;
import consulo.language.Language;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionHolder;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.intention.LowPriorityAction;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.inject.advanced.Configuration;
import consulo.language.inject.advanced.LanguageInjectionSupport;
import consulo.language.inject.advanced.TemporaryPlacesRegistry;
import consulo.language.inject.advanced.localize.LanguageInjectAdvancedLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiLanguageInjectionHost;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.Pair;
import consulo.virtualFileSystem.VirtualFile;

import java.util.Collections;
import java.util.Objects;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * @author Dmitry Avdeev
 */
@ExtensionImpl
public class UnInjectLanguageAction extends IntentionTool {
    private static final class UnInjectLanguageFix implements LocalQuickFix, LowPriorityAction {
        @Override
        public LocalizeValue getName() {
            return LanguageInjectAdvancedLocalize.intentionUninjectLanguageActionText();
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

        @Override
        @RequiredReadAction
        public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
            return new IntentionPreviewInfo.Html(HtmlChunk.text(LanguageInjectAdvancedLocalize.intentionUninjectLanguageActionPreview()));
        }
    }

    @Override
    public String getId() {
        return "platform.inject.language";
    }

    @Override
    public LocalizeValue getName() {
        return LanguageInjectAdvancedLocalize.intentionUninjectLanguageActionText();
    }

    @Override
    public LocalizeValue getDescription() {
        return LanguageInjectAdvancedLocalize.intentionUninjectLanguageActionDescription();
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{CodeInsightLocalize.intentionGroupLanguageInjection()};
    }

    @Override
    @RequiredReadAction
    public void buildFixes(IntentionContext context, IntentionHolder holder) {
        PsiFile psiFile = InjectedLanguageManager.getInstance(context.project()).findInjectedPsiNoCommit(context.file(), context.offset());
        if (context.editor() != null && psiFile != null && psiFile.getUserData(LanguageInjectionSupport.INJECTOR_SUPPORT) != null) {
            holder.registerFix(context.file(), new UnInjectLanguageFix());
        }
    }

    @RequiredUIAccess
    private static void invokeImpl(Project project, Editor editor, PsiFile file) {
        InjectedLanguageManager manager = InjectedLanguageManager.getInstance(project);
        PsiFile psiFile = manager.findInjectedPsiNoCommit(file, editor.getCaretModel().getOffset());
        if (psiFile == null) {
            return;
        }
        PsiLanguageInjectionHost host = manager.getInjectionHost(psiFile);
        if (host == null) {
            return;
        }
        LanguageInjectionSupport support = psiFile.getUserData(LanguageInjectionSupport.INJECTOR_SUPPORT);
        if (support == null) {
            return;
        }
        try {
            if (psiFile.getUserData(LanguageInjectionSupport.TEMPORARY_INJECTED_LANGUAGE) != null) {
                // temporary injection
                TemporaryPlacesRegistry temporaryPlacesRegistry = TemporaryPlacesRegistry.getInstance(project);
                for (PsiLanguageInjectionHost.Shred shred : manager.getShreds(psiFile)) {
                    if (temporaryPlacesRegistry.removeHostWithUndo(project, shred.getHost())) {
                        break;
                    }
                }
            }
            else if (!support.removeInjectionInPlace(host)) {
                defaultFunctionalityWorked(host);
            }
        }
        finally {
            FileContentUtil.reparseFiles(project, Collections.<VirtualFile>emptyList(), true);
        }
    }

    @RequiredUIAccess
    private static boolean defaultFunctionalityWorked(PsiLanguageInjectionHost host) {
        Set<String> languages = new HashSet<>();
        List<Pair<PsiElement, TextRange>> files = InjectedLanguageManager.getInstance(host.getProject()).getInjectedPsiFiles(host);
        if (files == null) {
            return false;
        }
        for (Pair<PsiElement, TextRange> pair : files) {
            for (Language lang = pair.first.getLanguage(); lang != null; lang = lang.getBaseLanguage()) {
                languages.add(lang.getID());
            }
        }
        // todo there is a problem: host i.e. literal expression is confused with "target" i.e. parameter
        // todo therefore this part doesn't work for java
        return Configuration.getProjectInstance(host.getProject()).setHostInjectionEnabled(host, languages, false);
    }
}
