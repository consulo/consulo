/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
import consulo.annotation.component.ExtensionImpl;
import consulo.language.editor.refactoring.internal.RefactoringInternalHelper;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.move.fileOrDirectory.MoveFilesOrDirectoriesUtil;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.editor.refactoring.util.PlatformPackageUtil;
import consulo.language.editor.util.EditorHelper;
import consulo.language.psi.*;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.NewFileModuleResolver;
import consulo.module.content.ProjectRootManager;
import consulo.module.content.layer.ModifiableRootModel;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.ui.MessageBoxes;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ArrayUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.encoding.EncodingRegistry;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

@ExtensionImpl(id = "copyFilesOrDirectories")
public class CopyFilesOrDirectoriesHandler extends CopyHandlerDelegateBase {
    private static Logger LOG = Logger.getInstance(CopyFilesOrDirectoriesHandler.class);

    @Override
    @RequiredReadAction
    public boolean canCopy(PsiElement[] elements, boolean fromUpdate) {
        Set<String> names = new HashSet<>();
        for (PsiElement element : elements) {
            if (!(element instanceof PsiDirectory || element instanceof PsiFile)) {
                return false;
            }
            if (!element.isValid()) {
                return false;
            }
            if (element instanceof PsiCompiledFile) {
                return false;
            }

            String name = ((PsiFileSystemItem) element).getName();
            if (names.contains(name)) {
                return false;
            }
            names.add(name);
        }

        PsiElement[] filteredElements = PsiTreeUtil.filterAncestors(elements);
        return filteredElements.length == elements.length;
    }

    @Override
    @RequiredUIAccess
    public void doCopy(PsiElement[] elements, PsiDirectory defaultTargetDirectory) {
        PsiDirectory targetDirectory = defaultTargetDirectory != null ? defaultTargetDirectory : getCommonParentDirectory(elements);
        Project project = targetDirectory != null ? targetDirectory.getProject() : elements[0].getProject();
        if (targetDirectory == null) {
            copyAsFiles(elements, tryNotNullizeDirectory(project, null), project);
            return;
        }

        resolveDirectoryAsync(targetDirectory).whenComplete((resolved, error) -> {
            if (error != null) {
                LOG.error(error);
                return;
            }
            if (resolved != null) {
                copyAsFiles(elements, tryNotNullizeDirectory(project, resolved), project);
            }
        });
    }

    @RequiredReadAction
    private static @Nullable PsiDirectory tryNotNullizeDirectory(Project project, @Nullable PsiDirectory defaultTargetDirectory) {
        if (defaultTargetDirectory == null) {
            VirtualFile root = ArrayUtil.getFirstElement(ProjectRootManager.getInstance(project).getContentRoots());
            if (root == null) {
                root = project.getBaseDir();
            }
            if (root == null) {
                root = VirtualFileUtil.getUserHomeDir();
            }
            defaultTargetDirectory = root != null ? PsiManager.getInstance(project).findDirectory(root) : null;

            if (defaultTargetDirectory == null) {
                LOG.warn("No directory found for project: " + project.getName() + ", root: " + root);
            }
        }
        return defaultTargetDirectory;
    }

    @RequiredUIAccess
    public static void copyAsFiles(PsiElement[] elements, @Nullable PsiDirectory defaultTargetDirectory, Project project) {
        doCopyAsFiles(elements, defaultTargetDirectory, project);
    }

    @RequiredUIAccess
    private static void doCopyAsFiles(PsiElement[] elements, @Nullable PsiDirectory defaultTargetDirectory, Project project) {
        VirtualFile[] files = Arrays.stream(elements)
            .map(el -> ((PsiFileSystemItem) el).getVirtualFile()).toArray(VirtualFile[]::new);
        if (project.getApplication().isUnitTestMode()) {
            copyTo(project, files, null, defaultTargetDirectory, true);
            return;
        }

        CopyFilesOrDirectoriesDialog dialog = new CopyFilesOrDirectoriesDialog(elements, defaultTargetDirectory, project, false);
        dialog.showAsync().whenComplete((copy, error) -> {
            if (Boolean.TRUE.equals(copy)) {
                String newName = elements.length == 1 ? dialog.getNewName() : null;
                copyTo(project, files, newName, dialog.getTargetDirectory(), dialog.openInEditor());
            }
        });
    }

