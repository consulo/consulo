/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.copy;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ApplicationPropertiesComponent;
import consulo.disposer.Disposable;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.util.DirectoryUtil;
import consulo.language.psi.PsiBinaryFile;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.TextAttribute;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.RecentsManager;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.undoRedo.CommandProcessor;
import consulo.util.io.PathUtil;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Asks for the new name of a single copied file or directory and for the directory to copy to - or only for the
 * name, when cloning in place. The target directory is created on OK.
 */
public class CopyFilesOrDirectoriesDialog extends DialogDescriptor {
    public static final int MAX_PATH_LENGTH = 70;

    private static final String COPY_OPEN_IN_EDITOR = "Copy.OpenInEditor";
    private static final String RECENT_KEYS = "CopyFile.RECENT_KEYS";

    public static String shortenPath(VirtualFile file) {
        return StringUtil.shortenPathWithEllipsis(file.getPresentableUrl(), MAX_PATH_LENGTH);
    }

    public static boolean isOpenInEditor() {
        return ApplicationPropertiesComponent.getInstance().getBoolean(COPY_OPEN_IN_EDITOR, true);
    }

    public static void saveOpenInEditorState(boolean selected) {
        ApplicationPropertiesComponent.getInstance().setValue(COPY_OPEN_IN_EDITOR, String.valueOf(selected));
    }

    private final Project myProject;
    private final boolean myShowDirectoryField;
    private final boolean myShowNewNameField;
    private final LocalizeValue myInformationText;
    private final String myInitialNewName;
    private final boolean myFileCopy;
    private final boolean myAllBinary;
    private final String myInitialTargetPath;

    private @Nullable TextBox myNewNameBox;
    private @Nullable TextBox myTargetDirectoryBox;
    private @Nullable CheckBox myOpenFilesInEditor;

    private @Nullable PsiDirectory myTargetDirectory;
    private @Nullable String myNewName;
    private boolean myOpenInEditor;

    @RequiredReadAction
    public CopyFilesOrDirectoriesDialog(
        PsiElement[] elements,
        @Nullable PsiDirectory defaultTargetDirectory,
        Project project,
        boolean doClone
    ) {
        super(doClone ? RefactoringLocalize.copyFilesCloneTitle() : RefactoringLocalize.copyFilesCopyTitle());
        myProject = project;
        myShowDirectoryField = !doClone;
        myShowNewNameField = elements.length == 1;

        if (doClone && elements.length != 1) {
            throw new IllegalArgumentException("wrong number of elements to clone: " + elements.length);
        }

        boolean fileCopy = false;
        String initialNewName = "";
        if (elements.length == 1) {
            if (elements[0] instanceof PsiFile file) {
                String url = shortenPath(file.getVirtualFile());
                myInformationText = doClone ? RefactoringLocalize.copyFilesCloneFile0(url) : RefactoringLocalize.copyFilesCopyFile0(url);
                initialNewName = file.getName();
                fileCopy = true;
            }
            else {
                PsiDirectory directory = (PsiDirectory) elements[0];
                String url = shortenPath(directory.getVirtualFile());
                myInformationText = doClone
                    ? RefactoringLocalize.copyFilesCloneDirectory0(url)
                    : RefactoringLocalize.copyFilesCopyDirectory0(url);
                initialNewName = directory.getName();
            }
        }
        else {
            myInformationText = getMultipleElementCopyText(elements);
        }
        myFileCopy = fileCopy;
        myInitialNewName = initialNewName;

        boolean allBinary = true;
        for (PsiElement element : elements) {
            if (!(element.getContainingFile() instanceof PsiBinaryFile)) {
                allBinary = false;
                break;
            }
        }
        myAllBinary = allBinary;
        myInitialTargetPath = defaultTargetDirectory == null ? "" : defaultTargetDirectory.getVirtualFile().getPresentableUrl();
    }

    private static LocalizeValue getMultipleElementCopyText(PsiElement[] elements) {
        boolean allFiles = true;
        boolean allDirectories = true;
        for (PsiElement element : elements) {
            if (element instanceof PsiDirectory) {
                allFiles = false;
            }
            else {
                allDirectories = false;
            }
        }
        if (allFiles) {
            return RefactoringLocalize.copyFilesCopySpecifiedFilesLabel();
        }
        if (allDirectories) {
            return RefactoringLocalize.copyFilesCopySpecifiedDirectoriesLabel();
        }
        return RefactoringLocalize.copyFilesCopySpecifiedMixedLabel();
    }

