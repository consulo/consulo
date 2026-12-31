// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.todo.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.language.editor.ChangeLocalityDetector;
import consulo.language.editor.todo.TodoConfiguration;
import consulo.language.psi.PsiComment;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiWhiteSpace;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A change of a comment also changes the TODO items of the comments next to it, when an item may have several lines.
 */
@ExtensionImpl
public class MultiLineTodoLocalityDetector implements ChangeLocalityDetector {
    @Override
    @RequiredReadAction
    public @Nullable PsiElement getChangeHighlightingDirtyScopeFor(PsiElement changedElement) {
        if (!TodoConfiguration.getInstance().isMultiLine()) {
            return null;
        }
        if (changedElement instanceof PsiWhiteSpace) {
            PsiElement prevLeaf = PsiTreeUtil.prevLeaf(changedElement);
            return prevLeaf instanceof PsiComment ? PsiTreeUtil.findCommonParent(changedElement, prevLeaf) : null;
        }
        if (changedElement instanceof PsiComment) {
            PsiComment commentAbove = findAdjacentComment(changedElement, true);
            PsiComment commentBelow = findAdjacentComment(changedElement, false);
            if (commentAbove == null && commentBelow == null) {
                return null;
            }

            List<PsiElement> elements = new ArrayList<>();
            elements.add(changedElement);
            if (commentAbove != null) {
                elements.add(commentAbove);
            }
            if (commentBelow != null) {
                elements.add(commentBelow);
            }
            return PsiTreeUtil.findCommonParent(elements);
        }
        return null;
    }

    @RequiredReadAction
    private static @Nullable PsiComment findAdjacentComment(PsiElement element, boolean above) {
        PsiElement currentElement = element;
        PsiComment lastComment = null;
        boolean nextLine = false;
        while (true) {
            currentElement = above ? PsiTreeUtil.prevLeaf(currentElement) : PsiTreeUtil.nextLeaf(currentElement);
            if (currentElement == null) {
                break;
            }
            String elementText = currentElement.getText();
            if (elementText == null) {
                break;
            }
            int newLines = StringUtil.countNewLines(elementText);
            if (newLines == 0 && !nextLine) {
                continue;
            }
            if (currentElement instanceof PsiComment comment) {
                lastComment = comment;
            }
            if (newLines > (nextLine ? 0 : 1)) {
                break;
            }
            nextLine = true;
        }
        return lastComment;
    }
}
