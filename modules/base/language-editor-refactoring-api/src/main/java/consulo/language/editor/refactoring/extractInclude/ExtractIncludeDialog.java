/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.extractInclude;

import consulo.disposer.Disposable;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.editor.refactoring.util.DirectoryUtil;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.path.PsiFileSystemItemUtil;
import consulo.language.psi.PsiManager;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.MessageBoxes;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.util.FormBuilder;
import consulo.undoRedo.CommandProcessor;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.FileTypeRegistry;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.concurrent.CompletableFuture;

/**
 * Asks for the name and the directory of the file a fragment is extracted to. The directory is created on OK.
 */
public class ExtractIncludeDialog extends DialogDescriptor {
    private static final LocalizeValue REFACTORING_NAME = RefactoringLocalize.extractincludefileName();

    private final PsiDirectory myCurrentDirectory;
    protected final String myExtension;
    private boolean myTargetDirectoryVisible = true;

    private @Nullable TextBox myNameBox;
    private @Nullable TextBox myTargetDirectoryBox;
    private @Nullable PsiDirectory myTargetDirectory;

    public ExtractIncludeDialog(PsiDirectory currentDirectory, String extension) {
        super(REFACTORING_NAME);
        myCurrentDirectory = currentDirectory;
        myExtension = extension;
    }

    /**
     * @return whether the user chose a file - read it with {@link #getTargetDirectory()} and {@link #getTargetFileName()}
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> showAsync() {
        Project project = myCurrentDirectory.getProject();
        return project.getApplication()
            .getInstance(DialogService.class)
            .build(project, this)
            .showAsync()
            .handle((value, error) -> error == null && value != null);
    }

    public @Nullable PsiDirectory getTargetDirectory() {
        return myTargetDirectory;
    }

    public String getTargetFileName() {
        TextBox nameBox = myNameBox;
        String name = nameBox == null ? "" : nameBox.getValueOrError().trim();
        return name.contains(".") ? name : name + "." + myExtension;
    }

    @Override
    @RequiredUIAccess
    public Component createCenterComponent(Disposable uiDisposable) {
        TextBox nameBox = TextBox.create();
        nameBox.addValueListener(event -> updateOkButtonState());
        myNameBox = nameBox;

        FormBuilder form = FormBuilder.create();
        form.addLabeled(getNameLabel(), nameBox);

        if (myTargetDirectoryVisible) {
            FileChooserTextBoxBuilder targetBuilder = FileChooserTextBoxBuilder.create(myCurrentDirectory.getProject());
            targetBuilder.uiDisposable(uiDisposable);
            targetBuilder.dialogTitle(RefactoringLocalize.selectTargetDirectory());
            targetBuilder.dialogDescription(RefactoringLocalize.selectTargetDirectoryDescription());
            targetBuilder.fileChooserDescriptor(FileChooserDescriptorFactory.createSingleFolderDescriptor());
            TextBox targetDirectoryBox = targetBuilder.build().getComponent();
            targetDirectoryBox.setValue(myCurrentDirectory.getVirtualFile().getPresentableUrl());
            targetDirectoryBox.addValueListener(event -> updateOkButtonState());
            myTargetDirectoryBox = targetDirectoryBox;
            form.addLabeled(RefactoringLocalize.extractToDirectory(), targetDirectoryBox);
        }
        return form.build();
    }

    protected LocalizeValue getNameLabel() {
        return RefactoringLocalize.nameForExtractedIncludeFile(myExtension);
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myNameBox;
    }

    @Override
    public @Nullable String getHelpId() {
        return getHelpTopic();
    }

    protected String getHelpTopic() {
        return ExtractIncludeFileBase.HELP_ID;
    }

    private String getDirectoryName() {
        TextBox targetDirectoryBox = myTargetDirectoryBox;
        String directory = targetDirectoryBox != null
            ? targetDirectoryBox.getValueOrError()
            : myCurrentDirectory.getVirtualFile().getPresentableUrl();
        return directory.trim();
    }

    @Override
    public boolean doUpdateOkButtonState() {
        TextBox nameBox = myNameBox;
        String fileName = nameBox == null ? "" : nameBox.getValueOrError().trim();
        return !getDirectoryName().isEmpty()
            && !fileName.isEmpty() && fileName.indexOf(File.separatorChar) < 0
            && !StringUtil.containsAnyChar(fileName, "*?><\":;|") && fileName.indexOf('.') != 0;
    }

    private static boolean isFileExist(String directory, String fileName) {
        return LocalFileSystem.getInstance().findFileByIoFile(new File(directory, fileName)) != null;
    }

    @Override
    @RequiredUIAccess
    public boolean canHandle(AnAction action, @Nullable DialogValue value) {
        if (!(action instanceof DialogOkAction)) {
            return true;
        }

        Project project = myCurrentDirectory.getProject();
        String directoryName = getDirectoryName().replace(File.separatorChar, '/');
        String targetFileName = getTargetFileName();

        if (isFileExist(directoryName, targetFileName)) {
            MessageBoxes.okError(RefactoringLocalize.fileAlreadyExist(targetFileName))
                .title(RefactoringLocalize.fileAlreadyExistTitle())
                .showAsync(project);
            return false;
        }

        FileType type = FileTypeRegistry.getInstance().getKnownFileTypeOrAssociate(targetFileName);
        if (type == null) {
            return false;
        }

        CommandProcessor.getInstance().newCommand()
            .project(project)
            .name(RefactoringLocalize.createDirectory())
            .inWriteAction()
            .run(() -> {
                try {
                    PsiDirectory targetDirectory = DirectoryUtil.mkdirs(PsiManager.getInstance(project), directoryName);
                    targetDirectory.checkCreateFile(targetFileName);
                    String webPath = PsiFileSystemItemUtil.getRelativePath(myCurrentDirectory, targetDirectory);
                    myTargetDirectory = webPath == null ? null : targetDirectory;
                }
                catch (IncorrectOperationException e) {
                    CommonRefactoringUtil.showErrorMessage(REFACTORING_NAME, LocalizeValue.of(e), null, project);
                }
            });
        return myTargetDirectory != null;
    }

    protected void hideTargetDirectory() {
        myTargetDirectoryVisible = false;
    }
}
