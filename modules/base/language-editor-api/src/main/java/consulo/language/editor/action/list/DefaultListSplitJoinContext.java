// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.action.list;

import consulo.document.util.TextRange;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiComment;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiWhiteSpace;
import consulo.localize.LocalizeValue;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Default implementation of split/join operations
 *
 * @see CommaListSplitJoinContext
 */
public abstract class DefaultListSplitJoinContext implements ListSplitJoinContext {
    /**
     * Returns true, if the element is a separator of the list (e.g. comma).
     * If there are no explicit separators, it should be "false"
     */
    public abstract boolean isSeparator(PsiElement element);

    /**
     * Extracts list and elements for the operations. Null means that the operation isn't available
     */
    @Override
    public abstract @Nullable ListWithElements extractData(PsiElement context);

    /**
     * Returns true if the element is an acceptable part of the list
     * e.g. spread element if it is a top level element in the list, custom comments and so on. Shouldn't include separators
     */
    public boolean isValidIntermediateElement(ListWithElements data, PsiElement element) {
        return element instanceof PsiWhiteSpace;
    }

    /**
     * Checks if we need to insert (to keep) new line at the start of list:
     * <pre>
     * foo(a,
     *     b)
     * </pre>
     * vs
     * <pre>
     * foo(
     *     a,
     *     b)
     * </pre>
     */
    public boolean needHeadBreak(ListWithElements data, PsiElement firstElement, JoinOrSplit mode) {
        return false;
    }

    /**
     * Checks if we need to insert (to keep) new line at the end of list:
     * <pre>
     * foo(a,
     *     b)
     * </pre>
     * vs
     * <pre>
     * foo(a,
     *     b
     * )
     * </pre>
     */
    public boolean needTailBreak(ListWithElements data, PsiElement lastElement, JoinOrSplit mode) {
        return false;
    }

    /**
     * Tries to get the nearest prev line break (usually PsiWhiteSpace), should skip separators and non-meaning elements (comments)
     */
    public @Nullable PsiElement prevBreak(ListWithElements data, PsiElement element) {
        return nextPrevBreak(data, element, false);
    }

    /**
     * Tries to get the nearest next line break (usually PsiWhiteSpace), should skip separators and non-meaning elements (comments)
     */
    public @Nullable PsiElement nextBreak(ListWithElements data, PsiElement element) {
        return nextPrevBreak(data, element, true);
    }

    @Override
    public LocalizeValue getSplitText(ListWithElements data) {
        return CodeInsightLocalize.intentionFamilyNameSplitValues();
    }

    @Override
    public LocalizeValue getJoinText(ListWithElements data) {
        return CodeInsightLocalize.intentionFamilyNameJoinValues();
    }

    @Override
    public boolean isSplitAvailable(ListWithElements data) {
        return data.getElements().size() > 1 && validateRange(data) && !getReplacementsForSplitting(data).isEmpty();
    }

    @Override
    public boolean isJoinAvailable(ListWithElements data) {
        return data.getElements().size() > 1 && validateRange(data) && !getReplacementsForJoining(data).isEmpty();
    }

    @Override
    public void reformatRange(PsiFile file, TextRange rangeToAdjust, JoinOrSplit split) {
        CodeStyleManager.getInstance(file.getProject()).adjustLineIndent(file, rangeToAdjust);
    }

    @Override
    public List<Pair<TextRange, String>> getReplacementsForSplitting(ListWithElements data) {
        List<PsiElement> elements = data.getElements();

        List<Pair<TextRange, String>> replacements = new ArrayList<>();
        PsiElement firstElement = elements.getFirst();
        PsiElement lastElement = elements.getLast();

        addHeadReplacementsForSplitting(data, replacements, firstElement);

        boolean hasInnerReplacement = false;
        for (PsiElement el : elements.subList(0, elements.size() - 1)) {
            if (nextBreak(data, el) != null) {
                continue;
            }
            int offset = findOffsetForBreakAfter(data, el);
            TextRange textRange = new TextRange(offset, offset);
            replacements.add(Pair.create(textRange, "\n"));
            hasInnerReplacement = true;
        }

        //don't split if there are no nested elements for splitting
        if (!hasInnerReplacement) {
            return List.of();
        }

        addTailReplacementsForSplitting(data, replacements, lastElement);

        return replacements;
    }

