// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.action.list;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.application.Application;
import consulo.component.extension.ExtensionPointCacheKey;
import consulo.document.util.TextRange;
import consulo.language.Language;
import consulo.language.extension.ByLanguageValue;
import consulo.language.extension.LanguageExtension;
import consulo.language.extension.LanguageOneToMany;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Describe the structure of split / join operations for list elements.
 * <pre>
 *  test(p1, p2, p3)
 * </pre>
 * and
 * <pre>
 *  test(p1,
 *       p2,
 *       p3)
 * </pre>
 * The actions provide operations to convert form (1) to (2) and back
 *
 * @see DefaultListSplitJoinContext default implementation
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface ListSplitJoinContext extends LanguageExtension {
    ExtensionPointCacheKey<ListSplitJoinContext, ByLanguageValue<List<ListSplitJoinContext>>> KEY =
        ExtensionPointCacheKey.create("ListSplitJoinContext", LanguageOneToMany.build(false));

    static List<ListSplitJoinContext> forLanguage(Application application, Language language) {
        return application.getExtensionPoint(ListSplitJoinContext.class).getOrBuildCache(KEY).requiredGet(language);
    }

    /**
     * Checks if the split operation is available in the context
     */
    boolean isSplitAvailable(ListWithElements data);

    /**
     * Checks if the join operation is available in the context
     */
    boolean isJoinAvailable(ListWithElements data);

    /**
     * Extracts list and elements for the operations. Null means that the operation isn't available
     */
    @Nullable ListWithElements extractData(PsiElement context);

    /**
     * Text for the split operation, to show in the editor
     */
    LocalizeValue getSplitText(ListWithElements data);

    /**
     * Text for the join operation, to show in the editor
     */
    LocalizeValue getJoinText(ListWithElements data);

    /**
     * Reformat the range after processing. It is delegated to context, because based on the psi structure it can be optional
     */
    void reformatRange(PsiFile file, TextRange rangeToAdjust, JoinOrSplit split);

    /**
     * Collects the ordered list (asc) of replacements to update document for the splitting
     */
    List<Pair<TextRange, String>> getReplacementsForSplitting(ListWithElements data);

    /**
     * Collects the ordered list (asc) of replacements to update document for the joining
     */
    List<Pair<TextRange, String>> getReplacementsForJoining(ListWithElements data);
}