    /**
     * @return whether the user chose to copy - read the choice with {@link #getNewName()}, {@link #getTargetDirectory()}
     * and {@link #openInEditor()}
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> showAsync() {
        return myProject.getApplication()
            .getInstance(DialogService.class)
            .build(myProject, this)
            .showAsync()
            .handle((value, error) -> error == null && value != null);
    }

    @Override
    @RequiredUIAccess
    public Component createCenterComponent(Disposable uiDisposable) {
        VerticalLayout layout = VerticalLayout.create();
        layout.add(Label.create(myInformationText));

        FormBuilder form = FormBuilder.create();
        if (myShowNewNameField) {
            TextBox newNameBox = TextBox.create(myInitialNewName);
            int dotIdx = myInitialNewName.lastIndexOf('.');
            if (myFileCopy && dotIdx > -1) {
                newNameBox.select(0, dotIdx);
            }
            newNameBox.addValueListener(event -> updateOkButtonState());
            myNewNameBox = newNameBox;
            form.addLabeled(RefactoringLocalize.copyFilesNewNameLabel(), newNameBox);
        }

        if (myShowDirectoryField) {
            FileChooserTextBoxBuilder targetBuilder = FileChooserTextBoxBuilder.create(myProject);
            targetBuilder.uiDisposable(uiDisposable);
            targetBuilder.dialogTitle(RefactoringLocalize.selectTargetDirectory());
            targetBuilder.dialogDescription(RefactoringLocalize.theFileWillBeCopiedToThisDirectory());
            targetBuilder.fileChooserDescriptor(FileChooserDescriptorFactory.createSingleFolderDescriptor());
            List<String> recentEntries = RecentsManager.getInstance(myProject).getRecentEntries(RECENT_KEYS);
            if (recentEntries != null) {
                targetBuilder.history(recentEntries);
            }
            TextBox targetDirectoryBox = targetBuilder.build().getComponent();
            targetDirectoryBox.setValue(myInitialTargetPath);
            targetDirectoryBox.addValueListener(event -> updateOkButtonState());
            myTargetDirectoryBox = targetDirectoryBox;
            form.addLabeled(RefactoringLocalize.copyFilesToDirectoryLabel(), targetDirectoryBox);
        }
        layout.add(form.build());

        if (myShowDirectoryField) {
            String shortcutText =
                KeymapUtil.getFirstKeyboardShortcutText(ActionManager.getInstance().getAction(IdeActions.ACTION_CODE_COMPLETION));
            Label tooltip = Label.create(RefactoringLocalize.pathCompletionShortcut(shortcutText));
            tooltip.setForegroundColor(TextAttribute.GRAYED.getForegroundColor());
            layout.add(tooltip);
        }

        if (!myAllBinary) {
            CheckBox openFilesInEditor = CheckBox.create(LocalizeValue.localizeTODO("&Open copy in editor"), isOpenInEditor());
            myOpenFilesInEditor = openFilesInEditor;
            layout.add(openFilesInEditor);
        }
        return layout;
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myShowNewNameField ? myNewNameBox : myTargetDirectoryBox;
    }

    @Override
    public @Nullable String getHelpId() {
        return "refactoring.copyClass";
    }

    public @Nullable PsiDirectory getTargetDirectory() {
        return myTargetDirectory;
    }

    public @Nullable String getNewName() {
        return myNewName;
    }

    public boolean openInEditor() {
        return myOpenInEditor;
    }

    private @Nullable String readNewName() {
        TextBox newNameBox = myNewNameBox;
        return newNameBox != null ? newNameBox.getValueOrError().trim() : null;
    }

    @Override
    public boolean doUpdateOkButtonState() {
        TextBox targetDirectoryBox = myTargetDirectoryBox;
        if (myShowDirectoryField && (targetDirectoryBox == null || targetDirectoryBox.getValueOrError().isEmpty())) {
            return false;
        }
        if (myShowNewNameField) {
            String newName = readNewName();
            return newName != null && !newName.isEmpty() && (!myFileCopy || PathUtil.isValidFileName(newName));
        }
        return true;
    }

    @Override
    @RequiredUIAccess
    public boolean canHandle(AnAction action, @Nullable DialogValue value) {
        if (!(action instanceof DialogOkAction)) {
            return true;
        }

        String newName = readNewName();
        if (myShowNewNameField) {
            if (newName == null || newName.isEmpty()) {
                showError(RefactoringLocalize.noNewNameSpecified());
                return false;
            }
            if (myFileCopy && !PathUtil.isValidFileName(newName)) {
                showError(LocalizeValue.localizeTODO("Name is not a valid file name"));
                return false;
            }
        }

        CheckBox openFilesInEditor = myOpenFilesInEditor;
        boolean openInEditor = openFilesInEditor == null ? isOpenInEditor() : openFilesInEditor.getValueOrError();
        saveOpenInEditorState(openInEditor);

        if (myShowDirectoryField) {
            TextBox targetDirectoryBox = myTargetDirectoryBox;
            String targetDirectoryName = targetDirectoryBox == null ? "" : targetDirectoryBox.getValueOrError();
            if (targetDirectoryName.isEmpty()) {
                showError(RefactoringLocalize.noTargetDirectorySpecified());
                return false;
            }

            RecentsManager.getInstance(myProject).registerRecentEntry(RECENT_KEYS, targetDirectoryName);

            PsiDirectory[] targetDirectory = new PsiDirectory[1];
            CommandProcessor.getInstance().newCommand()
                .project(myProject)
                .name(RefactoringLocalize.createDirectory())
                .inWriteAction()
                .run(() -> {
                    try {
                        targetDirectory[0] =
                            DirectoryUtil.mkdirs(PsiManager.getInstance(myProject), targetDirectoryName.replace(File.separatorChar, '/'));
                    }
                    catch (IncorrectOperationException ignored) {
                    }
                });

            if (targetDirectory[0] == null) {
                showError(RefactoringLocalize.cannotCreateDirectory());
                return false;
            }
            myTargetDirectory = targetDirectory[0];
        }

        myNewName = newName;
        myOpenInEditor = openInEditor;
        return true;
    }

    @RequiredUIAccess
    private void showError(LocalizeValue message) {
        MessageBoxes.okError(message).title(RefactoringLocalize.errorTitle()).showAsync(myProject);
    }
}
