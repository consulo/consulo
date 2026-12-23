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

import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.VerticalLayout;
import org.jspecify.annotations.Nullable;

/**
 * An {@link InlineOptionsDialog} which also searches comments, strings and text occurrences when inlining all
 * usages. Subclasses call {@code super.doAction()} to remember the choice.
 */
public abstract class InlineOptionsWithSearchSettingsDialog extends InlineOptionsDialog {
    private @Nullable CheckBox myCbSearchInComments;
    private @Nullable CheckBox myCbSearchTextOccurrences;

    protected InlineOptionsWithSearchSettingsDialog(Project project, PsiElement element, LocalizeValue title) {
        super(project, element, title);
    }

    protected abstract boolean isSearchInCommentsAndStrings();

    protected abstract void saveSearchInCommentsAndStrings(boolean searchInComments);

    protected abstract boolean isSearchForTextOccurrences();

    protected abstract void saveSearchInTextOccurrences(boolean searchInTextOccurrences);

    @Override
    @RequiredUIAccess
    protected void doAction() {
        CheckBox searchInComments = myCbSearchInComments;
        if (searchInComments != null && searchInComments.isEnabled()) {
            saveSearchInCommentsAndStrings(searchInComments.getValueOrError());
        }
        CheckBox searchTextOccurrences = myCbSearchTextOccurrences;
        if (searchTextOccurrences != null && searchTextOccurrences.isEnabled()) {
            saveSearchInTextOccurrences(searchTextOccurrences.getValueOrError());
        }
    }

    @RequiredUIAccess
    public void setEnabledSearchSettings(boolean enabled) {
        CheckBox searchInComments = myCbSearchInComments;
        CheckBox searchTextOccurrences = myCbSearchTextOccurrences;
        if (searchInComments == null || searchTextOccurrences == null) {
            return;
        }
        searchInComments.setEnabled(enabled);
        searchTextOccurrences.setEnabled(enabled);
        searchInComments.setValue(enabled && isSearchInCommentsAndStrings());
        searchTextOccurrences.setValue(enabled && isSearchForTextOccurrences());
    }

    @Override
    @RequiredUIAccess
    protected VerticalLayout createCenterUIComponent() {
        VerticalLayout layout = super.createCenterUIComponent();

        myCbSearchInComments = CheckBox.create(RefactoringLocalize.searchInCommentsAndStrings(), isSearchInCommentsAndStrings());
        myCbSearchTextOccurrences = CheckBox.create(RefactoringLocalize.searchForTextOccurrences(), isSearchForTextOccurrences());

        addInlineThisOnlyListener(thisOnly -> setEnabledSearchSettings(!thisOnly));
        setEnabledSearchSettings(!isInlineThisOnly());

        layout.add(HorizontalLayout.create().add(myCbSearchInComments).add(myCbSearchTextOccurrences));
        return layout;
    }
}
