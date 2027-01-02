/*
 * Copyright 2006 Sascha Weinreuter
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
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
import consulo.application.Application;
import consulo.application.ApplicationPropertiesComponent;
import consulo.application.WriteAction;
import consulo.codeEditor.Editor;
import consulo.document.util.TextRange;
import consulo.fileEditor.util.FileContentUtil;
import consulo.language.Language;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.hint.HintManager;
import consulo.language.editor.inject.EditorWindow;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionHolder;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.inject.Injectable;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.inject.ReferenceInjector;
import consulo.language.inject.advanced.*;
import consulo.language.inject.advanced.impl.internal.InjectedReferencesContributor;
import consulo.language.inject.advanced.localize.LanguageInjectAdvancedLocalize;
import consulo.language.psi.*;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemRenderer;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.ex.popup.BaseListPopupStep;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.ListPopup;
import consulo.ui.ex.popup.PopupStep;
import consulo.ui.image.Image;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import consulo.util.lang.xml.XmlStringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

@ExtensionImpl
public class InjectLanguageAction extends IntentionTool {
    private static final class InjectLanguageFix implements LocalQuickFix {
        @Override
        public LocalizeValue getName() {
            return LanguageInjectAdvancedLocalize.intentionInjectLanguageActionText();
        }

        @Override
        public boolean startInWriteAction() {
            return false;
        }

        @Override
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            Editor editor = Objects.requireNonNull(descriptor.getEditor());
            PsiFile file = descriptor.getFile();
            doChooseLanguageToInject(editor, injectable -> project.getApplication().runReadAction(() -> {
                if (!project.isDisposed()) {
                    invokeImpl(project, editor, file, injectable);
                }
            }));
        }

        @Override
        @RequiredReadAction
        public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
            PsiLanguageInjectionHost host = findInjectionHost(previewDescriptor.getFile(), previewDescriptor.getOffset());
            if (host == null) {
                return IntentionPreviewInfo.EMPTY;
            }
            String text = StringUtil.shortenTextWithEllipsis(ElementManipulators.getValueText(host), 40, 10);
            return new IntentionPreviewInfo.Html(
                LanguageInjectAdvancedLocalize.intentionInjectLanguageActionPreview(XmlStringUtil.escapeText(text)).get()
            );
        }
    }

    public static final String LAST_INJECTED_LANGUAGE = "LAST_INJECTED_LANGUAGE";

    public static List<Injectable> getAllInjectables() {
        Language[] languages = InjectedLanguage.getAvailableLanguages();
        List<Injectable> list = new ArrayList<>();
        for (Language language : languages) {
            list.add(Injectable.fromLanguage(language));
        }
        list.addAll(Application.get().getExtensionList(ReferenceInjector.class));
        Collections.sort(list);
        return list;
    }

    
    @Override
    public String getId() {
        return "platform.inject.language";
    }

    @Override
    public LocalizeValue getName() {
        return LanguageInjectAdvancedLocalize.intentionInjectLanguageActionText();
    }

    @Override
    public LocalizeValue getDescription() {
        return LanguageInjectAdvancedLocalize.intentionInjectLanguageActionDescription();
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{CodeInsightLocalize.intentionGroupLanguageInjection()};
    }

    @Override
    @RequiredReadAction
    public void buildFixes(IntentionContext context, IntentionHolder holder) {
        Editor editor = context.editor();
        PsiFile file = context.file();
        PsiLanguageInjectionHost host = editor == null || editor instanceof EditorWindow ? null : findInjectionHost(file, context.offset());
        if (host == null) {
            return;
        }
        List<Pair<PsiElement, TextRange>> injectedPsi = InjectedLanguageManager.getInstance(context.project()).getInjectedPsiFiles(host);
        if (injectedPsi == null || injectedPsi.isEmpty()) {
            if (InjectedReferencesContributor.isInjected(file.findReferenceAt(context.offset()))) {
                return;
            }
        }
        holder.registerFix(host, new InjectLanguageFix());
    }

    @RequiredReadAction
    private static @Nullable PsiLanguageInjectionHost findInjectionHost(PsiFile file, int offset) {
        PsiLanguageInjectionHost host = PsiTreeUtil.getParentOfType(file.findElementAt(offset), PsiLanguageInjectionHost.class, false);
        return host != null && host.isValidHost() ? host : null;
    }

    @RequiredUIAccess
    public static void invokeImpl(Project project, Editor editor, PsiFile file, Injectable injectable) {
        PsiLanguageInjectionHost host =
            editor instanceof EditorWindow ? null : findInjectionHost(file, editor.getCaretModel().getOffset());
        if (host == null) {
            return;
        }
        if (defaultFunctionalityWorked(host, injectable.getId())) {
            return;
        }

        try {
            host.putUserData(LanguageInjectionSupport.FIX_KEY, null);
            Language language = injectable.toLanguage();
            for (LanguageInjectionSupport support : InjectorUtils.getActiveInjectionSupports()) {
                if (support.isApplicableTo(host) && support.addInjectionInPlace(language, host)) {
                    return;
                }
            }
            if (TemporaryPlacesRegistry.getInstance(project).getLanguageInjectionSupport().addInjectionInPlace(language, host)) {
                Predicate<PsiLanguageInjectionHost> data = host.getUserData(LanguageInjectionSupport.FIX_KEY);
                LocalizeValue text = LanguageInjectAdvancedLocalize.temporarilyInjected(
                    language.getDisplayName().map((Function<String, String>) XmlStringUtil::escapeText)
                );
                if (data != null) {
                    SmartPsiElementPointer<PsiLanguageInjectionHost> pointer =
                        SmartPointerManager.getInstance(project).createSmartPsiElementPointer(host);
                    TextRange range = host.getTextRange();
                    HintManager.getInstance().showQuestionHint(
                        editor,
                        text + "<br>" + LanguageInjectAdvancedLocalize.suggestInsertAnnotation() + " " +
                            KeymapUtil.getFirstKeyboardShortcutText(
                                ActionManager.getInstance().getAction(IdeActions.ACTION_SHOW_INTENTION_ACTIONS)
                            ),
                        range.getStartOffset(),
                        range.getEndOffset(),
                        () -> data.test(pointer.getElement())
                    );
                }
                else {
                    HintManager.getInstance().showInformationHint(editor, text);
                }
            }
        }
        finally {
            if (injectable.getLanguage() != null) {    // no need for reference injection
                FileContentUtil.reparseFiles(project, Collections.<VirtualFile>emptyList(), true);
            }
            else {
                WriteAction.run(() -> PsiModificationTracker.getInstance(project).incCounter());
                DaemonCodeAnalyzer.getInstance(project).restart();
            }
        }
    }

    @RequiredUIAccess
    private static boolean defaultFunctionalityWorked(PsiLanguageInjectionHost host, String id) {
        return Configuration.getProjectInstance(host.getProject()).setHostInjectionEnabled(host, Collections.singleton(id), true);
    }

    private static boolean doChooseLanguageToInject(Editor editor, Consumer<Injectable> onChosen) {
        List<Injectable> injectables = getAllInjectables();

        BaseListPopupStep<Injectable> step = new BaseListPopupStep<>(null, injectables) {
            @Override
            public Image getIconFor(Injectable value) {
                return value.getIcon();
            }

            @Override
            public String getTextFor(Injectable value) {
                String description = value.getAdditionalDescription();
                String name = value.getDisplayName().get();
                return description == null ? name : name + " " + description;
            }

            @Override
            public boolean isSpeedSearchEnabled() {
                return true;
            }

            @Override
            public @Nullable PopupStep onChosen(Injectable selectedValue, boolean finalChoice) {
                return doFinalStep(() -> {
                    onChosen.accept(selectedValue);
                    ApplicationPropertiesComponent.getInstance().setValue(LAST_INJECTED_LANGUAGE, selectedValue.getId());
                });
            }
        };

        String lastInjected = ApplicationPropertiesComponent.getInstance().getValue(LAST_INJECTED_LANGUAGE);
        if (lastInjected != null) {
            int index = ContainerUtil.indexOf(injectables, it -> lastInjected.equals(it.getId()));
            if (index >= 0) {
                step.setDefaultOptionIndex(index);
            }
        }

        ListPopup popup = JBPopupFactory.getInstance().createListPopup(step);
        popup.setRenderer((TextItemRenderer<Injectable>) (presentation, item) -> {
            Injectable value = item.getValue();
            if (value == null) {
                return;
            }
            presentation.withIcon(value.getIcon());
            presentation.append(value.getDisplayName());
            String description = value.getAdditionalDescription();
            if (description != null) {
                presentation.append(" " + description, TextAttribute.GRAYED);
            }
        });
        editor.showPopupInBestPositionFor(popup);
        return true;
    }
}
