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
package consulo.language.editor.refactoring.move.fileOrDirectory;

import consulo.language.editor.refactoring.RefactoringSettings;
import consulo.language.editor.refactoring.internal.RefactoringInternalHelper;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.move.MoveCallback;
import consulo.language.editor.refactoring.move.MoveHandler;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.*;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

public class MoveFilesOrDirectoriesUtil {
    private static final Logger LOG = Logger.getInstance(MoveFilesOrDirectoriesUtil.class);

    private MoveFilesOrDirectoriesUtil() {
    }

    /**
     * Moves the specified directory to the specified parent directory. Does not process non-code usages!
     *
     * @param aDirectory    the directory to move.
     * @param destDirectory the directory to move {@code dir} into.
     * @throws IncorrectOperationException if the modification is not supported or not possible for some reason.
     */
    public static void doMoveDirectory(PsiDirectory aDirectory, PsiDirectory destDirectory) throws IncorrectOperationException {
        PsiManager manager = aDirectory.getManager();
        // do actual move
        checkMove(aDirectory, destDirectory);

        try {
            aDirectory.getVirtualFile().move(manager, destDirectory.getVirtualFile());
        }
        catch (IOException e) {
            throw new IncorrectOperationException(e);
        }
        DumbService.getInstance(manager.getProject()).completeJustSubmittedTasks();
    }

    /**
     * Moves the specified file to the specified directory. Does not process non-code usages!
     * File may be invalidated, need to be refreshed before use, like {@code newDirectory.findFile(file.getName())}
     *
     * @param file         the file to move.
     * @param newDirectory the directory to move the file into.
     * @throws IncorrectOperationException if the modification is not supported or not possible for some reason.
     */
    public static void doMoveFile(PsiFile file, PsiDirectory newDirectory) throws IncorrectOperationException {
        // the class is already there, this is true when multiple classes are defined in the same file
        if (!newDirectory.equals(file.getContainingDirectory())) {
            // do actual move
            checkMove(file, newDirectory);

            VirtualFile vFile = file.getVirtualFile();
            if (vFile == null) {
                throw new IncorrectOperationException("Non-physical file: " + file + " (" + file.getClass() + ")");
            }

            try {
                vFile.move(file.getManager(), newDirectory.getVirtualFile());
            }
            catch (IOException e) {
                throw new IncorrectOperationException(e);
            }
        }
    }

    /**
     * @param elements should contain PsiDirectories or PsiFiles only
     */
    @RequiredUIAccess
    public static void doMove(
        Project project,
        PsiElement[] elements,
        PsiElement[] targetElement,
        MoveCallback moveCallback
    ) {
        doMove(project, elements, targetElement, moveCallback, null);
    }

    /**
     * @param elements should contain PsiDirectories or PsiFiles only if adjustElements == null
     */
    @RequiredUIAccess
    public static void doMove(
        Project project,
        PsiElement[] elements,
        PsiElement[] targetElement,
        MoveCallback moveCallback,
        Function<PsiElement[], PsiElement[]> adjustElements
    ) {
        if (adjustElements == null) {
            for (PsiElement element : elements) {
                if (!(element instanceof PsiFile) && !(element instanceof PsiDirectory)) {
                    throw new IllegalArgumentException("unexpected element type: " + element);
                }
            }
        }

        resolveToDirectoryAsync(project, targetElement[0]).whenComplete((targetDirectory, error) -> {
            if (error != null) {
                LOG.error(error);
                return;
            }
            if (targetElement[0] != null && targetDirectory == null) {
                return;
            }
            showMoveDialog(project, elements, targetElement, moveCallback, adjustElements, targetDirectory);
        });
    }

