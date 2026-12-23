/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.move.fileOrDirectory;

import consulo.application.ApplicationPropertiesComponent;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.language.editor.refactoring.RefactoringSettings;
import consulo.language.editor.refactoring.copy.CopyFilesOrDirectoriesDialog;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.editor.refactoring.util.DirectoryUtil;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.TextAttribute;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.RecentsManager;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.undoRedo.CommandProcessor;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.List;
import java.util.function.Supplier;

/**
 * Asks for the directory to move files or directories to, creating it when missing, and hands it to
 * {@link #performMove(PsiDirectory)} - which closes the dialog with {@link #closeOKAction()} once the move is done.
 */
public abstract class MoveFilesOrDirectoriesDialog extends RefactoringDialogDescriptor {
    private static final String RECENT_KEYS = "MoveFile.RECENT_KEYS";
    private static final String MOVE_FILES_OPEN_IN_EDITOR = "MoveFile.OpenInEditor";

    private final PsiElement[] myElements;
    private final @Nullable PsiDirectory myInitialTargetDirectory;
    private final boolean myDumb;

    private @Nullable TextBox myTargetDirectoryBox;
    private @Nullable CheckBox myCbSearchForReferences;
    private @Nullable CheckBox myOpenInEditorCb;

    public MoveFilesOrDirectoriesDialog(Project project, PsiElement[] psiElements, @Nullable PsiDirectory initialTargetDirectory) {
        this(project, RefactoringLocalize.moveTitle(), psiElements, initialTargetDirectory);
    }

    public MoveFilesOrDirectoriesDialog(
        Project project,
        LocalizeValue title,
        PsiElement[] psiElements,
        @Nullable PsiDirectory initialTargetDirectory
    ) {
        super(project, title);
        myElements = psiElements;
        myInitialTargetDirectory = initialTargetDirectory;
        myDumb = DumbService.isDumb(project);
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        VerticalLayout layout = VerticalLayout.create();

        Label nameLabel = Label.create(getNameLabelText());
        layout.add(nameLabel);

        FileChooserTextBoxBuilder targetBuilder = FileChooserTextBoxBuilder.create(myProject);
        targetBuilder.uiDisposable(uiDisposable);
        targetBuilder.dialogTitle(RefactoringLocalize.selectTargetDirectory());
        targetBuilder.dialogDescription(RefactoringLocalize.theFileWillBeMovedToThisDirectory());
        targetBuilder.fileChooserDescriptor(FileChooserDescriptorFactory.createSingleFolderDescriptor());
        List<String> recentEntries = RecentsManager.getInstance(myProject).getRecentEntries(RECENT_KEYS);
        if (recentEntries != null) {
            targetBuilder.history(recentEntries);
        }
        FileChooserTextBoxBuilder.Controller targetController = targetBuilder.build();
        TextBox targetDirectoryBox = targetController.getComponent();
        myTargetDirectoryBox = targetDirectoryBox;

        String initialTargetPath = myInitialTargetDirectory == null ? "" : myInitialTargetDirectory.getVirtualFile().getPresentableUrl();
        targetDirectoryBox.setValue(initialTargetPath);
        int lastDirectoryIdx = initialTargetPath.lastIndexOf(File.separator);
        int textLength = initialTargetPath.length();
        if (lastDirectoryIdx > 0 && lastDirectoryIdx + 1 < textLength) {
            targetDirectoryBox.select(lastDirectoryIdx + 1, textLength);
        }
        targetDirectoryBox.addValueListener(event -> validateButtons());

        FormBuilder form = FormBuilder.create();
        form.addLabeled(RefactoringLocalize.moveFilesToDirectoryLabel(), targetDirectoryBox);
        layout.add(form.build());

        String shortcutText =
            KeymapUtil.getFirstKeyboardShortcutText(ActionManager.getInstance().getAction(IdeActions.ACTION_CODE_COMPLETION));
        Label tooltip = Label.create(RefactoringLocalize.pathCompletionShortcut(shortcutText));
        tooltip.setForegroundColor(TextAttribute.GRAYED.getForegroundColor());
        layout.add(tooltip);

        CheckBox searchForReferences = CheckBox.create(RefactoringLocalize.searchForReferences());
        searchForReferences.setValue(!myDumb && RefactoringSettings.getInstance().MOVE_SEARCH_FOR_REFERENCES_FOR_FILE);
        searchForReferences.setEnabled(!myDumb);
        searchForReferences.setFocusable(false);
        myCbSearchForReferences = searchForReferences;
        layout.add(searchForReferences);

        CheckBox openInEditor = CheckBox.create(LocalizeValue.localizeTODO("Open moved files in editor"));
        openInEditor.setValue(isOpenInEditor());
        openInEditor.setFocusable(false);
        myOpenInEditorCb = openInEditor;
        layout.add(openInEditor);
        return layout;
    }