    @RequiredUIAccess
    private static void copyTo(
        Project project,
        VirtualFile[] files,
        @Nullable String newName,
        @Nullable PsiDirectory targetDirectory,
        boolean openInEditor
    ) {
        if (targetDirectory != null) {
            PsiManager manager = PsiManager.getInstance(project);
            try {
                for (VirtualFile file : files) {
                    if (file.isDirectory()) {
                        PsiFileSystemItem psiElement = manager.findDirectory(file);
                        MoveFilesOrDirectoriesUtil.checkIfMoveIntoSelf(psiElement, targetDirectory);
                    }
                }
            }
            catch (IncorrectOperationException e) {
                CommonRefactoringUtil.showErrorHint(
                    project,
                    null,
                    LocalizeValue.of(e),
                    CommonLocalize.titleError(),
                    null
                );
                return;
            }

            // the commands after an answered question join this one, so the copy stays one undo step
            Object commandGroup = new Object();
            CommandProcessor.getInstance().newCommand()
                .project(project)
                .name(RefactoringLocalize.copyHandlerCopyFilesDirectories())
                .groupId(commandGroup)
                .run(() -> copyImpl(files, newName, targetDirectory, false, openInEditor, commandGroup));
        }
    }

    @Override
    @RequiredUIAccess
    public void doClone(PsiElement element) {
        doCloneFile(element);
    }

    @RequiredUIAccess
    public static void doCloneFile(PsiElement element) {
        PsiDirectory targetDirectory;
        if (element instanceof PsiDirectory directory) {
            targetDirectory = directory.getParentDirectory();
        }
        else {
            targetDirectory = PlatformPackageUtil.getDirectory(element);
        }
        targetDirectory = tryNotNullizeDirectory(element.getProject(), targetDirectory);
        if (targetDirectory == null) {
            return;
        }

        PsiElement[] elements = {element};
        VirtualFile file = ((PsiFileSystemItem) element).getVirtualFile();
        PsiDirectory cloneDirectory = targetDirectory;
        CopyFilesOrDirectoriesDialog dialog = new CopyFilesOrDirectoriesDialog(elements, null, element.getProject(), true);
        dialog.showAsync().whenComplete((copy, error) -> {
            if (Boolean.TRUE.equals(copy)) {
                copyImpl(new VirtualFile[]{file}, dialog.getNewName(), cloneDirectory, true, true, new Object());
            }
        });
    }

    private static @Nullable PsiDirectory getCommonParentDirectory(PsiElement[] elements) {
        PsiDirectory result = null;

        for (PsiElement element : elements) {
            PsiDirectory directory;

            if (element instanceof PsiDirectory psiDirectory) {
                directory = psiDirectory.getParentDirectory();
            }
            else if (element instanceof PsiFile) {
                directory = PlatformPackageUtil.getDirectory(element);
            }
            else {
                throw new IllegalArgumentException("unexpected element " + element);
            }

            if (directory == null) {
                continue;
            }

            if (result == null) {
                result = directory;
            }
            else {
                if (PsiTreeUtil.isAncestor(directory, result, true)) {
                    result = directory;
                }
            }
        }

        return result;
    }