    @RequiredUIAccess
    private static void showMoveDialog(
        Project project,
        PsiElement[] elements,
        PsiElement[] targetElement,
        MoveCallback moveCallback,
        @Nullable Function<PsiElement[], PsiElement[]> adjustElements,
        @Nullable PsiDirectory targetDirectory
    ) {
        PsiElement[] newElements = adjustElements != null ? adjustElements.apply(elements) : elements;

        PsiDirectory initialTargetDirectory = getInitialTargetDirectory(targetDirectory, elements);

        if (project.getApplication().isUnitTestMode()) {
            CommandProcessor.getInstance().newCommand()
                .project(project)
                .name(MoveHandler.REFACTORING_NAME)
                .run(() -> moveToDirectory(project, elements, newElements, initialTargetDirectory, targetElement, moveCallback, () -> {
                }));
            return;
        }

        new MoveFilesOrDirectoriesDialog(project, newElements, initialTargetDirectory) {
            @Override
            @RequiredUIAccess
            protected void performMove(PsiDirectory targetDirectory) {
                moveToDirectory(project, elements, newElements, targetDirectory, targetElement, moveCallback, this::closeOKAction);
            }
        }.showAsync().whenComplete((value, error) -> {
            if (error != null) {
                LOG.error(error);
            }
        });
    }

    @RequiredUIAccess
    private static void moveToDirectory(
        Project project,
        PsiElement[] elements,
        PsiElement[] newElements,
        @Nullable PsiDirectory targetDirectory,
        PsiElement[] targetElement,
        @Nullable MoveCallback moveCallback,
        Runnable doneCallback
    ) {
        if (targetDirectory == null) {
            LOG.error("It is null! The target directory, it is null!");
            return;
        }

        Collection<PsiElement> toCheck = new ArrayList<>(List.of((PsiElement) targetDirectory));
        for (PsiElement e : newElements) {
            toCheck.add(e instanceof PsiFileSystemItem && e.getParent() != null ? e.getParent() : e);
        }
        if (!CommonRefactoringUtil.checkReadOnlyStatus(project, toCheck, false)) {
            return;
        }

        targetElement[0] = targetDirectory;

        int[] choice = elements.length > 1 || elements[0] instanceof PsiDirectory ? new int[]{-1} : null;
        List<PsiElement> els = new ArrayList<>();
        Iterator<PsiElement> toMove = Arrays.asList(newElements).iterator();
        collectElementsToMove(project, toMove, targetDirectory, choice, els).whenComplete((collected, error) -> {
            if (error != null) {
                LOG.error(error);
                return;
            }
            if (!Boolean.TRUE.equals(collected)) {
                return;
            }
            if (els.isEmpty()) {
                doneCallback.run();
                return;
            }
            new MoveFilesOrDirectoriesProcessor(
                project,
                els.toArray(new PsiElement[els.size()]),
                targetDirectory,
                RefactoringSettings.getInstance().MOVE_SEARCH_FOR_REFERENCES_FOR_FILE,
                false,
                false,
                moveCallback,
                doneCallback
            ).run();
        });
    }

    /**
     * Collects the elements to move, asking about each file whose name is already taken in the target directory.
     *
     * @return {@code false} when an element cannot be moved there, after the error is shown
     */
    @RequiredUIAccess
    private static CompletableFuture<Boolean> collectElementsToMove(
        Project project,
        Iterator<PsiElement> elements,
        PsiDirectory targetDirectory,
        int @Nullable [] choice,
        List<PsiElement> collected
    ) {
        while (elements.hasNext()) {
            PsiElement psiElement = elements.next();
            CompletableFuture<Boolean> skip = psiElement instanceof PsiFile file
                ? CommonRefactoringUtil.checkFileExistAsync(
                    targetDirectory,
                    choice,
                    file,
                    file.getName(),
                    RefactoringLocalize.commandNameMove()
                )
                : CompletableFuture.completedFuture(Boolean.FALSE);
            if (!skip.isDone() || skip.isCompletedExceptionally()) {
                return skip.thenCompose(skipped -> {
                    if (!addElementToMove(project, psiElement, targetDirectory, skipped, collected)) {
                        return CompletableFuture.completedFuture(Boolean.FALSE);
                    }
                    return collectElementsToMove(project, elements, targetDirectory, choice, collected);
                });
            }
            if (!addElementToMove(project, psiElement, targetDirectory, skip.join(), collected)) {
                return CompletableFuture.completedFuture(Boolean.FALSE);
            }
        }
        return CompletableFuture.completedFuture(Boolean.TRUE);
    }

    @RequiredUIAccess
    private static boolean addElementToMove(
        Project project,
        PsiElement psiElement,
        PsiDirectory targetDirectory,
        boolean skipped,
        List<PsiElement> collected
    ) {
        if (skipped) {
            return true;
        }
        try {
            checkMove(psiElement, targetDirectory);
        }
        catch (IncorrectOperationException e) {
            CommonRefactoringUtil.showErrorMessage(
                RefactoringLocalize.errorTitle(),
                LocalizeValue.of(e),
                "refactoring.moveFile",
                project
            );
            return false;
        }
        collected.add(psiElement);
        return true;
    }

