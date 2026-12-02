/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.find;

import consulo.annotation.access.RequiredReadAction;
import consulo.document.util.TextRange;
import consulo.language.editor.highlight.ReadWriteAccessDetector;
import consulo.language.editor.highlight.usage.HighlightUsagesUtil;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiReference;
import consulo.language.psi.ReferenceRange;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.lang.Couple;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The usages of an element inside another one, as highlighting the identifier under the caret finds them.
 */
public final class IdentifierHighlightingUtil {
    private static final Logger LOG = Logger.getInstance(IdentifierHighlightingUtil.class);

    private IdentifierHighlightingUtil() {
    }

    /**
     * @return the handler finding the usages of the element; null when no factory handles it
     */
    public static @Nullable FindUsagesHandler findUsagesHandler(Project project, PsiElement element, boolean forHighlightUsages) {
        for (FindUsagesHandlerFactory factory : project.getExtensionPoint(FindUsagesHandlerFactory.class).getExtensionList()) {
            if (factory.canFindUsages(element)) {
                FindUsagesHandler handler = factory.createFindUsagesHandler(element, forHighlightUsages);
                if (handler == FindUsagesHandler.NULL_HANDLER) {
                    return null;
                }
                if (handler != null) {
                    return handler;
                }
            }
        }
        return null;
    }

    /**
     * Returns read and write usages of psi element inside a single element
     *
     * @param target     target psi element
     * @param psiElement psi element to search in
     * @return a pair where first element is read usages and second is write usages
     */
    @RequiredReadAction
    public static Couple<Collection<TextRange>> getHighlightUsages(PsiElement target, PsiElement psiElement, boolean withDeclarations) {
        return getUsages(target, psiElement, withDeclarations, true);
    }

    /**
     * Returns usages of psi element inside a single element
     *
     * @param target     target psi element
     * @param psiElement psi element to search in
     */
    @RequiredReadAction
    public static Collection<TextRange> getUsages(PsiElement target, PsiElement psiElement, boolean withDeclarations) {
        return getUsages(target, psiElement, withDeclarations, false).first;
    }

    @RequiredReadAction
    private static Couple<Collection<TextRange>> getUsages(
        PsiElement target,
        PsiElement psiElement,
        boolean withDeclarations,
        boolean detectAccess
    ) {
        List<TextRange> readRanges = new ArrayList<>();
        List<TextRange> writeRanges = new ArrayList<>();
        ReadWriteAccessDetector detector = detectAccess ? ReadWriteAccessDetector.findDetector(target) : null;
        FindUsagesHandler findUsagesHandler = findUsagesHandler(target.getProject(), target, true);
        LocalSearchScope scope = new LocalSearchScope(psiElement);
        Collection<PsiReference> refs = findUsagesHandler != null
            ? findUsagesHandler.findReferencesToHighlight(target, scope)
            : ReferencesSearch.search(target, scope).findAll();
        for (PsiReference psiReference : refs) {
            if (psiReference == null) {
                LOG.error("Null reference returned, findUsagesHandler=" + findUsagesHandler + "; target=" + target + " of " + target.getClass());
                continue;
            }
            List<TextRange> destination;
            if (detector == null || detector.getReferenceAccess(target, psiReference) == ReadWriteAccessDetector.Access.Read) {
                destination = readRanges;
            }
            else {
                destination = writeRanges;
            }
            collectRangesToHighlight(psiReference, destination);
        }

        if (withDeclarations) {
            TextRange declRange = HighlightUsagesUtil.getNameIdentifierRange(psiElement.getContainingFile(), target);
            if (declRange != null) {
                if (detector != null && detector.isDeclarationWriteAccess(target)) {
                    writeRanges.add(declRange);
                }
                else {
                    readRanges.add(declRange);
                }
            }
        }

        return Couple.<Collection<TextRange>>of(readRanges, writeRanges);
    }

    /**
     * Adds the ranges of the reference, in the host file when the reference is injected.
     */
    @RequiredReadAction
    public static List<TextRange> collectRangesToHighlight(PsiReference ref, List<TextRange> result) {
        for (TextRange relativeRange : ReferenceRange.getRanges(ref)) {
            PsiElement element = ref.getElement();
            TextRange range = safeCut(element.getTextRange(), relativeRange);
            // injection occurs
            result.add(InjectedLanguageManager.getInstance(element.getProject()).injectedToHost(element, range));
        }
        return result;
    }

    private static TextRange safeCut(TextRange range, TextRange relative) {
        int start = Math.min(range.getEndOffset(), range.getStartOffset() + relative.getStartOffset());
        int end = Math.min(range.getEndOffset(), range.getStartOffset() + relative.getEndOffset());
        return new TextRange(start, end);
    }
}
