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
package consulo.language.editor.refactoring.introduceParameterObject;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.application.Application;
import consulo.component.extension.ExtensionPointCacheKey;
import consulo.language.Language;
import consulo.language.editor.highlight.ReadWriteAccessDetector;
import consulo.language.editor.refactoring.action.RefactoringActionHandler;
import consulo.language.editor.refactoring.changeSignature.ChangeInfo;
import consulo.language.editor.refactoring.changeSignature.ParameterInfo;
import consulo.language.editor.refactoring.util.FixableUsageInfo;
import consulo.language.extension.ByLanguageValue;
import consulo.language.extension.LanguageExtension;
import consulo.language.extension.LanguageOneToOne;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiNamedElement;
import consulo.localize.LocalizeValue;
import consulo.usage.UsageInfo;
import consulo.util.collection.MultiMap;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;

/**
 * Language support of the Introduce Parameter Object refactoring.
 *
 * @param <M> method type parameter for which delegate would work
 * @param <P> parameter info type, should correspond to the change signature's parameter info of the corresponding language
 * @param <C> IntroduceParameterObjectClassDescriptor's type which describes class of a new parameter to introduce:
 *            parameters to merge, their order, names and types as well as new class location, etc
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public abstract class IntroduceParameterObjectDelegate<M extends PsiNamedElement, P extends ParameterInfo, C extends IntroduceParameterObjectClassDescriptor<M, P>>
    implements LanguageExtension {
    @SuppressWarnings("rawtypes")
    private static final ExtensionPointCacheKey<IntroduceParameterObjectDelegate, ByLanguageValue<IntroduceParameterObjectDelegate>> KEY =
        ExtensionPointCacheKey.create("IntroduceParameterObjectDelegate", LanguageOneToOne.build());

    @SuppressWarnings("rawtypes")
    public static @Nullable IntroduceParameterObjectDelegate forLanguage(Language language) {
        return Application.get().getExtensionPoint(IntroduceParameterObjectDelegate.class).getOrBuildCache(KEY).get(language);
    }

    /**
     * Find delegate by element language. Delegate must be registered as language extension.
     */
    @SuppressWarnings("unchecked")
    public static <M extends PsiNamedElement, P extends ParameterInfo, C extends IntroduceParameterObjectClassDescriptor<M, P>>
    @Nullable IntroduceParameterObjectDelegate<M, P, C> findDelegate(PsiElement element) {
        return Application.get().getExtensionPoint(IntroduceParameterObjectDelegate.class).getOrBuildCache(KEY).get(element.getLanguage());
    }

    /**
     * Used from the Introduce Parameter Object action in order to detect if current element is inside method which is possible to refactor
     *
     * @param element current element from DataContext
     */
    public abstract boolean isEnabledOn(PsiElement element);

    /**
     * Refactoring handler should choose which method to refactor based on element selected, e.g. suggest to choose super method if selected method overrides another method.
     * {@link AbstractIntroduceParameterObjectDialog} should be implemented to start the refactoring
     */
    public abstract @Nullable RefactoringActionHandler getHandler(PsiElement element);

    /**
     * @return {@link consulo.language.editor.refactoring.changeSignature.MethodDescriptor#getParameters()}
     */
    public abstract List<P> getAllMethodParameters(M sourceMethod);

    /**
     * Resulted parameter info should implement {@link ParameterInfo#getActualValue(PsiElement, Object)} so the call site would be updated with actual values.
     * At the same time, usages in another languages should be correctly proceed. In order to do that, usage's delegate should be found and
     * {@link #createNewParameterInitializerAtCallSite(PsiElement, IntroduceParameterObjectClassDescriptor, List, Object)}
     * should be called to provide actual value
     *
     * @return parameter info which would merge arguments on the call site, with name according to parameter class
     */
    public abstract P createMergedParameterInfo(C descriptor, M method, List<? extends P> oldMethodParameters);

    /**
     * Call site should be updated according to the selected parameters, which correspond to the parameters to merge ({@link IntroduceParameterObjectClassDescriptor#getParamsToMerge()})
     * E.g. for the call foo(a, b, c) and parameter class which corresponds to the first 2 parameters, actual value should represent foo(new P(a, b), c)
     *
     * @param substitutor should contain call substitutor before change signature replaced parameters
     */
    @SuppressWarnings("rawtypes")
    public abstract @Nullable PsiElement createNewParameterInitializerAtCallSite(
        PsiElement callExpression,
        IntroduceParameterObjectClassDescriptor descriptor,
        List<? extends ParameterInfo> oldMethodParameters,
        @Nullable Object substitutor
    );

    /**
     * Pass new parameter infos to the change info constructor which corresponds to the language of this delegate
     */
    public abstract ChangeInfo createChangeSignatureInfo(M method, List<? extends P> newParameterInfos, boolean delegate);

    /**
     * Collect in usages reference to the parameter inside overridingMethod.
     *
     * @param <M1>             method type of the original delegate
     * @param <P1>             parameter info type of the original delegate
     * @param usages           collection to store usages
     * @param overridingMethod method where usages would be searched.
     *                         As method could override method from another language,
     *                         overriding method defines the delegate to use though class descriptor could belong to another language.
     * @param classDescriptor  descriptor of the created class
     * @param parameterInfo    parameter which usages are collected.
     *                         parameterInfo#getOldIndex and overridingMethod should provide the real parameter to search
     * @param mergedParamName  name for new parameter, chosen in {@link #createMergedParameterInfo(IntroduceParameterObjectClassDescriptor, PsiNamedElement, List)}
     * @return access level which is required for a parameter {@link ReadWriteAccessDetector.Access}. If write access is needed, both accessors are expected.
     */
    public abstract <M1 extends PsiNamedElement, P1 extends ParameterInfo> ReadWriteAccessDetector.@Nullable Access collectInternalUsages(
        Collection<? super FixableUsageInfo> usages,
        M overridingMethod,
        IntroduceParameterObjectClassDescriptor<M1, P1> classDescriptor,
        P1 parameterInfo,
        String mergedParamName
    );

    /**
     * Collect in {@code usages} fixes to generate field's accessors.
     * If {@link #collectInternalUsages(Collection, PsiNamedElement, IntroduceParameterObjectClassDescriptor, ParameterInfo, String)}
     * returns not null value, corresponding to the parameter field requires an accessor.
     * <p>
     * To detect what accessor is required, use {@code accessors[descriptor.getParamsToMerge()[paramIdx].getOldIdx()]}
     */
    public abstract void collectUsagesToGenerateMissedFieldAccessors(
        Collection<? super FixableUsageInfo> usages,
        M method,
        C descriptor,
        ReadWriteAccessDetector.@Nullable Access[] accessors
    );

    /**
     * Collect in {@code usages} necessary fixes to change visibility, javadocs, etc
     */
    public abstract void collectAdditionalFixes(Collection<? super FixableUsageInfo> usages, M method, C descriptor);

    /**
     * Collect conflicts in {@code conflicts}
     */
    public abstract void collectConflicts(MultiMap<PsiElement, LocalizeValue> conflicts, UsageInfo[] infos, M method, C classDescriptor);
}
