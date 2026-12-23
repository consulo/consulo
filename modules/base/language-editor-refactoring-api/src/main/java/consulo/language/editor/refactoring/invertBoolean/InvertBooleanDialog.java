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

import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.language.editor.refactoring.NamesValidator;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.findUsage.DescriptiveNameUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiNamedElement;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.usage.UsageViewUtil;
import org.jspecify.annotations.Nullable;

/**
 * Asks for the name of the inverted method or variable.
 */
public final class InvertBooleanDialog extends RefactoringDialogDescriptor {
    private final PsiElement myElement;
    private @Nullable TextBox myNameBox;

    public InvertBooleanDialog(PsiElement element) {
        super(element.getProject(), InvertBooleanHandler.getRefactoringName());
        myElement = element;
    }

    @Override
    public String getHelpId() {
        return InvertBooleanHandler.INVERT_BOOLEAN_HELP_ID;
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        String typeString = UsageViewUtil.getType(myElement);

        String name = myElement instanceof PsiNamedElement named ? named.getName() : myElement.getText();
        TextBox nameBox = TextBox.create(name);
        nameBox.addValueListener(event -> validateButtons());
        myNameBox = nameBox;

        VerticalLayout layout = VerticalLayout.create();
        layout.add(Label.create(RefactoringLocalize.invert01(typeString, DescriptiveNameUtil.getDescriptiveName(myElement))));
        layout.add(FormBuilder.create().addLabeled(RefactoringLocalize.invertBooleanNameOfInvertedElement(typeString), nameBox).build());
        return layout;
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        TextBox nameBox = myNameBox;
        if (nameBox != null) {
            nameBox.selectAll();
        }
        return nameBox;
    }

    @Override
    protected void canRun() throws ConfigurationException {
        NamesValidator validator = NamesValidator.forLanguage(myElement.getLanguage());
        if (validator != null && !validator.isIdentifier(getNewName(), myProject)) {
            throw new ConfigurationException(RefactoringLocalize.pleaseEnterAValidNameForInvertedElement(UsageViewUtil.getType(myElement)));
        }
    }

    private String getNewName() {
        TextBox nameBox = myNameBox;
        String name = nameBox == null ? null : nameBox.getValue();
        return name == null ? "" : name.trim();
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        invokeRefactoring(new InvertBooleanProcessor(myElement, getNewName()));
    }
}
