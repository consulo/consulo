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

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.language.editor.refactoring.BaseRefactoringProcessor;
import consulo.language.editor.refactoring.rename.RenameProcessor;
import consulo.language.editor.refactoring.rename.RenameUtil;
import consulo.language.editor.refactoring.ui.ConflictsDialogDescriptor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiNamedElement;
import consulo.language.psi.SmartPointerManager;
import consulo.language.psi.SmartPsiElementPointer;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.MoveRenameUsageInfo;
import consulo.usage.UsageInfo;
import consulo.usage.UsageViewDescriptor;
import consulo.util.collection.MultiMap;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

public final class InvertBooleanProcessor extends BaseRefactoringProcessor {
    private static final Logger LOG = Logger.getInstance(InvertBooleanProcessor.class);

    private final InvertBooleanDelegate myDelegate;
    private PsiElement myElement;
    private final String myNewName;
    private final @Nullable RenameProcessor myRenameProcessor;
    private final Map<UsageInfo, SmartPsiElementPointer<PsiElement>> myToInvert = new HashMap<>();
    private final MultiMap<PsiElement, LocalizeValue> myRenameConflicts = new MultiMap<>();
    private final SmartPointerManager mySmartPointerManager;

    @RequiredReadAction
    public InvertBooleanProcessor(PsiElement namedElement, String newName) {
        super(namedElement.getProject());
        myElement = namedElement;
        myNewName = newName;
        Project project = namedElement.getProject();
        boolean canRename = namedElement instanceof PsiNamedElement named && !Objects.equals(named.getName(), myNewName);
        myRenameProcessor = canRename ? new RenameProcessor(project, namedElement, newName, false, false) {
            @Override
            protected ConflictsDialogDescriptor createConflictsDialog(
                MultiMap<PsiElement, LocalizeValue> conflicts,
                UsageInfo @Nullable [] usages
            ) {
                return new ConflictsDialogDescriptor(
                    myProject,
                    conflicts,
                    usages == null ? null : () -> InvertBooleanProcessor.this.execute(usages),
                    false,
                    true
                );
            }

            @Override
            protected void prepareSuccessful() {
                InvertBooleanProcessor.this.prepareSuccessful();
            }
        } : null;
        mySmartPointerManager = SmartPointerManager.getInstance(project);
        myDelegate = Objects.requireNonNull(InvertBooleanDelegate.findInvertBooleanDelegate(myElement), () -> String.valueOf(myElement));
    }

    @Override
    protected UsageViewDescriptor createUsageViewDescriptor(UsageInfo[] usages) {
        return new InvertBooleanUsageViewDescriptor(myElement);
    }

    @Override
    @RequiredReadAction
    protected void collectConflicts(SimpleReference<UsageInfo[]> refUsages, MultiMap<PsiElement, LocalizeValue> conflicts) {
        myRenameConflicts.clear();
        myDelegate.findConflicts(refUsages.get(), conflicts);
        // the rename is asked about only when the inversion itself has no conflicts
        if (conflicts.isEmpty() && myRenameProcessor != null) {
            myRenameProcessor.collectConflicts(refUsages, myRenameConflicts);
        }
    }

    @Override
    @RequiredUIAccess
    protected CompletableFuture<Boolean> preprocessUsagesAsync(
        SimpleReference<UsageInfo[]> refUsages,
        MultiMap<PsiElement, LocalizeValue> conflicts
    ) {
        if (!conflicts.isEmpty()) {
            return showConflictsAsync(conflicts, refUsages.get());
        }

        if (myRenameProcessor == null) {
            prepareSuccessful();
            return CompletableFuture.completedFuture(Boolean.TRUE);
        }
        return myRenameProcessor.preprocessUsagesAsync(refUsages, myRenameConflicts).thenApply(proceed -> {
            if (proceed) {
                prepareSuccessful();
            }
            return proceed;
        });
    }

    @Override
    @RequiredReadAction
    protected UsageInfo[] findUsages() {
        myToInvert.clear();
        Set<PsiElement> elementsToInvert = new LinkedHashSet<>();
        myDelegate.collectRefElements(myElement, myRenameProcessor, myNewName, elementsToInvert);
        List<SmartPsiElementPointer<PsiElement>> toInvert = new ArrayList<>();
        for (PsiElement element : elementsToInvert) {
            toInvert.add(mySmartPointerManager.createSmartPsiElementPointer(element));
        }

        UsageInfo[] renameUsages = myRenameProcessor != null ? myRenameProcessor.findUsages() : UsageInfo.EMPTY_ARRAY;

        //merge rename and invert usages
        Map<PsiElement, UsageInfo> expressionsToUsages = new HashMap<>();
        List<UsageInfo> result = new ArrayList<>();
        for (UsageInfo renameUsage : renameUsages) {
            expressionsToUsages.put(renameUsage.getElement(), renameUsage);
            result.add(renameUsage);
        }

        for (SmartPsiElementPointer<PsiElement> pointer : toInvert) {
            PsiElement expression = pointer.getElement();
            if (!expressionsToUsages.containsKey(expression)) {
                UsageInfo usageInfo = new UsageInfo(expression);
                expressionsToUsages.put(expression, usageInfo);
                result.add(usageInfo); //fake UsageInfo
                myToInvert.put(usageInfo, pointer);
            }
            else {
                myToInvert.put(expressionsToUsages.get(expression), pointer);
            }
        }

        return result.toArray(UsageInfo.EMPTY_ARRAY);
    }

    @Override
    protected void refreshElements(PsiElement[] elements) {
        myElement = elements[0];
    }

    private static UsageInfo[] extractUsagesForElement(PsiElement element, UsageInfo[] usages) {
        List<UsageInfo> extractedUsages = new ArrayList<>(usages.length);
        for (UsageInfo usage : usages) {
            if (usage instanceof MoveRenameUsageInfo usageInfo && element.equals(usageInfo.getReferencedElement())) {
                extractedUsages.add(usageInfo);
            }
        }
        return extractedUsages.toArray(UsageInfo.EMPTY_ARRAY);
    }

    @Override
    @RequiredWriteAction
    protected void performRefactoring(UsageInfo[] usages) {
        if (myRenameProcessor != null) {
            for (PsiElement element : myRenameProcessor.getElements()) {
                try {
                    RenameUtil.doRename(element, myRenameProcessor.getNewName(element), extractUsagesForElement(element, usages), myProject, null);
                }
                catch (IncorrectOperationException e) {
                    runAfterRefactoring(() -> RenameUtil.showErrorMessage(e, element, myProject));
                    return;
                }
            }
        }

        for (UsageInfo usage : usages) {
            SmartPsiElementPointer<PsiElement> pointerToInvert = myToInvert.get(usage);
            if (pointerToInvert != null) {
                PsiElement element = pointerToInvert.getElement();
                LOG.assertTrue(element != null);
                InvertBooleanDelegate delegate = InvertBooleanDelegate.findInvertBooleanDelegate(element);
                try {
                    (delegate != null ? delegate : myDelegate).replaceWithNegatedExpression(element);
                }
                catch (IncorrectOperationException e) {
                    LOG.error(e);
                }
            }
        }

        myDelegate.invertElementInitializer(myElement);
    }

    @Override
    protected LocalizeValue getCommandName() {
        return InvertBooleanHandler.getRefactoringName();
    }
}