    @Override
    public List<Pair<TextRange, String>> getReplacementsForJoining(ListWithElements data) {
        List<PsiElement> elements = data.getElements();

        List<Pair<TextRange, String>> replacements = new ArrayList<>();
        PsiElement firstElement = elements.getFirst();
        PsiElement lastElement = elements.getLast();

        addHeadReplacementsForJoining(data, replacements, firstElement);

        for (PsiElement current : elements.subList(0, elements.size() - 1)) {
            PsiElement nextBreak = nextBreak(data, current);
            if (nextBreak == null) {
                continue;
            }
            replacements.add(Pair.create(nextBreak.getTextRange(), " "));
            addSiblingWhitespaceReplacement(replacements, nextBreak);
        }

        addTailReplacementsForJoining(data, replacements, lastElement);

        return replacements;
    }

    protected void addHeadReplacementsForSplitting(
        ListWithElements data,
        List<Pair<TextRange, String>> replacements,
        PsiElement firstElement
    ) {
        if (needHeadBreak(data, firstElement, JoinOrSplit.SPLIT) && prevBreak(data, firstElement) == null) {
            int offset = firstElement.getTextRange().getStartOffset();
            replacements.add(Pair.create(new TextRange(offset, offset), "\n"));
        }
    }

    protected void addHeadReplacementsForJoining(
        ListWithElements data,
        List<Pair<TextRange, String>> replacements,
        PsiElement firstElement
    ) {
        if (!needHeadBreak(data, firstElement, JoinOrSplit.JOIN)) {
            PsiElement prevBreak = prevBreak(data, firstElement);
            if (prevBreak != null) {
                replacements.add(Pair.create(prevBreak.getTextRange(), getHeadBreakJoinReplacement(firstElement)));
                addSiblingWhitespaceReplacement(replacements, prevBreak);
            }
        }
    }

    protected void addTailReplacementsForSplitting(
        ListWithElements data,
        List<Pair<TextRange, String>> replacements,
        PsiElement lastElement
    ) {
        if (nextBreak(data, lastElement) == null && needTailBreak(data, lastElement, JoinOrSplit.SPLIT)) {
            int offset = findOffsetForBreakAfter(data, lastElement);
            replacements.add(Pair.create(new TextRange(offset, offset), "\n"));
        }
    }

    protected void addTailReplacementsForJoining(
        ListWithElements data,
        List<Pair<TextRange, String>> replacements,
        PsiElement lastElement
    ) {
        if (!needTailBreak(data, lastElement, JoinOrSplit.JOIN)) {
            PsiElement nextBreak = nextBreak(data, lastElement);
            if (nextBreak != null) {
                replacements.add(Pair.create(nextBreak.getTextRange(), getTailBreakJoinReplacement(lastElement)));
                addSiblingWhitespaceReplacement(replacements, nextBreak);
            }
        }
    }

    protected String getTailBreakJoinReplacement(PsiElement lastElement) {
        return "";
    }

    protected String getHeadBreakJoinReplacement(PsiElement firstElement) {
        return "";
    }

    protected final int findOffsetForBreakAfter(ListWithElements data, PsiElement element) {
        PsiElement after = skipAcceptableElements(data, element);
        if (isSeparator(after)) {
            //accept comments after "," as a part of the break
            return separatorOrNewLineComment(data, after).getTextRange().getEndOffset();
        }

        return after.getTextRange().getEndOffset();
    }

    protected final boolean hasSeparatorAfter(ListWithElements data, PsiElement lastElement) {
        PsiElement afterWhitespaces = skipAcceptableElements(data, lastElement);
        return isSeparator(afterWhitespaces);
    }

