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
import consulo.language.editor.intention.LowPriorityAction;
import consulo.language.editor.intention.PsiElementBaseIntentionAction;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.List;

public abstract class SplitJoinIntention extends PsiElementBaseIntentionAction implements LowPriorityAction {
    private static final Logger LOG = Logger.getInstance(SplitJoinIntention.class);

    protected SplitJoinIntention(LocalizeValue familyName) {
        setText(familyName);
    }

    protected abstract JoinOrSplit operation();

    protected abstract LocalizeValue getIntentionText(ListSplitJoinContext splitJoinContext, ListWithElements data);

    protected abstract List<Pair<TextRange, String>> getReplacements(ListSplitJoinContext splitJoinContext, ListWithElements data);

    @Override
    @RequiredReadAction
    public final boolean isAvailable(Project project, @Nullable Editor editor, PsiElement element) {
        Pair<ListSplitJoinContext, ListWithElements> pair = getListSplitJoinContext(project, editor, element);
        if (pair == null) {
            return false;
        }
        setText(getIntentionText(pair.first, pair.second));
        return true;
    }

    @Override
    @RequiredWriteAction
    public final void invoke(Project project, @Nullable Editor editor, PsiElement element) {
        Pair<ListSplitJoinContext, ListWithElements> pair = getListSplitJoinContext(project, editor, element);
        if (pair == null) {
            return;
        }
        ListSplitJoinContext splitJoinContext = pair.first;
        ListWithElements data = pair.second;

        PsiElement list = data.getList();
        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(project);
        Document document = extractDocument(project, editor, element);
        if (document == null) {
            return;
        }
        RangeMarker marker = document.createRangeMarker(list.getTextRange());
        PsiFile containingFile = element.getContainingFile();

        List<Pair<TextRange, String>> replacements = getReplacements(splitJoinContext, data);
        for (Pair<TextRange, String> replacement : replacements.reversed()) {
            TextRange range = replacement.first;
            document.replaceString(range.getStartOffset(), range.getEndOffset(), replacement.second);
        }
        documentManager.commitDocument(document);
        if (marker.isValid()) {
            splitJoinContext.reformatRange(containingFile, marker.getTextRange(), operation());
        }
    }

    private @Nullable Document extractDocument(Project project, @Nullable Editor editor, PsiElement element) {
        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(project);
        return editor != null ? editor.getDocument() : documentManager.getDocument(element.getContainingFile());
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
