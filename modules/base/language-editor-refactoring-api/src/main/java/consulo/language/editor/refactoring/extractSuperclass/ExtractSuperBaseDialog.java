/*
 * Copyright 2000-2010 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.extractSuperclass;

import consulo.disposer.Disposable;
import consulo.language.editor.refactoring.BaseRefactoringProcessor;
import consulo.language.editor.refactoring.classMember.MemberInfoBase;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.editor.ui.util.DocCommentPanel;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.TextBox;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.RecentsManager;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.undoRedo.CommandProcessor;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Extracts a super class or an interface from a class - or renames the class and gives the new super its name.
 * Subclasses provide the package field and the members to extract.
 */
public abstract class ExtractSuperBaseDialog<ClassType extends PsiElement, MemberInfoType extends MemberInfoBase>
    extends RefactoringDialogDescriptor {
    private final LocalizeValue myRefactoringName;
    protected final ClassType mySourceClass;
    protected PsiDirectory myTargetDirectory;
    protected final List<MemberInfoType> myMemberInfos;

    private boolean myExtractSuperclass = true;
    private @Nullable TextBox myExtractedSuperNameField;
    private @Nullable Label myClassNameLabel;
    protected @Nullable Label myPackageNameLabel;
    protected @Nullable Component myPackageNameField;
    protected @Nullable DocCommentPanel myDocCommentPanel;

    /**
     * The field holding the package of the extracted super - see {@link #getTargetPackageName()}.
     */
    @RequiredUIAccess
    protected abstract Component createPackageNameField(Disposable uiDisposable);

    @RequiredUIAccess
    protected @Nullable Component createDestinationRootPanel() {
        return null;
    }

    /**
     * The members to extract, and whatever else goes below the names.
     */
    @RequiredUIAccess
    protected abstract Component createMembersComponent();

    protected abstract String getSourceClassName();

    protected abstract LocalizeValue getDocCommentPanelName();

    protected abstract LocalizeValue getExtractedSuperNameNotSpecifiedMessage();

    protected abstract BaseRefactoringProcessor createProcessor();

    protected abstract int getDocCommentPolicySetting();

    protected abstract void setDocCommentPolicySetting(int policy);

    @Override
    public abstract @Nullable String getHelpId();

    protected abstract @Nullable String validateName(String name);

    protected abstract LocalizeValue getTopLabelText();

    protected abstract LocalizeValue getClassNameLabelText();

    protected abstract LocalizeValue getPackageNameLabelText();

    protected abstract String getEntityName();

    protected abstract void preparePackage() throws OperationFailedException;

    protected abstract String getDestinationPackageRecentKey();

    public ExtractSuperBaseDialog(Project project, ClassType sourceClass, List<MemberInfoType> members, LocalizeValue refactoringName) {
        super(project, refactoringName);
        myRefactoringName = refactoringName;

        mySourceClass = sourceClass;
        myMemberInfos = members;
        myTargetDirectory = mySourceClass.getContainingFile().getContainingDirectory();
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(750, 650);
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        DocCommentPanel docCommentPanel = new DocCommentPanel(getDocCommentPanelName());
        docCommentPanel.setPolicy(getDocCommentPolicySetting());
        myDocCommentPanel = docCommentPanel;

        VerticalLayout north = VerticalLayout.create();

        north.add(Label.create(getTopLabelText()));
        TextBox sourceClassField = TextBox.create(getSourceClassName());
        sourceClassField.setEditable(false);
        north.add(sourceClassField);

        north.add(createActionComponent());

        Label classNameLabel = Label.create();
        myClassNameLabel = classNameLabel;
        north.add(classNameLabel);
        TextBox extractedSuperNameField = createExtractedSuperNameField();
        myExtractedSuperNameField = extractedSuperNameField;
        north.add(extractedSuperNameField);

        Label packageNameLabel = Label.create();
        myPackageNameLabel = packageNameLabel;
        north.add(packageNameLabel);
        Component packageNameField = createPackageNameField(uiDisposable);
        myPackageNameField = packageNameField;
        north.add(packageNameField);
        Component destinationRootPanel = createDestinationRootPanel();
        if (destinationRootPanel != null) {
            north.add(destinationRootPanel);
        }

        DockLayout root = DockLayout.create();
        root.top(north);
        root.center(createMembersComponent());
        updateDialog();
        return root;
    }

    @RequiredUIAccess
    protected TextBox createExtractedSuperNameField() {
        return TextBox.create();
    }

    @RequiredUIAccess
    protected Component createActionComponent() {
        HorizontalLayout box = HorizontalLayout.create();
        String s = StringUtil.decapitalize(getEntityName());
        RadioGroup<Boolean> group = RadioGroup.create();
        RadioButton extractSuperclass = group.newButton(RefactoringLocalize.extractsuperExtract(s), Boolean.TRUE);
        RadioButton extractSubclass = group.newButton(RefactoringLocalize.extractsuperRenameOriginalClass(s), Boolean.FALSE);
        box.add(extractSuperclass);
        box.add(extractSubclass);
        customizeRadiobuttons(box, group);
        group.setValue(Boolean.TRUE);
        group.addValueListener(value -> {
            myExtractSuperclass = !Boolean.FALSE.equals(value);
            updateDialog();
        });
        return box;
    }

    @RequiredUIAccess
    protected void customizeRadiobuttons(HorizontalLayout box, RadioGroup<Boolean> group) {
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myExtractedSuperNameField;
    }

    @RequiredUIAccess
    protected void updateDialog() {
        Label classNameLabel = myClassNameLabel;
        if (classNameLabel != null) {
            classNameLabel.setText(getClassNameLabelText());
        }
        Label packageNameLabel = myPackageNameLabel;
        if (packageNameLabel != null) {
            packageNameLabel.setText(getPackageNameLabelText());
        }
        updateOkButtonState();
    }

    @Override
    protected boolean isPreviewEnabled() {
        return !isExtractSuperclass();
    }

    public String getExtractedSuperName() {
        TextBox field = myExtractedSuperNameField;
        return field == null ? "" : field.getValueOrError().trim();
    }

    protected abstract String getTargetPackageName();

    public PsiDirectory getTargetDirectory() {
        return myTargetDirectory;
    }

    @RequiredUIAccess
    public int getDocCommentPolicy() {
        DocCommentPanel panel = myDocCommentPanel;
        return panel == null ? getDocCommentPolicySetting() : panel.getPolicy();
    }

    public boolean isExtractSuperclass() {
        return myExtractSuperclass;
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        String[] errorString = new String[]{null};
        String extractedSuperName = getExtractedSuperName();
        String packageName = getTargetPackageName();
        RecentsManager.getInstance(myProject).registerRecentEntry(getDestinationPackageRecentKey(), packageName);

        if (extractedSuperName.isEmpty()) {
            errorString[0] = getExtractedSuperNameNotSpecifiedMessage().get();
            focusExtractedSuperName();
        }
        else {
            String nameError = validateName(extractedSuperName);
            if (nameError != null) {
                errorString[0] = nameError;
                focusExtractedSuperName();
            }
            else {
                CommandProcessor.getInstance().newCommand()
                    .project(myProject)
                    .name(RefactoringLocalize.createDirectory())
                    .run(() -> {
                        try {
                            preparePackage();
                        }
                        catch (IncorrectOperationException | OperationFailedException e) {
                            errorString[0] = e.getMessage();
                        }
                    });
            }
        }
        if (errorString[0] != null) {
            if (!errorString[0].isEmpty()) {
                CommonRefactoringUtil.showErrorMessage(myRefactoringName, LocalizeValue.of(errorString[0]), getHelpId(), myProject);
            }
            return;
        }

        checkConflicts().whenComplete((proceed, error) -> {
            if (error == null && Boolean.TRUE.equals(proceed)) {
                executeRefactoring();
                setDocCommentPolicySetting(getDocCommentPolicy());
                closeOKAction();
            }
        });
    }

    @RequiredUIAccess
    private void focusExtractedSuperName() {
        TextBox field = myExtractedSuperNameField;
        if (field != null) {
            field.focus();
        }
    }

    @RequiredUIAccess
    protected void executeRefactoring() {
        if (!isExtractSuperclass()) {
            invokeRefactoring(createProcessor());
        }
    }

    /**
     * @return whether to go on with the refactoring
     */
    @RequiredUIAccess
    protected CompletableFuture<Boolean> checkConflicts() {
        return CompletableFuture.completedFuture(Boolean.TRUE);
    }

    protected static class OperationFailedException extends Exception {
        public OperationFailedException(String message) {
            super(message);
        }
    }

    public Collection<MemberInfoType> getSelectedMemberInfos() {
        List<MemberInfoType> result = new ArrayList<>(myMemberInfos.size());
        for (MemberInfoType info : myMemberInfos) {
            if (info.isChecked()) {
                result.add(info);
            }
        }
        return result;
    }
}
