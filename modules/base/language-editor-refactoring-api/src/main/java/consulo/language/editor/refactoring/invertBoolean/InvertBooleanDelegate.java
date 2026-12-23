/*
 * Copyright 2000-2026 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.invertBoolean;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.component.extension.ExtensionPointCacheKey;
import consulo.language.Language;
import consulo.language.editor.refactoring.rename.RenameProcessor;
import consulo.language.extension.ByLanguageValue;
import consulo.language.extension.LanguageExtension;
import consulo.language.extension.LanguageOneToOne;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.UsageInfo;
import consulo.util.collection.MultiMap;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;

/**
 * Language support of the Invert Boolean refactoring.
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public abstract class InvertBooleanDelegate implements LanguageExtension {
    private static final ExtensionPointCacheKey<InvertBooleanDelegate, ByLanguageValue<InvertBooleanDelegate>> KEY =
        ExtensionPointCacheKey.create("InvertBooleanDelegate", LanguageOneToOne.build());

    public static @Nullable InvertBooleanDelegate forLanguage(Language language) {
        return Application.get().getExtensionPoint(InvertBooleanDelegate.class).getOrBuildCache(KEY).get(language);
    }

    public static @Nullable InvertBooleanDelegate findInvertBooleanDelegate(PsiElement element) {
        InvertBooleanDelegate delegate = forLanguage(element.getLanguage());
        return delegate != null && delegate.isVisibleOnElement(element) ? delegate : null;
    }

    /**
     * Quick check if element is potentially acceptable by delegate
     *
     * @return true if element is possible to invert, e.g. variable or method
     */
    public abstract boolean isVisibleOnElement(PsiElement element);

    /**
     * @return true if element is of boolean type
     */
    public abstract boolean isAvailableOnElement(PsiElement element);

    /**
     * Adjust element to invert, e.g. suggest to refactor super method instead of current
     *
     * @return completes with null if user canceled the operation
     */
    @RequiredUIAccess
    public abstract CompletableFuture<@Nullable PsiElement> adjustElementAsync(PsiElement element, Project project, @Nullable Editor editor);

    /**
     * Eventually collect additional elements to rename, e.g. override methods
     * and find expressions which need to be inverted, e.g. return method statements inside the method itself, etc
     *
     * @param renameProcessor null if element is not named or name was not changed
     */
    public abstract void collectRefElements(
        PsiElement element,
        @Nullable RenameProcessor renameProcessor,
        String newName,
        Collection<? super PsiElement> elementsToInvert
    );

    /**
     * Invoked from {@link #collectForeignElementsToInvert(PsiElement, PsiElement, Language, Collection)}
     * should be used to reject usages for elements from foreign language to be refactored
     *
     * @return null, if reference should not be reverted
     */
    public abstract @Nullable PsiElement getElementToInvert(PsiElement namedElement, PsiElement expression);

    /**
     * @return true, if element was found in current language
     */
    public boolean collectElementsToInvert(PsiElement namedElement, PsiElement expression, Collection<? super PsiElement> elementsToInvert) {
        PsiElement elementToInvert = getElementToInvert(namedElement, expression);
        if (elementToInvert != null) {
            elementsToInvert.add(elementToInvert);
            return true;
        }
        return false;
    }

    /**
     * Should be called from {@link #collectRefElements(PsiElement, RenameProcessor, String, Collection)}
     * to process found usages in foreign languages
     */
    protected static void collectForeignElementsToInvert(
        PsiElement namedElement,
        PsiElement expression,
        Language language,
        Collection<? super PsiElement> elementsToInvert
    ) {
        if (!expression.getLanguage().is(language)) {
            InvertBooleanDelegate delegate = findInvertBooleanDelegate(expression);
            if (delegate != null) {
                delegate.collectElementsToInvert(namedElement, expression, elementsToInvert);
            }
        }
    }

    /**
     * Replace expression with created negation
     *
     * @param expression to be inverted, found in {@link #collectRefElements(PsiElement, RenameProcessor, String, Collection)}
     */
    public abstract void replaceWithNegatedExpression(PsiElement expression);

    /**
     * Initialize variable with negated default initializer when default was initially omitted,
     * or invert variable initializer
     */
    public abstract void invertElementInitializer(PsiElement var);

    /**
     * Detect usages which can't be inverted
     */
    public void findConflicts(UsageInfo[] usageInfos, MultiMap<PsiElement, LocalizeValue> conflicts) {
    }
}