    /**
     * The directory an element stands for - the user picks one when the element is a package spanning several directories.
     *
     * @return the directory, or {@code null} when there is none or the user cancelled the choice
     */
    @RequiredUIAccess
    public static CompletableFuture<@Nullable PsiDirectory> resolveToDirectoryAsync(Project project, @Nullable PsiElement element) {
        if (element instanceof PsiDirectoryContainer directoryContainer) {
            PsiDirectory[] directories = directoryContainer.getDirectories();
            return switch (directories.length) {
                case 0 -> CompletableFuture.completedFuture(null);
                case 1 -> CompletableFuture.completedFuture(directories[0]);
                default -> RefactoringInternalHelper.getInstance()
                    .chooseDirectoryAsync(directories, directories[0], project, new HashMap<>());
            };
        }
        else {
            return CompletableFuture.completedFuture((PsiDirectory) element);
        }
    }

    private static @Nullable PsiDirectory getCommonDirectory(PsiElement[] movedElements) {
        PsiDirectory commonDirectory = null;

        for (PsiElement movedElement : movedElements) {
            PsiDirectory containingDirectory;
            if (movedElement instanceof PsiDirectory movedDirectory) {
                containingDirectory = movedDirectory.getParentDirectory();
            }
            else {
                PsiFile containingFile = movedElement.getContainingFile();
                containingDirectory = containingFile == null ? null : containingFile.getContainingDirectory();
            }

            if (containingDirectory != null) {
                if (commonDirectory == null) {
                    commonDirectory = containingDirectory;
                }
                else if (commonDirectory != containingDirectory) {
                    return null;
                }
            }
        }
        return commonDirectory;
    }

    public static @Nullable PsiDirectory getInitialTargetDirectory(PsiDirectory initialTargetElement, PsiElement[] movedElements) {
        if (initialTargetElement == null && movedElements != null) {
            PsiDirectory commonDirectory = getCommonDirectory(movedElements);
            return commonDirectory != null ? commonDirectory : getContainerDirectory(movedElements[0]);
        }
        return initialTargetElement;
    }

    private static @Nullable PsiDirectory getContainerDirectory(PsiElement psiElement) {
        if (psiElement instanceof PsiDirectory directory) {
            return directory;
        }
        else if (psiElement != null) {
            return psiElement.getContainingFile().getContainingDirectory();
        }
        else {
            return null;
        }
    }

    /**
     * Checks if it is possible to move the specified PSI element under the specified container,
     * and throws an exception if the move is not possible. Does not actually modify anything.
     *
     * @param element      the element to check the move possibility.
     * @param newContainer the target container element to move into.
     * @throws IncorrectOperationException if the modification is not supported or not possible for some reason.
     */
    public static void checkMove(PsiElement element, PsiElement newContainer) throws IncorrectOperationException {
        if (element instanceof PsiDirectoryContainer directoryContainer) {
            PsiDirectory[] dirs = directoryContainer.getDirectories();
            if (dirs.length == 0) {
                throw new IncorrectOperationException();
            }
            else if (dirs.length > 1) {
                throw new IncorrectOperationException(
                    "Moving of packages represented by more than one physical directory is not supported."
                );
            }
            checkMove(dirs[0], newContainer);
            return;
        }

        //element.checkDelete(); //move != delete + add
        newContainer.checkAdd(element);
        checkIfMoveIntoSelf(element, newContainer);
    }

    public static void checkIfMoveIntoSelf(PsiElement element, PsiElement newContainer) throws IncorrectOperationException {
        PsiElement container = newContainer;
        while (container != null) {
            if (container == element) {
                if (element instanceof PsiDirectory) {
                    if (element == newContainer) {
                        throw new IncorrectOperationException("Cannot place directory into itself.");
                    }
                    else {
                        throw new IncorrectOperationException("Cannot place directory into its subdirectory.");
                    }
                }
                else {
                    throw new IncorrectOperationException();
                }
            }
            container = container.getParent();
        }
    }
}
