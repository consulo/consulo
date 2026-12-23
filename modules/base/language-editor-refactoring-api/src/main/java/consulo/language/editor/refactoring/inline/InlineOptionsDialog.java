/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.inline;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.progress.ProgressManager;
import consulo.disposer.Disposable;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiNameIdentifierOwner;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.search.PsiSearchHelper;
import consulo.language.psi.search.ReferencesSearch;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.application.util.query.Query;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.RadioUpDownListener;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Asks whether to inline every usage of an element, every usage keeping the declaration, or only the usage the
 * refactoring was invoked on. Subclasses add their own options in {@link #createCenterUIComponent()} and run the
 * refactoring from {@link #doAction()}.
 */
public abstract class InlineOptionsDialog extends RefactoringDialogDescriptor implements InlineOptions {
    private enum Choice {
        ALL,
        KEEP_THE_DECLARATION,
        THIS_ONLY
    }

    protected boolean myInvokedOnReference;
    protected final PsiElement myElement;

    private @Nullable RadioGroup<Choice> myChoiceGroup;
    private @Nullable RadioButton myRbInlineAll;
    private @Nullable RadioButton myKeepTheDeclaration;
    private @Nullable RadioButton myRbInlineThisOnly;

    protected InlineOptionsDialog(Project project, PsiElement element, LocalizeValue title) {
        super(project, title);
        myElement = element;
    }

    @Override
    public boolean isInlineThisOnly() {
        RadioGroup<Choice> group = myChoiceGroup;
        return group != null && group.getValue() == Choice.THIS_ONLY;
    }

    @Override
    public boolean isKeepTheDeclaration() {
        RadioGroup<Choice> group = myChoiceGroup;
        return group != null && group.getValue() == Choice.KEEP_THE_DECLARATION;
    }

    /**
     * Whether the user could choose between inlining all usages and this one only - only then is the choice worth
     * remembering as the default for the next time.
     */
    protected boolean isInlineChoiceEnabled() {
        RadioButton inlineAll = myRbInlineAll;
        RadioButton inlineThisOnly = myRbInlineThisOnly;
        return inlineAll != null && inlineThisOnly != null && inlineAll.isEnabled() && inlineThisOnly.isEnabled();
    }

    /**
     * Calls the listener with {@link #isInlineThisOnly()} whenever the choice changes.
     */
    @RequiredUIAccess
    protected void addInlineThisOnlyListener(Consumer<Boolean> listener) {
        RadioGroup<Choice> group = myChoiceGroup;
        if (group != null) {
            group.addValueListener(choice -> listener.accept(choice == Choice.THIS_ONLY));
        }
    }

    @Override
    @RequiredUIAccess
    protected final Component createContentComponent(Disposable uiDisposable) {
        return createCenterUIComponent();
    }

    @RequiredUIAccess
    protected VerticalLayout createCenterUIComponent() {
        VerticalLayout layout = VerticalLayout.create();
        LocalizeValue nameLabelText = getNameLabelText();
        if (nameLabelText.isNotEmpty()) {
            layout.add(Label.create(nameLabelText));
        }

        RadioGroup<Choice> group = RadioGroup.create();
        myChoiceGroup = group;
        boolean writable = allowInlineAll();

        RadioButton inlineAll = group.newButton(getInlineAllText(), Choice.ALL);
        myRbInlineAll = inlineAll;
        layout.add(inlineAll);

        LocalizeValue keepDeclarationText = getKeepTheDeclarationText();
        RadioButton keepTheDeclaration = null;
        if (keepDeclarationText.isNotEmpty() && writable) {
            keepTheDeclaration = group.newButton(keepDeclarationText, Choice.KEEP_THE_DECLARATION);
            myKeepTheDeclaration = keepTheDeclaration;
            layout.add(keepTheDeclaration);
        }

        RadioButton inlineThisOnly = group.newButton(getInlineThisText(), Choice.THIS_ONLY);
        myRbInlineThisOnly = inlineThisOnly;
        layout.add(inlineThisOnly);

        if (keepTheDeclaration != null) {
            RadioUpDownListener.registerListener(inlineAll, keepTheDeclaration, inlineThisOnly);
        }
        else {
            RadioUpDownListener.registerListener(inlineAll, inlineThisOnly);
        }

        inlineThisOnly.setEnabled(myInvokedOnReference);
        inlineAll.setEnabled(writable);

        Choice choice;
        boolean keepByDefault = isKeepTheDeclarationByDefault() && keepTheDeclaration != null;
        if (myInvokedOnReference) {
            if (canInlineThisOnly()) {
                inlineAll.setEnabled(false);
                if (keepTheDeclaration != null) {
                    keepTheDeclaration.setEnabled(false);
                }
                choice = Choice.THIS_ONLY;
            }
            else if (writable) {
                choice = isInlineThis() ? Choice.THIS_ONLY : keepByDefault ? Choice.KEEP_THE_DECLARATION : Choice.ALL;
            }
            else {
                choice = Choice.THIS_ONLY;
            }
        }
        else {
            choice = keepByDefault ? Choice.KEEP_THE_DECLARATION : Choice.ALL;
        }
        group.setValue(choice);
        group.addValueListener(value -> updateOkButtonState());
        return layout;
    }

    @Override
    protected boolean isPreviewEnabled() {
        return !isInlineThisOnly();
    }

    protected boolean allowInlineAll() {
        return myElement.isWritable();
    }

    /**
     * The element to inline, shown above the options - empty for none.
     */
    protected abstract LocalizeValue getNameLabelText();

    /**
     * @deprecated not shown
     */
    @Deprecated
    protected LocalizeValue getBorderTitle() {
        return LocalizeValue.empty();
    }

    protected abstract LocalizeValue getInlineAllText();

    /**
     * The option to inline all usages but keep the declaration - empty for none.
     */
    protected LocalizeValue getKeepTheDeclarationText() {
        return LocalizeValue.empty();
    }

    protected boolean isKeepTheDeclarationByDefault() {
        return false;
    }

    protected abstract LocalizeValue getInlineThisText();

    protected abstract boolean isInlineThis();

    protected boolean canInlineThisOnly() {
        return false;
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return isInlineThisOnly() ? myRbInlineThisOnly : myRbInlineAll;
    }

    protected boolean ignoreOccurrence(PsiReference reference) {
        return false;
    }

    @RequiredReadAction
    protected static int initOccurrencesNumber(PsiNameIdentifierOwner nameIdentifierOwner) {
        return getNumberOfOccurrences(nameIdentifierOwner, reference -> true);
    }

    /**
     * The usages of the element in the project which {@link #ignoreOccurrence(PsiReference)} keeps, or -1 when
     * there are too many to count.
     */
    @RequiredReadAction
    protected int getNumberOfOccurrences(PsiNameIdentifierOwner nameIdentifierOwner) {
        return getNumberOfOccurrences(nameIdentifierOwner, this::ignoreOccurrence);
    }

    @RequiredReadAction
    protected static int getNumberOfOccurrences(
        PsiNameIdentifierOwner nameIdentifierOwner,
        Predicate<? super PsiReference> ignoreOccurrence
    ) {
        return getNumberOfOccurrences(nameIdentifierOwner, ignoreOccurrence, scope -> ReferencesSearch.search(nameIdentifierOwner, scope));
    }

    @RequiredReadAction
    protected static int getNumberOfOccurrences(
        PsiNameIdentifierOwner nameIdentifierOwner,
        Predicate<? super PsiReference> ignoreOccurrence,
        Function<? super GlobalSearchScope, ? extends Query<PsiReference>> searcher
    ) {
        PsiSearchHelper searchHelper = PsiSearchHelper.getInstance(nameIdentifierOwner.getProject());
        GlobalSearchScope scope = GlobalSearchScope.projectScope(nameIdentifierOwner.getProject());
        String name = nameIdentifierOwner.getName();
        boolean isCheapToSearch = name != null
            && searchHelper.isCheapEnoughToSearch(name, scope, null, ProgressManager.getInstance().getProgressIndicator())
            != PsiSearchHelper.SearchCostResult.TOO_MANY_OCCURRENCES;
        return isCheapToSearch ? (int) searcher.apply(scope).findAll().stream().filter(ignoreOccurrence).count() : -1;
    }
}
