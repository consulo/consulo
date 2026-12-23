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

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.ReadAction;
import consulo.language.editor.highlight.ReadWriteAccessDetector;
import consulo.language.editor.refactoring.changeSignature.ChangeInfo;
import consulo.language.editor.refactoring.changeSignature.ChangeSignatureProcessorBase;
import consulo.language.editor.refactoring.changeSignature.OverriderMethodUsageInfo;
import consulo.language.editor.refactoring.changeSignature.ParameterInfo;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.RefactoringUIUtil;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.editor.refactoring.util.FixableUsageInfo;
import consulo.language.editor.refactoring.util.FixableUsagesRefactoringProcessor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiNamedElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.UsageInfo;
import consulo.usage.UsageViewDescriptor;
import consulo.util.collection.MultiMap;
import consulo.util.lang.ref.SimpleReference;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

public final class IntroduceParameterObjectProcessor<M extends PsiNamedElement, P extends ParameterInfo, C extends IntroduceParameterObjectClassDescriptor<M, P>>
    extends FixableUsagesRefactoringProcessor {
    private final C myClassDescriptor;
    private final M myMethod;
    private final ChangeInfo myChangeInfo;
    private final P myMergedParameterInfo;
    private final IntroduceParameterObjectDelegate<M, P, C> myDelegate;
    private final ReadWriteAccessDetector.Access[] myAccessors;

    public IntroduceParameterObjectProcessor(M method, C classDescriptor, List<P> oldMethodParameters, boolean keepMethodAsDelegate) {
        super(method.getProject());
        myClassDescriptor = classDescriptor;
        myMethod = method;

        P[] paramsToMerge = classDescriptor.getParamsToMerge();
        List<P> newParams = new ArrayList<>();
        int anchor = -1;
        for (int oldIdx = 0; oldIdx < oldMethodParameters.size(); oldIdx++) {
            P param = oldMethodParameters.get(oldIdx);
            P mergedParameterInfo = classDescriptor.getParameterInfo(oldIdx);
            if (mergedParameterInfo != null) {
                if (anchor == -1) {
                    anchor = oldIdx;
                }
            }
            else {
                newParams.add(param);
            }
        }

        IntroduceParameterObjectDelegate<M, P, C> delegate = IntroduceParameterObjectDelegate.findDelegate(method);
        myDelegate = Objects.requireNonNull(delegate, () -> String.valueOf(method));
        myMergedParameterInfo = myDelegate.createMergedParameterInfo(classDescriptor, method, oldMethodParameters);
        newParams.add(anchor, myMergedParameterInfo);

        myChangeInfo = myDelegate.createChangeSignatureInfo(myMethod, newParams, keepMethodAsDelegate);
        myAccessors = new ReadWriteAccessDetector.Access[paramsToMerge.length];
    }

    @Override
    @RequiredReadAction
    @SuppressWarnings({"unchecked", "rawtypes"})
    protected void findUsages(List<FixableUsageInfo> usages) {
        if (myClassDescriptor.isUseExistingClass()) {
            myClassDescriptor.setExistingClassCompatibleConstructor(myClassDescriptor.findCompatibleConstructorInExistingClass(myMethod));
        }
        List<PsiNamedElement> methodHierarchy = new ArrayList<>();
        methodHierarchy.add(myMethod);
        for (UsageInfo info : ChangeSignatureProcessorBase.findUsages(myChangeInfo)) {
            if (info instanceof OverriderMethodUsageInfo overriderInfo) {
                methodHierarchy.add(overriderInfo.getOverridingMethod());
            }
            usages.add(new ChangeSignatureUsageWrapper(info));
        }

        P[] paramsToMerge = myClassDescriptor.getParamsToMerge();
        for (PsiNamedElement element : methodHierarchy) {
            IntroduceParameterObjectDelegate delegate = IntroduceParameterObjectDelegate.findDelegate(element);
            if (delegate != null) {
                for (int i = 0; i < paramsToMerge.length; i++) {
                    ReadWriteAccessDetector.Access access = delegate.collectInternalUsages(
                        usages,
                        element,
                        myClassDescriptor,
                        paramsToMerge[i],
                        myMergedParameterInfo.getName()
                    );
                    if (myAccessors[i] == null || access == ReadWriteAccessDetector.Access.Write) {
                        myAccessors[i] = access;
                    }
                }
            }
        }

        myDelegate.collectUsagesToGenerateMissedFieldAccessors(usages, myMethod, myClassDescriptor, myAccessors);
        myDelegate.collectAdditionalFixes(usages, myMethod, myClassDescriptor);
    }

    @Override
    @RequiredUIAccess
    protected CompletableFuture<Boolean> preprocessUsagesAsync(SimpleReference<UsageInfo[]> refUsages) {
        UsageInfo[] usageInfos = refUsages.get();
        MultiMap<PsiElement, LocalizeValue> conflicts = new MultiMap<>();
        myDelegate.collectConflicts(conflicts, usageInfos, myMethod, myClassDescriptor);

        List<UsageInfo> changeSignatureUsages = new ArrayList<>();
        Set<PsiFile> filesWithUsages = new HashSet<>();
        for (UsageInfo usageInfo : usageInfos) {
            if (usageInfo instanceof ChangeSignatureUsageWrapper wrapper) {
                UsageInfo info = wrapper.getInfo();
                PsiElement element = info.getElement();
                if (element != null && IntroduceParameterObjectDelegate.findDelegate(element) == null) {
                    PsiFile containingFile = element.getContainingFile();
                    if (filesWithUsages.add(containingFile)) {
                        conflicts.putValue(
                            element,
                            RefactoringLocalize.dialogMessageMethodOverriddenInLanguageThatDoesnTSupportThisRefactoring(
                                RefactoringUIUtil.getDescription(myMethod, false),
                                element.getLanguage().getDisplayName()
                            ).capitalize()
                        );
                    }
                }
                changeSignatureUsages.add(info);
            }
            else if (usageInfo instanceof FixableUsageInfo fixableUsageInfo) {
                LocalizeValue conflictMessage = fixableUsageInfo.getConflictMessage();
                if (conflictMessage != null && conflictMessage.isNotEmpty()) {
                    conflicts.putValue(usageInfo.getElement(), conflictMessage);
                }
            }
        }

        SimpleReference<UsageInfo[]> changeSignatureRefUsages = SimpleReference.create(changeSignatureUsages.toArray(UsageInfo.EMPTY_ARRAY));
        Runnable collectConflicts = () -> ReadAction.run(
            () -> ChangeSignatureProcessorBase.collectConflictsFromExtensions(changeSignatureRefUsages, conflicts, myChangeInfo)
        );
        return CommonRefactoringUtil.runWithProgress(myProject, RefactoringLocalize.detectingPossibleConflicts(), collectConflicts)
            .thenCompose(completed -> completed
                ? showConflictsAsync(conflicts, usageInfos)
                : CompletableFuture.completedFuture(Boolean.FALSE));
    }

    @Override
    protected UsageViewDescriptor createUsageViewDescriptor(UsageInfo[] usages) {
        return new IntroduceParameterObjectUsageViewDescriptor(myMethod);
    }

    @Override
    @RequiredWriteAction
    protected void performRefactoring(UsageInfo[] usageInfos) {
        PsiElement aClass = myClassDescriptor.createClass(myMethod, myAccessors);
        if (aClass != null) {
            myClassDescriptor.setExistingClass(aClass);
            super.performRefactoring(usageInfos);
            List<UsageInfo> changeSignatureUsages = new ArrayList<>();
            for (UsageInfo info : usageInfos) {
                if (info instanceof ChangeSignatureUsageWrapper wrapper) {
                    changeSignatureUsages.add(wrapper.getInfo());
                }
            }
            ChangeSignatureProcessorBase.doChangeSignature(myChangeInfo, changeSignatureUsages.toArray(UsageInfo.EMPTY_ARRAY));
        }
    }

    @Override
    protected LocalizeValue getCommandName() {
        return RefactoringLocalize.refactoringIntroduceParameterObjectCommandName(myClassDescriptor.getClassName(), myMethod.getName());
    }

    public static final class ChangeSignatureUsageWrapper extends FixableUsageInfo {
        private final UsageInfo myInfo;

        @RequiredReadAction
        public ChangeSignatureUsageWrapper(UsageInfo info) {
            super(info.getElement());
            myInfo = info;
        }

        public UsageInfo getInfo() {
            return myInfo;
        }

        @Override
        public void fixUsage() throws IncorrectOperationException {
        }
    }
}
