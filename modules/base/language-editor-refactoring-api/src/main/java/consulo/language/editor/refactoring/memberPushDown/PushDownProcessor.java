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

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.language.editor.refactoring.BaseRefactoringProcessor;
import consulo.language.editor.refactoring.classMember.MemberInfoBase;
import consulo.language.editor.refactoring.event.RefactoringEventData;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.ui.util.DocCommentPolicy;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.UsageInfo;
import consulo.usage.UsageViewDescriptor;
import consulo.util.collection.MultiMap;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

public class PushDownProcessor<MemberInfo extends MemberInfoBase<Member>, Member extends PsiElement, Klass extends PsiElement>
    extends BaseRefactoringProcessor {
    private static final Logger LOG = Logger.getInstance(PushDownProcessor.class);

    private @Nullable NewSubClassData mySubClassData;
    private final PushDownDelegate<MemberInfo, Member> myDelegate;
    private final PushDownData<MemberInfo, Member> myPushDownData;

    public PushDownProcessor(Klass sourceClass, List<MemberInfo> memberInfos, DocCommentPolicy javaDocPolicy) {
        this(sourceClass, memberInfos, javaDocPolicy, false);
    }

    public PushDownProcessor(Klass sourceClass, List<MemberInfo> memberInfos, DocCommentPolicy javaDocPolicy, boolean preserveExternalLinks) {
        super(sourceClass.getProject());
        myDelegate = Objects.requireNonNull(PushDownDelegate.findDelegate(sourceClass), () -> String.valueOf(sourceClass));
        myPushDownData = new PushDownData<>(sourceClass, memberInfos, javaDocPolicy, preserveExternalLinks);
    }

    @Override
    @SuppressWarnings("unchecked")
    protected UsageViewDescriptor createUsageViewDescriptor(UsageInfo[] usages) {
        return new PushDownUsageViewDescriptor<>((Klass) myPushDownData.getSourceClass(), myPushDownData.getMembersToMove());
    }

    @Override
    protected Collection<? extends PsiElement> getElementsToWrite(UsageViewDescriptor descriptor) {
        return Collections.singletonList(myPushDownData.getSourceClass());
    }

    @Override
    protected @Nullable RefactoringEventData getBeforeData() {
        RefactoringEventData data = new RefactoringEventData();
        data.addElement(myPushDownData.getSourceClass());
        List<PsiElement> members = new ArrayList<>();
        for (MemberInfo info : myPushDownData.getMembersToMove()) {
            members.add(info.getMember());
        }
        data.addElements(members);
        return data;
    }

    @Override
    protected @Nullable RefactoringEventData getAfterData(UsageInfo[] usages) {
        List<PsiElement> elements = new ArrayList<>();
        for (UsageInfo usage : usages) {
            elements.add(usage.getElement());
        }
        RefactoringEventData data = new RefactoringEventData();
        data.addElements(elements);
        return data;
    }

    @Override
    @RequiredReadAction
    protected UsageInfo[] findUsages() {
        List<PsiElement> inheritors = myDelegate.findInheritors(myPushDownData);
        UsageInfo[] usages = new UsageInfo[inheritors.size()];
        for (int i = 0; i < usages.length; i++) {
            usages[i] = myDelegate.createUsageInfo(inheritors.get(i));
        }
        return usages;
    }

    @Override
    @RequiredReadAction
    protected void collectConflicts(SimpleReference<UsageInfo[]> refUsages, MultiMap<PsiElement, LocalizeValue> conflicts) {
        mySubClassData = null;
        myDelegate.checkSourceClassConflicts(myPushDownData, conflicts);
        UsageInfo[] usages = refUsages.get();
        if (usages.length > 0) {
            checkTargetClassConflicts(usages, conflicts);
        }
    }

    @Override
    @RequiredUIAccess
    protected CompletableFuture<Boolean> preprocessUsagesAsync(
        SimpleReference<UsageInfo[]> refUsages,
        MultiMap<PsiElement, LocalizeValue> conflicts
    ) {
        UsageInfo[] usagesIn = refUsages.get();
        if (usagesIn.length > 0) {
            return showConflictsAsync(conflicts, usagesIn);
        }

        // no inheritor: the user may want a new subclass, whose conflicts are only known after the answer
        return continueOnUI(
            myDelegate.preprocessNoInheritorsFoundAsync(myPushDownData.getSourceClass(), getCommandName()),
            data -> {
                mySubClassData = data;
                if (data == NewSubClassData.ABORT_REFACTORING) {
                    return CompletableFuture.completedFuture(Boolean.FALSE);
                }
                if (data == null) {
                    return showConflictsAsync(conflicts, usagesIn);
                }
                return continueOnUI(
                    computeInReadAction(RefactoringLocalize.detectingPossibleConflicts(), () -> {
                        MultiMap<PsiElement, LocalizeValue> all = new MultiMap<>();
                        all.putAllValues(conflicts);
                        checkTargetClassConflicts(usagesIn, all);
                        return all;
                    }),
                    all -> all == null ? CompletableFuture.completedFuture(Boolean.FALSE) : showConflictsAsync(all, usagesIn)
                );
            }
        );
    }

    @RequiredReadAction
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void checkTargetClassConflicts(UsageInfo[] usagesIn, MultiMap<PsiElement, LocalizeValue> conflicts) {
        if (mySubClassData != null) {
            myDelegate.checkTargetClassConflicts(null, myPushDownData, conflicts, mySubClassData);
        }
        else {
            for (UsageInfo usage : usagesIn) {
                PsiElement element = usage.getElement();
                if (element != null) {
                    PushDownDelegate delegate = PushDownDelegate.findDelegateForTarget(myPushDownData.getSourceClass(), element);
                    if (delegate != null) {
                        delegate.checkTargetClassConflicts(element, myPushDownData, conflicts, null);
                    }
                    else {
                        conflicts.putValue(element, RefactoringLocalize.dialogMessageNotSupportedSourceTargetPairDetected());
                    }
                }
            }
        }
    }

    @Override
    protected void refreshElements(PsiElement[] elements) {
        if (elements.length == 1) {
            myPushDownData.setSourceClass(elements[0]);
        }
        else {
            LOG.assertTrue(false);
        }
    }

    @Override
    @RequiredWriteAction
    protected void performRefactoring(UsageInfo[] usages) {
        try {
            pushDownToClasses(usages);
            myDelegate.removeFromSourceClass(myPushDownData);
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
        }
    }

    @RequiredWriteAction
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void pushDownToClasses(UsageInfo[] usages) {
        myDelegate.prepareToPush(myPushDownData);
        PsiElement sourceClass = myPushDownData.getSourceClass();
        NewSubClassData subClassData = mySubClassData;
        if (subClassData != null) {
            PsiElement subClass = myDelegate.createSubClass(sourceClass, subClassData);
            if (subClass != null) {
                myDelegate.pushDownToClass(subClass, myPushDownData);
            }
        }
        else {
            for (UsageInfo usage : usages) {
                PsiElement element = usage.getElement();
                if (element != null) {
                    PushDownDelegate targetDelegate = PushDownDelegate.findDelegateForTarget(sourceClass, element);
                    if (targetDelegate != null) {
                        targetDelegate.pushDownToClass(element, myPushDownData);
                    }
                }
            }
        }
    }

    @Override
    protected LocalizeValue getCommandName() {
        return RefactoringLocalize.pushMembersDownTitle();
    }

    @Override
    protected @Nullable String getRefactoringId() {
        return "refactoring.push.down";
    }
}
