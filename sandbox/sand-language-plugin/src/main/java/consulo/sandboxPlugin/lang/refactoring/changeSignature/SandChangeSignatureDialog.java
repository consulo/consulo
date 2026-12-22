/*
 * Copyright 2013-2026 consulo.io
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
package consulo.sandboxPlugin.lang.refactoring.changeSignature;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.refactoring.BaseRefactoringProcessor;
import consulo.language.editor.refactoring.changeSignature.CallerChooserBase;
import consulo.language.editor.refactoring.changeSignature.ChangeSignatureDialogBase;
import consulo.language.editor.refactoring.changeSignature.FormParameterRowEditor;
import consulo.language.editor.refactoring.changeSignature.MethodNodeBase;
import consulo.language.editor.refactoring.changeSignature.ParameterRowEditor;
import consulo.language.editor.refactoring.ui.ComboBoxVisibilityPanel;
import consulo.language.editor.ui.VisibilityPanelBase;
import consulo.language.file.LanguageFileType;
import consulo.language.psi.PsiCodeFragment;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.SandFileType;
import consulo.sandboxPlugin.lang.psi.SandClass;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.Set;
import java.util.function.Consumer;

/**
 * @author VISTALL
 * @since 2026-12-22
 */
public class SandChangeSignatureDialog
    extends ChangeSignatureDialogBase<SandParameterInfo, SandClass, String, SandMethodDescriptor, SandParameterItem> {

    public SandChangeSignatureDialog(Project project, SandMethodDescriptor method) {
        super(project, method, true, method.getMethod());
    }

    @Override
    protected LanguageFileType getFileType() {
        return SandFileType.INSTANCE;
    }

    @Override
    protected SandParameterItem createItem(@Nullable SandParameterInfo parameter) {
        SandParameterInfo info = parameter != null ? parameter : new SandParameterInfo(-1, "", "", "");
        return new SandParameterItem(
            info,
            SandCodeFragment.create(myProject, info.getTypeText()),
            SandCodeFragment.create(myProject, info.getDefaultValue())
        );
    }

    @Override
    @RequiredUIAccess
    protected ParameterRowEditor createRowEditor(SandParameterItem item) {
        FormParameterRowEditor editor = new FormParameterRowEditor(myProject);
        editor.addCodeFragment(LocalizeValue.localizeTODO("Type"), item.typeCodeFragment, getFileType());
        editor.addText(LocalizeValue.localizeTODO("Name"), item.parameter.getName(), getFileType(), item.parameter::setName);
        editor.addCommitter(() -> item.parameter.setTypeText(getFragmentText(item.typeCodeFragment)));

        if (item.parameter.getOldIndex() < 0) {
            editor.nextRow();
            editor.addCodeFragment(LocalizeValue.localizeTODO("Default value"), item.defaultValueCodeFragment, getFileType());
            editor.addCommitter(() -> item.parameter.setDefaultValue(getFragmentText(item.defaultValueCodeFragment)));
            editor.addCheckBox(
                LocalizeValue.localizeTODO("Use any var"),
                item.parameter.isUseAnySingleVariable(),
                item.parameter::setUseAnySingleVariable
            );
        }
        return editor;
    }

    @Override
    protected boolean isEmptyRow(SandParameterItem item) {
        return item.parameter.getName().isEmpty() && item.parameter.getTypeText().isEmpty();
    }

    @Override
    protected boolean isPropagateParametersSupported() {
        return true;
    }

    @Override
    protected BaseRefactoringProcessor createRefactoringProcessor() {
        return new SandChangeSignatureProcessor(
            myProject,
            (SandClass) myMethod.getMethod(),
            getMethodName(),
            getFragmentText(myReturnTypeCodeFragment),
            getParameters(),
            myMethodsToPropagateParameters
        );
    }

    @Override
    protected PsiCodeFragment createReturnTypeCodeFragment() {
        return SandCodeFragment.create(myProject, myMethod.getBaseName());
    }

    @Override
    protected @Nullable CallerChooserBase<SandClass> createCallerChooser(
        LocalizeValue title,
        @Nullable MethodNodeBase<SandClass> previousRoot,
        Consumer<Set<SandClass>> callback
    ) {
        return new SandCallerChooser((SandClass) myMethod.getMethod(), myProject, title, previousRoot, callback);
    }

    @Override
    @RequiredUIAccess
    protected @Nullable LocalizeValue validateAndCommitData() {
        if (getMethodName().isEmpty()) {
            return LocalizeValue.localizeTODO("Class name is empty");
        }
        for (SandParameterItem item : getItems()) {
            item.parameter.setTypeText(getFragmentText(item.typeCodeFragment));
            if (item.parameter.getName().isEmpty()) {
                return LocalizeValue.localizeTODO("Parameter name is empty");
            }
        }
        return null;
    }

    @Override
    @RequiredReadAction
    protected String calculateSignature() {
        StringBuilder builder = new StringBuilder();
        String visibility = getVisibility();
        if (visibility != null) {
            builder.append("// ").append(visibility).append(isGenerateDelegate() ? ", delegate" : "").append("\n");
        }
        PsiCodeFragment returnType = myReturnTypeCodeFragment;
        String baseName = returnType == null ? "" : returnType.getText().trim();
        builder.append(SandChangeSignatureProcessor.buildText(getMethodName(), baseName, getParameters()));
        return builder.toString();
    }

    @Override
    @RequiredUIAccess
    protected VisibilityPanelBase<String> createVisibilityControl() {
        return new ComboBoxVisibilityPanel<>(SandMethodDescriptor.VISIBILITIES);
    }
}