    private LocalizeValue getNameLabelText() {
        if (myElements.length == 1) {
            return myElements[0] instanceof PsiFile file
                ? RefactoringLocalize.moveFile0(CopyFilesOrDirectoriesDialog.shortenPath(file.getVirtualFile()))
                : RefactoringLocalize.moveDirectory0(CopyFilesOrDirectoriesDialog.shortenPath(((PsiDirectory) myElements[0]).getVirtualFile()));
        }
        boolean isFile = true;
        boolean isDirectory = true;
        for (PsiElement psiElement : myElements) {
            isFile &= psiElement instanceof PsiFile;
            isDirectory &= psiElement instanceof PsiDirectory;
        }
        return isFile
            ? RefactoringLocalize.moveSpecifiedFiles()
            : isDirectory
            ? RefactoringLocalize.moveSpecifiedDirectories()
            : RefactoringLocalize.moveSpecifiedElements();
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myTargetDirectoryBox;
    }

    @Override
    public @Nullable String getHelpId() {
        return "refactoring.moveFile";
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "refactoring.MoveFilesOrDirectoriesDialog";
    }

    public static boolean isOpenInEditor() {
        return ApplicationPropertiesComponent.getInstance().getBoolean(MOVE_FILES_OPEN_IN_EDITOR, false);
    }

    @Override
    protected boolean hasPreviewButton() {
        return false;
    }

    @Override
    protected void canRun() throws ConfigurationException {
        TextBox targetDirectoryBox = myTargetDirectoryBox;
        if (targetDirectoryBox == null || targetDirectoryBox.getValueOrError().isEmpty()) {
            throw new ConfigurationException(LocalizeValue.empty());
        }
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        TextBox targetDirectoryBox = myTargetDirectoryBox;
        if (targetDirectoryBox == null) {
            return;
        }
        String directoryName = targetDirectoryBox.getValueOrError();
        RecentsManager.getInstance(myProject).registerRecentEntry(RECENT_KEYS, directoryName);
        CheckBox searchForReferences = myCbSearchForReferences;
        if (!myDumb && searchForReferences != null) {
            RefactoringSettings.getInstance().MOVE_SEARCH_FOR_REFERENCES_FOR_FILE = searchForReferences.getValueOrError();
        }
        CheckBox openInEditor = myOpenInEditorCb;
        if (openInEditor != null) {
            ApplicationPropertiesComponent.getInstance().setValue(MOVE_FILES_OPEN_IN_EDITOR, openInEditor.getValueOrError(), false);
        }

        CommandProcessor.getInstance().newCommand()
            .project(myProject)
            .name(RefactoringLocalize.moveTitle())
            .run(() -> {
                String path = directoryName.replace(File.separatorChar, '/');
                PsiDirectory targetDirectory = myProject.getApplication().runWriteAction((Supplier<@Nullable PsiDirectory>) () -> {
                    try {
                        return DirectoryUtil.mkdirs(PsiManager.getInstance(myProject), path);
                    }
                    catch (IncorrectOperationException e) {
                        return null;
                    }
                });
                if (targetDirectory == null) {
                    CommonRefactoringUtil.showErrorMessage(getTitle(), RefactoringLocalize.cannotCreateDirectory(), getHelpId(), myProject);
                }
                else {
                    performMove(targetDirectory);
                }
            });
    }

    /**
     * Moves the elements to the chosen directory, which exists by now. Call {@link #closeOKAction()} once done, or
     * {@link #setErrorText(LocalizeValue)} to keep the dialog open.
     */
    @RequiredUIAccess
    protected abstract void performMove(PsiDirectory targetDirectory);
}
