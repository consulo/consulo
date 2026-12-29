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

import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.language.editor.refactoring.changeSignature.ParameterInfo;
import consulo.language.editor.refactoring.extractMethod.AbstractVariableData;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.refactoring.ui.UnifiedAbstractParameterTablePanel;
import consulo.language.psi.PsiNamedElement;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.TextBox;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.VerticalLayout;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Asks which parameters of a method to wrap into a parameter object, and which class that is.
 */
public abstract class AbstractIntroduceParameterObjectDialog<M extends PsiNamedElement, P extends ParameterInfo, C extends IntroduceParameterObjectClassDescriptor<M, P>, V extends AbstractVariableData>
    extends RefactoringDialogDescriptor {
    protected final M mySourceMethod;
    protected @Nullable UnifiedAbstractParameterTablePanel<V> myParameterTablePanel;
    private @Nullable CheckBox myDelegateCheckBox;

    public AbstractIntroduceParameterObjectDialog(M method) {
        super(method.getProject(), RefactoringLocalize.refactoringIntroduceParameterObjectTitle());
        mySourceMethod = method;
    }

    protected abstract String getSourceMethodPresentation();

    @RequiredUIAccess
    protected abstract Component createParameterClassComponent(Disposable uiDisposable);

    protected abstract UnifiedAbstractParameterTablePanel<V> createParametersPanel();

    protected abstract C createClassDescriptor();

    protected boolean isDelegateCheckboxVisible() {
        return true;
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(640, 800);
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        TextBox sourceMethodBox = TextBox.create(getSourceMethodPresentation());
        sourceMethodBox.setEditable(false);
        CheckBox delegateCheckBox = CheckBox.create(RefactoringLocalize.checkboxIntroduceParameterObjectKeepMethodAsDelegate());
        delegateCheckBox.setVisible(isDelegateCheckboxVisible());
        myDelegateCheckBox = delegateCheckBox;

        VerticalLayout method = VerticalLayout.create();
        method.add(sourceMethodBox);
        method.add(delegateCheckBox);

        VerticalLayout top = VerticalLayout.create();
        top.add(LabeledLayout.create(RefactoringLocalize.refactoringIntroduceParameterObjectMethodToExtractParametersFromLabel(), method));
        top.add(LabeledLayout.create(RefactoringLocalize.borderTitleIntroduceParameterClass(), createParameterClassComponent(uiDisposable)));

        UnifiedAbstractParameterTablePanel<V> parameterTablePanel = createParametersPanel();
        myParameterTablePanel = parameterTablePanel;

        DockLayout root = DockLayout.create();
        root.top(top);
        root.center(LabeledLayout.create(
            RefactoringLocalize.borderTitleIntroduceParametersToExtract(),
            parameterTablePanel.createComponent(),
            LabeledLayoutStyle.NO_INDENT
        ));
        return root;
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        IntroduceParameterObjectDelegate<M, P, C> delegate =
            Objects.requireNonNull(IntroduceParameterObjectDelegate.findDelegate(mySourceMethod), () -> String.valueOf(mySourceMethod));
        List<P> allMethodParameters = delegate.getAllMethodParameters(mySourceMethod);
        invokeRefactoring(new IntroduceParameterObjectProcessor<>(
            mySourceMethod,
            createClassDescriptor(),
            allMethodParameters,
            keepMethodAsDelegate()
        ));
    }

    @Override
    protected void canRun() throws ConfigurationException {
        if (!hasParametersToExtract()) {
            throw new ConfigurationException(RefactoringLocalize.dialogMessageNothingFoundToExtract());
        }
    }

    protected boolean keepMethodAsDelegate() {
        CheckBox checkBox = myDelegateCheckBox;
        return checkBox != null && checkBox.getValueOrError();
    }

    public boolean hasParametersToExtract() {
        UnifiedAbstractParameterTablePanel<V> panel = myParameterTablePanel;
        if (panel == null) {
            return true;
        }
        for (AbstractVariableData info : panel.getVariableData()) {
            if (info.passAsParameter) {
                return true;
            }
        }
        return false;
    }
}
