/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.util;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ReadAction;
import consulo.component.ProcessCanceledException;
import consulo.content.scope.SearchScope;
import consulo.document.util.TextRange;
import consulo.find.FindManager;
import consulo.find.FindUsagesHandler;
import consulo.find.FindUsagesUtil;
import consulo.language.ast.ASTNode;
import consulo.language.parser.ParserDefinition;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiPolyVariantReference;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.scope.PsiSearchScopeUtil;
import consulo.language.psi.search.PsiSearchHelper;
import consulo.language.psi.search.TextOccurenceProcessor;
import consulo.language.psi.search.UsageSearchContext;
import consulo.logging.Logger;
import consulo.usage.NonCodeUsageInfo;
import consulo.usage.UsageInfo;
import consulo.usage.UsageInfoFactory;

import java.util.Collection;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

public class TextOccurrencesUtil {
    private static final Logger LOG = Logger.getInstance(TextOccurrencesUtil.class);

    private TextOccurrencesUtil() {
    }

    public static void addTextOccurences(
        PsiElement element,
        String stringToSearch,
        GlobalSearchScope searchScope,
        Collection<UsageInfo> results,
        UsageInfoFactory factory
    ) {
        processTextOccurences(
            element,
            stringToSearch,
            searchScope,
            t -> {
                results.add(t);
                return true;
            },
            factory
        );
    }

    public static boolean processTextOccurences(
        PsiElement element,
        String stringToSearch,
        GlobalSearchScope searchScope,
        Predicate<UsageInfo> processor,
        UsageInfoFactory factory
    ) {
        PsiSearchHelper helper = PsiSearchHelper.getInstance(element.getProject());

        return helper.processUsagesInNonJavaFiles(
            element,
            stringToSearch,
            (psiFile, startOffset, endOffset) -> {
                try {
                    UsageInfo usageInfo = ReadAction.compute(() -> factory.createUsageInfo(psiFile, startOffset, endOffset));
                    return usageInfo == null || processor.test(usageInfo);
                }
                catch (ProcessCanceledException e) {
                    throw e;
                }
                catch (Exception e) {
                    LOG.error(e);
                    return true;
                }
            },
            searchScope
        );
    }

    private static boolean processStringLiteralsContainingIdentifier(
        String identifier,
        SearchScope searchScope,
        PsiSearchHelper helper,
        Predicate<PsiElement> processor
    ) {
        @RequiredReadAction
        TextOccurenceProcessor occurrenceProcessor = (element, offsetInElement) -> {
            ParserDefinition definition = ParserDefinition.forLanguage(element.getLanguage());
            ASTNode node = element.getNode();
            if (definition != null && node != null
                && definition.getStringLiteralElements(element.getLanguageVersion()).contains(node.getElementType())) {
                return processor.test(element);
            }
            return true;
        };

        return helper.processElementsWithWord(occurrenceProcessor, searchScope, identifier, UsageSearchContext.IN_STRINGS, true);
    }

    public static boolean processUsagesInStringsAndComments(
        PsiElement element,
        String stringToSearch,
        boolean ignoreReferences,
        BiPredicate<PsiElement, TextRange> processor
    ) {
        SearchScope scope = PsiSearchScopeUtil.getUseScope(element);
        scope = GlobalSearchScope.projectScope(element.getProject()).intersectWith(scope);
        return processUsagesInStringsAndComments(element, scope, stringToSearch, ignoreReferences, processor);
    }

    public static boolean processUsagesInStringsAndComments(
        PsiElement element,
        SearchScope searchScope,
        String stringToSearch,
        boolean ignoreReferences,
        BiPredicate<PsiElement, TextRange> processor
    ) {
        PsiSearchHelper helper = PsiSearchHelper.getInstance(element.getProject());
        @RequiredReadAction
        Predicate<PsiElement> commentOrLiteralProcessor = literal -> processTextIn(literal, stringToSearch, ignoreReferences, processor);
        return processStringLiteralsContainingIdentifier(stringToSearch, searchScope, helper, commentOrLiteralProcessor) &&
            helper.processCommentsContainingIdentifier(stringToSearch, searchScope, commentOrLiteralProcessor);
    }

    public static void addUsagesInStringsAndComments(
        PsiElement element,
        String stringToSearch,
        Collection<UsageInfo> results,
        UsageInfoFactory factory
    ) {
        Object lock = new Object();
        processUsagesInStringsAndComments(
            element,
            stringToSearch,
            false,
            (commentOrLiteral, textRange) -> {
                UsageInfo usageInfo = factory.createUsageInfo(commentOrLiteral, textRange.getStartOffset(), textRange.getEndOffset());
                if (usageInfo != null) {
                    synchronized (lock) {
                        results.add(usageInfo);
                    }
                }
                return true;
            }
        );
    }

    @RequiredReadAction
    private static boolean processTextIn(
        PsiElement scope,
        String stringToSearch,
        boolean ignoreReferences,
        BiPredicate<PsiElement, TextRange> processor
    ) {
        String text = scope.getText();
        for (int offset = 0; offset < text.length(); offset++) {
            offset = text.indexOf(stringToSearch, offset);
            if (offset < 0) {
                break;
            }
            PsiReference referenceAt = scope.findReferenceAt(offset);
            if (!ignoreReferences &&
                referenceAt != null &&
                (referenceAt.resolve() != null
                    || referenceAt instanceof PsiPolyVariantReference polyRef && polyRef.multiResolve(true).length > 0)) {
                continue;
            }

            if (offset > 0) {
                char c = text.charAt(offset - 1);
                if (Character.isJavaIdentifierPart(c) && c != '$') {
                    if (offset < 2 || text.charAt(offset - 2) != '\\') {
                        continue;  //escape sequence
                    }
                }
            }

            if (offset + stringToSearch.length() < text.length()) {
                char c = text.charAt(offset + stringToSearch.length());
                if (Character.isJavaIdentifierPart(c) && c != '$') {
                    continue;
                }
            }

            TextRange textRange = new TextRange(offset, offset + stringToSearch.length());
            if (!processor.test(scope, textRange)) {
                return false;
            }

            offset += stringToSearch.length();
        }
        return true;
    }

    public static boolean isSearchTextOccurencesEnabled(PsiElement element) {
        FindUsagesHandler handler = FindManager.getInstance(element.getProject()).getFindUsagesHandler(element, true);
        return FindUsagesUtil.isSearchForTextOccurrencesAvailable(element, false, handler);
    }

    public static void findNonCodeUsages(
        PsiElement element,
        String stringToSearch,
        boolean searchInStringsAndComments,
        boolean searchInNonJavaFiles,
        String newQName,
        Collection<UsageInfo> results
    ) {
        if (searchInStringsAndComments || searchInNonJavaFiles) {
            UsageInfoFactory factory = createUsageInfoFactory(element, newQName);

            if (searchInStringsAndComments) {
                addUsagesInStringsAndComments(element, stringToSearch, results, factory);
            }

            if (searchInNonJavaFiles) {
                GlobalSearchScope projectScope = GlobalSearchScope.projectScope(element.getProject());
                addTextOccurences(element, stringToSearch, projectScope, results, factory);
            }
        }
    }

    private static UsageInfoFactory createUsageInfoFactory(PsiElement element, String newQName) {
        return (usage, startOffset, endOffset) -> {
            int start = usage.getTextRange().getStartOffset();
            return NonCodeUsageInfo.create(usage.getContainingFile(), start + startOffset, start + endOffset, element, newQName);
        };
    }
}