    protected final PsiElement skipAcceptableElements(ListWithElements data, PsiElement element) {
        PsiElement curr = element;
        while (true) {
            PsiElement nextCandidate = curr.getNextSibling();
            if (nextCandidate == null || !isValidIntermediateElement(data, nextCandidate)) {
                break;
            }
            curr = nextCandidate;
        }
        PsiElement next = curr.getNextSibling();

        return next != null && isSeparator(next) ? next : curr;
    }

    private void addSiblingWhitespaceReplacement(List<Pair<TextRange, String>> replacements, PsiElement lineBreak) {
        PsiElement nextSibling = lineBreak.getNextSibling();
        if (nextSibling instanceof PsiWhiteSpace) {
            //in some languages (GO) new lines and indents are not merged, so we need to remove it manually
            replacements.add(Pair.create(nextSibling.getTextRange(), ""));
        }
    }

    private @Nullable PsiElement nextPrevBreak(ListWithElements data, PsiElement element, boolean next) {
        PsiElement current = next ? element.getNextSibling() : element.getPrevSibling();
        while (current != null && (isValidIntermediateElement(data, current) || isSeparator(current))) {
            if (current instanceof PsiWhiteSpace && current.textContains('\n')) {
                return current;
            }
            current = next ? current.getNextSibling() : current.getPrevSibling();
        }
        return null;
    }

    private boolean validateRange(ListWithElements data) {
        Set<PsiElement> elements = new HashSet<>(data.getElements());
        for (PsiElement it : extractRange(data)) {
            if (!elements.contains(it) && !isSeparator(it) && !isValidIntermediateElement(data, it)) {
                return false;
            }
        }
        return validateHeadElement(data, data.getElements().getFirst())
            && validateTailElement(data, data.getElements().getLast());
    }

    protected boolean validateHeadElement(ListWithElements data, PsiElement head) {
        return validateHeadOrTail(data, head, false);
    }

    protected boolean validateTailElement(ListWithElements data, PsiElement tail) {
        return validateHeadOrTail(data, tail, true);
    }

    /**
     * Reject split/join if before head / after tail there is an unsupported comment
     */
    private boolean validateHeadOrTail(ListWithElements data, PsiElement element, boolean next) {
        PsiElement current = next ? element.getNextSibling() : element.getPrevSibling();
        while (current != null) {
            if (current instanceof PsiComment) {
                if (!isValidIntermediateElement(data, current)) {
                    return false;
                }
            }
            else if (!(current instanceof PsiWhiteSpace)) {
                break;
            }

            current = next ? current.getNextSibling() : current.getPrevSibling();
        }

        return true;
    }

    private List<PsiElement> extractRange(ListWithElements data) {
        List<PsiElement> mutableList = new ArrayList<>();
        boolean collectStart = false;
        PsiElement startElement = data.getElements().getFirst();
        PsiElement endElement = data.getElements().getLast();

        PsiElement curr = data.getList().getFirstChild();
        while (curr != null) {
            if (!collectStart) {
                if (startElement.equals(curr)) {
                    collectStart = true;
                }
            }
            else {
                mutableList.add(curr);

                if (curr.equals(endElement)) {
                    break;
                }
            }
            curr = curr.getNextSibling();
        }
        return mutableList;
    }

    /**
     * Handle a specific case when a comment is started at the end of the parameter after comma and have several lines.
     * In this case inserting the line break After the comment is more preferable to keep the parameters aligned
     */
    private PsiElement separatorOrNewLineComment(ListWithElements data, PsiElement separator) {
        PsiElement next = separator;
        while (true) {
            PsiElement candidate = next.getNextSibling();
            if (candidate instanceof PsiWhiteSpace) {
                if (candidate.textContains('\n')) {
                    return separator;
                }
                next = candidate;
                continue;
            }
            else if (candidate instanceof PsiComment && isValidIntermediateElement(data, candidate) && candidate.textContains('\n')) {
                return candidate;
            }
            return separator;
        }
    }
}
