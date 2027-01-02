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
package consulo.language.editor.impl.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.document.DocumentWindow;
import consulo.document.util.TextRange;
import consulo.language.Language;
import consulo.language.editor.impl.internal.intention.QuickEditHandler;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionHolder;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.intention.LowPriorityAction;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.internal.InjectedLanguageManagerInternal;
import consulo.language.psi.ElementManipulators;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiLanguageInjectionHost;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ex.popup.Balloon;
import consulo.util.collection.ContainerUtil;
import consulo.util.dataholder.Key;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.Objects;

/**
 * "Quick Edit Language" intention action that provides an editor which shows an injected language
 * fragment's complete prefix and suffix in non-editable areas and allows to edit the fragment
 * without having to consider any additional escaping rules (e.g. when editing regexes in String
 * literals).
 *
 * @author Gregory Shrago
 * @author Konstantin Bulenkov
 */
@ExtensionImpl
public class QuickEditAction extends IntentionTool {
    /**
     * Opens the editor of the injected fragment. Its name can be changed by {@link #createFix(Language)}.
     */
    public class QuickEditFix implements LocalQuickFix, LowPriorityAction {
        private final LocalizeValue myName;

        public QuickEditFix(LocalizeValue name) {
            myName = name;
        }

        @Override
        public LocalizeValue getName() {
            return myName;
        }

        @Override
        public boolean startInWriteAction() {
            return false;
        }

        @Override
        @RequiredReadAction
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            invokeImpl(project, Objects.requireNonNull(descriptor.getEditor()), descriptor.getFile());
        }
    }

    public static final Key<QuickEditHandler> QUICK_EDIT_HANDLER = Key.create("QUICK_EDIT_HANDLER");
    public static final Key<Boolean> EDIT_ACTION_AVAILABLE = Key.create("EDIT_ACTION_AVAILABLE");
    @Override
    public String getId() {
        return "platform.inject.language";
    }

    @Override
    public LocalizeValue getName() {
        return CodeInsightLocalize.intentionQuickEditName();
    }

    @Override
    public LocalizeValue getDescription() {
        return CodeInsightLocalize.intentionQuickEditDescription();
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{CodeInsightLocalize.intentionGroupLanguageInjection()};
    }

    @Override
    @RequiredReadAction
    public void buildFixes(IntentionContext context, IntentionHolder holder) {
        Editor editor = context.editor();
        Pair<PsiElement, TextRange> pair = editor == null ? null : getRangePair(context.file(), editor);
        if (pair == null) {
            return;
        }
        LocalQuickFix fix = createFix(pair.first.getContainingFile().getLanguage());
        if (fix != null) {
            holder.registerFix(context.file(), fix);
        }
    }

    /**
     * @return null if the fragment of the language is not edited by this intention
     */
    protected @Nullable LocalQuickFix createFix(Language injectedLanguage) {
        return new QuickEditFix(CodeInsightLocalize.intentionQuickEditText(injectedLanguage.getDisplayName()));
    }

    @RequiredReadAction
    protected @Nullable Pair<PsiElement, TextRange> getRangePair(PsiFile file, Editor editor) {
        int offset = editor.getCaretModel().getOffset();
        PsiLanguageInjectionHost host = PsiTreeUtil.getParentOfType(file.findElementAt(offset), PsiLanguageInjectionHost.class, false);
        if (host == null || ElementManipulators.getManipulator(host) == null) {
            return null;
        }
        List<Pair<PsiElement, TextRange>> injections = InjectedLanguageManager.getInstance(host.getProject()).getInjectedPsiFiles(host);
        if (injections == null || injections.isEmpty()) {
            return null;
        }
        int offsetInElement = offset - host.getTextRange().getStartOffset();
        Pair<PsiElement, TextRange> rangePair = ContainerUtil.find(injections, pair -> pair.second.containsRange(offsetInElement, offsetInElement));
        if (rangePair != null) {
            Language language = rangePair.first.getContainingFile().getLanguage();
            Object action = language.getUserData(EDIT_ACTION_AVAILABLE);
            if (action != null && action.equals(false)) {
                return null;
            }

        }
        return rangePair;
    }

    @RequiredReadAction
    public QuickEditHandler invokeImpl(Project project, Editor editor, PsiFile file) {
        int offset = editor.getCaretModel().getOffset();
        Pair<PsiElement, TextRange> pair = ObjectUtil.assertNotNull(getRangePair(file, editor));

        PsiFile injectedFile = (PsiFile) pair.first;
        QuickEditHandler handler = getHandler(project, injectedFile, editor, file);

        InjectedLanguageManagerInternal injectedLanguageManager =
            (InjectedLanguageManagerInternal) InjectedLanguageManager.getInstance(project);

        DocumentWindow documentWindow = injectedLanguageManager.getDocumentWindow(injectedFile);
        if (documentWindow != null) {
            handler.navigate(injectedLanguageManager.hostToInjectedUnescaped(documentWindow, offset));
        }

        return handler;
    }

    
    private QuickEditHandler getHandler(Project project, PsiFile injectedFile, Editor editor, PsiFile origFile) {
        QuickEditHandler handler = getExistingHandler(injectedFile);
        if (handler != null && handler.isValid()) {
            return handler;
        }
        handler = new QuickEditHandler(project, injectedFile, origFile, editor, this);
        return handler;
    }

    public static QuickEditHandler getExistingHandler(PsiFile injectedFile) {
        InjectedLanguageManagerInternal injectedLanguageManager = (InjectedLanguageManagerInternal) InjectedLanguageManager.getInstance(injectedFile.getProject());

        PsiLanguageInjectionHost.Place shreds = injectedLanguageManager.getShreds(injectedFile);

        DocumentWindow documentWindow = injectedLanguageManager.getDocumentWindow(injectedFile);
        if (shreds == null || documentWindow == null) {
            return null;
        }

        TextRange hostRange = TextRange.create(shreds.get(0).getHostRangeMarker().getStartOffset(), shreds.get(shreds.size() - 1).getHostRangeMarker().getEndOffset());
        for (Editor editor : EditorFactory.getInstance().getAllEditors()) {
            if (editor.getDocument() != documentWindow.getDelegate()) {
                continue;
            }
            QuickEditHandler handler = editor.getUserData(QUICK_EDIT_HANDLER);
            if (handler != null && handler.changesRange(hostRange)) {
                return handler;
            }
        }
        return null;
    }

    public boolean isShowInBalloon() {
        return false;
    }

    public @Nullable JComponent createBalloonComponent(PsiFile file) {
        return null;
    }

    public static Balloon.Position getBalloonPosition(Editor editor) {
        int line = editor.getCaretModel().getVisualPosition().line;
        Rectangle area = editor.getScrollingModel().getVisibleArea();
        int startLine = area.y / editor.getLineHeight() + 1;
        return (line - startLine) * editor.getLineHeight() < 200 ? Balloon.Position.below : Balloon.Position.above;
    }
}
