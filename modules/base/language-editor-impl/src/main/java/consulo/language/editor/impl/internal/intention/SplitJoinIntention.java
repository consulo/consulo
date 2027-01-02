// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.document.util.TextRange;
import consulo.language.Language;
import consulo.language.editor.action.list.JoinOrSplit;
import consulo.language.editor.action.list.ListSplitJoinContext;
import consulo.language.editor.action.list.ListWithElements;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionHolder;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.intention.LowPriorityAction;
import consulo.language.editor.localize.LanguageEditorLocalize;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.List;

public abstract class SplitJoinIntention extends IntentionTool {
    private static final Logger LOG = Logger.getInstance(SplitJoinIntention.class);

    private final class SplitJoinFix implements LocalQuickFix, LowPriorityAction {
        private final LocalizeValue myName;

        private SplitJoinFix(LocalizeValue name) {
            myName = name;
        }

        @Override
        public LocalizeValue getName() {
            return myName;
        }

        @Override
        @RequiredWriteAction
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            PsiElement element = descriptor.getPsiElement();
            Pair<ListSplitJoinContext, ListWithElements> pair =
                element == null ? null : getListSplitJoinContext(project, descriptor.getEditor(), element);
            if (pair != null) {
                splitOrJoin(project, descriptor.getFile(), pair.first, pair.second);
            }
        }
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{LanguageEditorLocalize.settingsHintsGroupOther()};
    }

    protected abstract JoinOrSplit operation();

    protected abstract LocalizeValue getIntentionText(ListSplitJoinContext splitJoinContext, ListWithElements data);

    protected abstract List<Pair<TextRange, String>> getReplacements(ListSplitJoinContext splitJoinContext, ListWithElements data);

    @Override
    @RequiredReadAction
    public void buildFixes(IntentionContext context, IntentionHolder holder) {
        PsiElement element = IntentionContext.canModify(context.file()) ? context.findLeaf() : null;
        if (element == null) {
            return;
        }
        Pair<ListSplitJoinContext, ListWithElements> pair = getListSplitJoinContext(context.project(), context.editor(), element);
        if (pair != null) {
            holder.registerFix(element, new SplitJoinFix(getIntentionText(pair.first, pair.second)));
        }
    }

    @RequiredWriteAction
    private void splitOrJoin(Project project, PsiFile file, ListSplitJoinContext splitJoinContext, ListWithElements data) {
        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(project);
        Document document = file.getFileDocument();
        RangeMarker marker = document.createRangeMarker(data.getList().getTextRange());

        for (Pair<TextRange, String> replacement : getReplacements(splitJoinContext, data).reversed()) {
            TextRange range = replacement.first;
            document.replaceString(range.getStartOffset(), range.getEndOffset(), replacement.second);
        }
        documentManager.commitDocument(document);
        if (marker.isValid()) {
            splitJoinContext.reformatRange(file, marker.getTextRange(), operation());
        }
    }

    protected void validateOrder(List<Pair<TextRange, String>> replacements) {
        TextRange prev = null;
        for (Pair<TextRange, String> replacement : replacements) {
            TextRange range = replacement.first;
            if (prev != null) {
                if (range.getStartOffset() < prev.getEndOffset()) {
                    LOG.error("Incorrect replacements order. The ranges must be sorted");
                    break;
                }
            }
            prev = range;
        }
    }

    @RequiredReadAction
    protected @Nullable Pair<ListSplitJoinContext, ListWithElements> getListSplitJoinContext(
        Project project,
        @Nullable Editor editor,
        PsiElement element
    ) {
        return getListSplitJoinContext(project, element, operation());
    }

    @RequiredReadAction
    private static @Nullable Pair<ListSplitJoinContext, ListWithElements> getListSplitJoinContext(
        Project project,
        PsiElement element,
        JoinOrSplit joinOrSplit
    ) {
        Language language = element.getLanguage();
        List<ListSplitJoinContext> extensions = ListSplitJoinContext.forLanguage(project.getApplication(), language);
        for (ListSplitJoinContext extension : extensions) {
            ListWithElements data = extension.extractData(element);
            if (data == null) {
                continue;
            }
            if (joinOrSplit == JoinOrSplit.SPLIT && extension.isSplitAvailable(data)
                || joinOrSplit == JoinOrSplit.JOIN && extension.isJoinAvailable(data)) {
                return Pair.create(extension, data);
            }
        }
        return null;
    }
}