    /**
     * @param newName can be not null only if elements.length == 1
     */
    @RequiredUIAccess
    private static void copyImpl(
        VirtualFile[] files,
        @Nullable String newName,
        PsiDirectory targetDirectory,
        boolean doClone,
        boolean openInEditor,
        Object commandGroup
    ) {
        if (doClone && files.length != 1) {
            throw new IllegalArgumentException("invalid number of elements to clone:" + files.length);
        }

        if (newName != null && files.length != 1) {
            throw new IllegalArgumentException("no new name should be set; number of elements is: " + files.length);
        }

        Project project = targetDirectory.getProject();
        if (!CommonRefactoringUtil.checkReadOnlyStatus(project, Collections.singleton(targetDirectory), false)) {
            return;
        }

        LocalizeValue title = doClone
            ? RefactoringLocalize.copyHandlerCloneFilesDirectories()
            : RefactoringLocalize.copyHandlerCopyFilesDirectories();
        int[] choice = files.length > 1 || files[0].isDirectory() ? new int[]{-1} : null;
        PsiManager manager = PsiManager.getInstance(project);
        copyFilesAsync(manager, Arrays.asList(files).iterator(), newName, targetDirectory, choice, title.get(), null, commandGroup)
            .whenComplete((firstFile, error) -> {
                if (error != null) {
                    Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                    if (cause instanceof IncorrectOperationException || cause instanceof IOException) {
                        MessageBoxes.okError(LocalizeValue.ofNullable(cause.getMessage()))
                            .title(RefactoringLocalize.errorTitle())
                            .showAsync(project);
                    }
                    else {
                        LOG.error(cause);
                    }
                    return;
                }

                if (firstFile != null && openInEditor) {
                    CopyHandler.updateSelectionInActiveProjectView(firstFile, project, doClone);
                    if (!(firstFile instanceof PsiBinaryFile)) {
                        EditorHelper.openInEditorAsync(firstFile).whenCompleteAsync((editor, openError) -> {
                            if (openError == null && editor != null && !editor.isDisposed() && !project.isDisposed()) {
                                ToolWindowManager.getInstance(project).activateEditorComponent();
                            }
                        }, project.getUIAccess());
                    }
                }
            });
    }

    /**
     * Copies the files one after another, asking about each one whose name is already taken in the target directory.
     *
     * @param newName can be not null only if there is only one file
     * @return the first copied PsiFile, recursively; null if no PsiFiles copied
     */
    @RequiredUIAccess
    private static CompletableFuture<@Nullable PsiFile> copyFilesAsync(
        PsiManager manager,
        Iterator<VirtualFile> files,
        @Nullable String newName,
        PsiDirectory targetDirectory,
        int @Nullable [] choice,
        @Nullable String title,
        @Nullable PsiFile firstFile,
        @Nullable Object commandGroup
    ) {
        PsiFile first = firstFile;
        while (files.hasNext()) {
            VirtualFile file = files.next();
            PsiFileSystemItem psiElement = file.isDirectory() ? manager.findDirectory(file) : manager.findFile(file);
            if (psiElement == null) {
                LOG.info("invalid file: " + file.getExtension());
                continue;
            }
            CompletableFuture<@Nullable PsiFile> copied =
                copyToDirectoryAsync(psiElement, newName, targetDirectory, choice, title, commandGroup);
            if (!copied.isDone() || copied.isCompletedExceptionally()) {
                PsiFile copiedBefore = first;
                return copied.thenCompose(f -> copyFilesAsync(
                    manager,
                    files,
                    newName,
                    targetDirectory,
                    choice,
                    title,
                    copiedBefore != null ? copiedBefore : f,
                    commandGroup
                ));
            }
            PsiFile f = copied.join();
            if (first == null) {
                first = f;
            }
        }
        return CompletableFuture.completedFuture(first);
    }

    /**
     * @param elementToCopy PsiFile or PsiDirectory
     * @param newName       can be not null only if elements.length == 1
     * @return first copied PsiFile (recursively); null if no PsiFiles copied
     */
    @RequiredUIAccess
    public static CompletableFuture<@Nullable PsiFile> copyToDirectoryAsync(
        PsiFileSystemItem elementToCopy,
        @Nullable String newName,
        PsiDirectory targetDirectory
    ) {
        return copyToDirectoryAsync(elementToCopy, newName, targetDirectory, null, null);
    }

    /**
     * Copies a file or a directory, asking about each file whose name is already taken in the target directory. The
     * future fails with an {@link IncorrectOperationException} when a file cannot be copied.
     *
     * @param elementToCopy PsiFile or PsiDirectory
     * @param newName       can be not null only if elements.length == 1
     * @param choice        the answer for all the files to come, kept between the calls; {@code null} when there is one file
     * @return first copied PsiFile (recursively); null if no PsiFiles copied
     */
    @RequiredUIAccess
    public static CompletableFuture<@Nullable PsiFile> copyToDirectoryAsync(
        PsiFileSystemItem elementToCopy,
        @Nullable String newName,
        PsiDirectory targetDirectory,
        int @Nullable [] choice,
        @Nullable String title
    ) {
        return copyToDirectoryAsync(elementToCopy, newName, targetDirectory, choice, title, null);
    }

