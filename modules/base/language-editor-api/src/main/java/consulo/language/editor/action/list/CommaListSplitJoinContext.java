// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.action.list;

import consulo.document.util.TextRange;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.List;

public abstract class CommaListSplitJoinContext extends DefaultListSplitJoinContext {
    @Override
    public boolean isSeparator(PsiElement element) {
        return isComma(element);
    }

    @Override
    public LocalizeValue getSplitText(ListWithElements data) {
        return CodeInsightLocalize.intentionNameSplitCommaValues();
    }

    @Override
    public LocalizeValue getJoinText(ListWithElements data) {
        return CodeInsightLocalize.intentionNameJoinCommaValues();
    }

    private void addOrRemoveTrailingComma(
        ListWithElements data,
        List<Pair<TextRange, String>> replacements,
        JoinOrSplit split,
        PsiElement lastElement
    ) {
        TrailingComma comma = getTrailingComma(data, split, lastElement);

        if (comma == TrailingComma.ADD_IF_NOT_EXISTS) {
            if (!hasSeparatorAfter(data, lastElement)) {
                int offset = findOffsetForBreakAfter(data, lastElement);
                replacements.add(Pair.create(new TextRange(offset, offset), ","));
            }
        }
        else if (comma == TrailingComma.REMOVE_IF_EXISTS) {
            PsiElement endElement = skipAcceptableElements(data, lastElement);
            if (isSeparator(endElement)) {
                replacements.add(Pair.create(endElement.getTextRange(), ""));
            }
        }
    }

    @Override
    protected void addTailReplacementsForSplitting(
        ListWithElements data,
        List<Pair<TextRange, String>> replacements,
        PsiElement lastElement
    ) {
        addOrRemoveTrailingComma(data, replacements, JoinOrSplit.SPLIT, lastElement);
        super.addTailReplacementsForSplitting(data, replacements, lastElement);
    }

    @Override
    protected void addTailReplacementsForJoining(
        ListWithElements data,
        List<Pair<TextRange, String>> replacements,
        PsiElement lastElement
    ) {
        addOrRemoveTrailingComma(data, replacements, JoinOrSplit.JOIN, lastElement);
        super.addTailReplacementsForJoining(data, replacements, lastElement);
    }

    protected TrailingComma getTrailingComma(ListWithElements data, JoinOrSplit mode, PsiElement lastElement) {
        return TrailingComma.IGNORE;
    }

    private static boolean isComma(@Nullable PsiElement element) {
        return element != null && element.getFirstChild() == null && element.textMatches(",");
    }
}
