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
package consulo.language.editor.refactoring.memberPushDown;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.application.Application;
import consulo.component.extension.ExtensionPointCacheKey;
import consulo.language.Language;
import consulo.language.editor.refactoring.classMember.MemberInfoBase;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.extension.ByLanguageValue;
import consulo.language.extension.LanguageExtension;
import consulo.language.extension.LanguageOneToMany;
import consulo.language.extension.LanguageOneToOne;
import consulo.language.findUsage.DescriptiveNameUtil;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.ui.MessageBoxes;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.UsageInfo;
import consulo.util.collection.MultiMap;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Language support of the Push Members Down refactoring.
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public abstract class PushDownDelegate<MemberInfo extends MemberInfoBase<Member>, Member extends PsiElement> implements LanguageExtension {
    @SuppressWarnings("rawtypes")
    private static final ExtensionPointCacheKey<PushDownDelegate, ByLanguageValue<PushDownDelegate>> KEY =
        ExtensionPointCacheKey.create("PushDownDelegate", LanguageOneToOne.build());

    @SuppressWarnings("rawtypes")
    private static final ExtensionPointCacheKey<PushDownDelegate, ByLanguageValue<List<PushDownDelegate>>> ALL_KEY =
        ExtensionPointCacheKey.create("PushDownDelegate#all", LanguageOneToMany.build(false));

    @SuppressWarnings("unchecked")
    public static <MemberInfo extends MemberInfoBase<Member>, Member extends PsiElement> @Nullable PushDownDelegate<MemberInfo, Member> findDelegate(
        PsiElement sourceClass
    ) {
        return Application.get().getExtensionPoint(PushDownDelegate.class).getOrBuildCache(KEY).get(sourceClass.getLanguage());
    }

    @SuppressWarnings("rawtypes")
    protected static @Nullable PushDownDelegate findDelegateForTarget(PsiElement sourceClass, PsiElement targetClass) {
        List<PushDownDelegate> delegates =
            Application.get().getExtensionPoint(PushDownDelegate.class).getOrBuildCache(ALL_KEY).requiredGet(targetClass.getLanguage());
        for (PushDownDelegate delegate : delegates) {
            if (delegate.isApplicableForSource(sourceClass)) {
                return delegate;
            }
        }
        return null;
    }

    /**
     * Check if delegate can process pushed members from the sourceClass.
     * It is used to find appropriate delegate to process pushing from source class to target {@link #findDelegateForTarget(PsiElement, PsiElement)}.
     * <p>
     * Implementations are supposed to override this method when overriding default behaviour for the language,
     * e.g. pushing members from groovy class to java, groovy could provide additional delegate which inherits delegate for java and accepts groovy sources.
     * Methods to process target class should be updated to cope with source of another language (e.g. calling super on PushDownData translated to java):
     * {@link #checkTargetClassConflicts(PsiElement, PushDownData, MultiMap, NewSubClassData)},
     * {@link #pushDownToClass(PsiElement, PushDownData)}
     */
    protected abstract boolean isApplicableForSource(PsiElement sourceClass);

    /**
     * Find classes to push members down.
     */
    protected abstract List<PsiElement> findInheritors(PushDownData<MemberInfo, Member> pushDownData);

    protected UsageInfo createUsageInfo(PsiElement element) {
        return new UsageInfo(element);
    }

    /**
     * Collect conflicts inside sourceClass assuming members would be removed,
     * e.g. check if members remaining in source class do not depend on moved members
     */
    protected abstract void checkSourceClassConflicts(PushDownData<MemberInfo, Member> pushDownData, MultiMap<PsiElement, LocalizeValue> conflicts);

    /**
     * Collect conflicts inside targetClass assuming methods would be pushed,
     * e.g. check if target class already has field with the same name, some references types
     * won't be accessible anymore, etc
     * <p>
     * If {@code targetClass == null} (target class should be created), then subClassData would be not null
     */
    protected abstract void checkTargetClassConflicts(
        @Nullable PsiElement targetClass,
        PushDownData<MemberInfo, Member> pushDownData,
        MultiMap<PsiElement, LocalizeValue> conflicts,
        @Nullable NewSubClassData subClassData
    );

    /**
     * Could be used e.g. to encode mutual references between moved members
     */
    protected void prepareToPush(PushDownData<MemberInfo, Member> pushDownData) {
    }

    /**
     * Push members to the target class adjusting visibility, comments according to the policy, etc
     */
    protected abstract void pushDownToClass(PsiElement targetClass, PushDownData<MemberInfo, Member> pushDownData);

    /**
     * Remove members from the source class according to the abstract flag.
     */
    protected abstract void removeFromSourceClass(PushDownData<MemberInfo, Member> pushDownData);

    /**
     * Called if no inheritors were found in {@link #findInheritors(PushDownData)}. Should warn that members would be deleted and
     * suggest to create new target class if applicable
     *
     * @return completes with {@link NewSubClassData#ABORT_REFACTORING} if refactoring should be aborted,
     * null to proceed without inheritors (members would be deleted from the source class and not added to the target),
     * new NewSubClassData(context, name) if new inheritor should be created with {@link #createSubClass(PsiElement, NewSubClassData)}
     */
    @RequiredUIAccess
    protected CompletableFuture<@Nullable NewSubClassData> preprocessNoInheritorsFoundAsync(PsiElement sourceClass, LocalizeValue conflictDialogTitle) {
        LocalizeValue message = LocalizeValue.join(
            "\n",
            RefactoringLocalize.class0DoesNotHaveInheritors(DescriptiveNameUtil.getDescriptiveName(sourceClass)),
            RefactoringLocalize.pushDownWillDeleteMembers()
        );
        return MessageBoxes.yesNo()
            .asWarning()
            .title(conflictDialogTitle)
            .text(message)
            .showAsync(sourceClass.getProject())
            .thenApply(yes -> Boolean.TRUE.equals(yes) ? null : NewSubClassData.ABORT_REFACTORING);
    }

    /**
     * Create sub class with {@code subClassData.getNewClassName()} in the specified context if no inheritors were found
     */
    protected @Nullable PsiElement createSubClass(PsiElement aClass, NewSubClassData subClassData) {
        return null;
    }
}