    @RequiredUIAccess
    private static CompletableFuture<@Nullable PsiFile> copyToDirectoryAsync(
        PsiFileSystemItem elementToCopy,
        @Nullable String newName,
        PsiDirectory targetDirectory,
        int @Nullable [] choice,
        @Nullable String title,
        @Nullable Object commandGroup
    ) {
        if (elementToCopy instanceof PsiFile file) {
            String name = newName == null ? file.getName() : newName;
            return CommonRefactoringUtil.checkFileExistAsync(
                    targetDirectory,
                    choice,
                    file,
                    name,
                    RefactoringLocalize.commandNameCopy(),
                    commandGroup
                )
                .thenApply(skip -> skip ? null : copyFile(file, name, targetDirectory, title, commandGroup));
        }
        else if (elementToCopy instanceof PsiDirectory directory) {
            if (directory.equals(targetDirectory)) {
                return CompletableFuture.completedFuture(null);
            }
            String name = newName == null ? directory.getName() : newName;
            PsiDirectory subdirectory;
            try {
                PsiDirectory existing = targetDirectory.findSubdirectory(name);
                if (existing == null) {
                    subdirectory = CommandProcessor.getInstance().<PsiDirectory>newCommand()
                        .groupId(commandGroup != null ? commandGroup : new Object())
                        .project(targetDirectory.getProject())
                        .name(LocalizeValue.ofNullable(title))
                        .inWriteAction()
                        .compute(() -> targetDirectory.createSubdirectory(name));
                }
                else {
                    subdirectory = existing;
                }
                EncodingRegistry.doActionAndRestoreEncoding(directory.getVirtualFile(), subdirectory::getVirtualFile);
            }
            catch (IncorrectOperationException e) {
                return CompletableFuture.failedFuture(e);
            }

            PsiManager manager = PsiManager.getInstance(directory.getProject());
            Iterator<VirtualFile> children = directory.getVirtualFile().getRequiredChildren().iterator();
            // each child keeps its own name
            return copyFilesAsync(manager, children, null, subdirectory, choice, title, null, commandGroup);
        }
        else {
            throw new IllegalArgumentException("unexpected elementToCopy: " + elementToCopy);
        }
    }

    @RequiredUIAccess
    private static PsiFile copyFile(
        PsiFile file,
        String name,
        PsiDirectory targetDirectory,
        @Nullable String title,
        @Nullable Object commandGroup
    ) {
        return CommandProcessor.getInstance().<PsiFile>newCommand()
            .groupId(commandGroup != null ? commandGroup : new Object())
            .project(targetDirectory.getProject())
            .name(LocalizeValue.ofNullable(title))
            .inWriteAction()
            .compute(() -> {
                PsiFile returnFile = targetDirectory.copyFileFrom(name, file);

                Module module = NewFileModuleResolver.resolveModule(
                    targetDirectory.getProject(),
                    targetDirectory.getVirtualFile(),
                    file.getFileType()
                );
                if (module != null) {
                    ModuleRootManager manager = ModuleRootManager.getInstance(module);
                    ModifiableRootModel modifiableModel = manager.getModifiableModel();
                    modifiableModel.addContentEntry(returnFile.getVirtualFile());
                    modifiableModel.commit();
                }
                return returnFile;
            });
    }

    /**
     * The directory to copy into: the user picks one when the target is a package spanning several directories and the
     * paste asked for the chooser.
     *
     * @return the directory, or {@code null} when the user cancelled the choice
     */
    @RequiredUIAccess
    public static CompletableFuture<@Nullable PsiDirectory> resolveDirectoryAsync(PsiDirectory defaultTargetDirectory) {
        Project project = defaultTargetDirectory.getProject();
        Boolean showDirsChooser =
            defaultTargetDirectory.getCopyableUserData(RefactoringInternalHelper.COPY_PASTE_DELEGATE_SHOW_CHOOSER_KEY);
        if (showDirsChooser != null && showDirsChooser) {
            PsiDirectoryContainer directoryContainer =
                PsiPackageHelper.getInstance(project).getDirectoryContainer(defaultTargetDirectory);
            if (directoryContainer == null) {
                return CompletableFuture.completedFuture(defaultTargetDirectory);
            }
            return MoveFilesOrDirectoriesUtil.resolveToDirectoryAsync(project, directoryContainer);
        }
        return CompletableFuture.completedFuture(defaultTargetDirectory);
    }
}
