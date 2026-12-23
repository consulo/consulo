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
package consulo.language.editor.refactoring.extractMethod;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.progress.Task;
import consulo.codeEditor.Editor;
import consulo.component.ProcessCanceledException;
import consulo.document.util.TextRange;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.util.DuplicatesReplacer;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.MessageBoxes;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.Pair;
import consulo.util.lang.function.ThrowingSupplier;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * @author Dennis.Ushakov
 */
public class ExtractMethodHelper {
    private static final Logger LOG = Logger.getInstance(ExtractMethodHelper.class);

    @RequiredUIAccess
    public static void processDuplicates(
        final PsiElement callElement,
        final PsiElement generatedMethod,
        final List<PsiElement> scope,
        final SimpleDuplicatesFinder finder,
        final Editor editor,
        final Consumer<Pair<SimpleMatch, PsiElement>> replacer
    ) {
        finder.setReplacement(callElement);
        if (Application.get().isUnitTestMode()) {
            replaceDuplicates(callElement, editor, replacer, finder.findDuplicates(scope, generatedMethod))
                .whenComplete(ExtractMethodHelper::logFailure);
            return;
        }
        final Project project = callElement.getProject();
        ProgressManager.getInstance().run(new Task.Backgroundable(project, RefactoringLocalize.searchingForDuplicates(), true) {
            @Override
            public void run(ProgressIndicator indicator) {
                if (myProject == null || myProject.isDisposed()) {
                    return;
                }
                List<SimpleMatch> duplicates = project.getApplication()
                    .runReadAction((Supplier<List<SimpleMatch>>) () -> finder.findDuplicates(scope, generatedMethod));

                project.getApplication().invokeLater(
                    () -> replaceDuplicates(callElement, editor, replacer, duplicates).whenComplete(ExtractMethodHelper::logFailure)
                );
            }
        });
    }

    private static void logFailure(@Nullable Object result, @Nullable Throwable error) {
        if (error != null) {
            LOG.error(error);
        }
    }

    /**
     * Finds duplicates of the code fragment specified in the finder in given scopes.
     * Note that in contrast to {@link #processDuplicates} the search is performed synchronously because normally you need the results in
     * order to complete the refactoring. If user cancels it, empty list will be returned.
     *
     * @param finder          finder object to seek for duplicates
     * @param searchScopes    scopes where to look them in
     * @param generatedMethod new method that should be excluded from the search
     * @return list of discovered duplicate code fragments or empty list if user interrupted the search
     * @see #replaceDuplicates(PsiElement, Editor, Consumer, List)
     */
    public static List<SimpleMatch> collectDuplicates(
        SimpleDuplicatesFinder finder,
        List<PsiElement> searchScopes,
        PsiElement generatedMethod
    ) {
        Project project = generatedMethod.getProject();
        try {
            //noinspection RedundantCast
            return ProgressManager.getInstance().runProcessWithProgressSynchronously(
                ThrowingSupplier.of(() -> {
                    ProgressManager.getInstance().getProgressIndicator().setIndeterminate(true);
                    return ReadAction.compute(() -> finder.findDuplicates(searchScopes, generatedMethod));
                }),
                RefactoringLocalize.searchingForDuplicates(),
                true,
                project
            );
        }
        catch (ProcessCanceledException e) {
            return Collections.emptyList();
        }
    }

    /**
     * Notifies user about found duplicates and then highlights each of them in the editor and asks user how to proceed.
     *
     * @param callElement generated expression or statement that contains invocation of the new method
     * @param editor      instance of editor where refactoring is performed
     * @param replacer    strategy of substituting each duplicate occurence with the replacement fragment
     * @param duplicates  discovered duplicates of extracted code fragment
     * @return completes when the user answered about every duplicate or stopped
     * @see #collectDuplicates(SimpleDuplicatesFinder, List, PsiElement)
     */
    @RequiredUIAccess
    public static CompletableFuture<?> replaceDuplicates(
        PsiElement callElement,
        Editor editor,
        Consumer<Pair<SimpleMatch, PsiElement>> replacer,
        List<SimpleMatch> duplicates
    ) {
        if (duplicates.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        Project project = callElement.getProject();
        if (project.getApplication().isUnitTestMode()) {
            return replaceEachDuplicate(project, callElement, editor, replacer, duplicates);
        }
        LocalizeValue message = RefactoringLocalize.zeroHasDetected1CodeFragmentsInThisFileThatCanBeReplacedWithACallToExtractedMethod(
            project.getApplication().getName(),
            duplicates.size()
        );
        UIAccess uiAccess = UIAccess.current();
        return MessageBoxes.yesNo()
            .asInfo()
            .title(RefactoringLocalize.refactoringExtractMethodDialogTitle())
            .text(message)
            .showAsync(project)
            .thenComposeAsync(replace -> {
                CompletableFuture<?> replacing = Boolean.TRUE.equals(replace)
                    ? replaceEachDuplicate(project, callElement, editor, replacer, duplicates)
                    : CompletableFuture.completedFuture(null);
                return replacing;
            }, uiAccess);
    }

    @RequiredUIAccess
    private static CompletableFuture<?> replaceEachDuplicate(
        Project project,
        PsiElement callElement,
        Editor editor,
        Consumer<Pair<SimpleMatch, PsiElement>> replacer,
        List<SimpleMatch> duplicates
    ) {
        return DuplicatesReplacer.replaceAsync(
            project,
            editor,
            duplicates,
            RefactoringLocalize.replaceFragment(),
            RefactoringLocalize.extractMethodReplaceDuplicateCommandName(),
            ExtractMethodHelper::getDuplicateRange,
            match -> replacer.accept(Pair.create(match, callElement))
        );
    }

    @RequiredReadAction
    private static @Nullable TextRange getDuplicateRange(SimpleMatch match) {
        PsiElement startElement = match.getStartElement();
        PsiElement endElement = match.getEndElement();
        if (!startElement.isValid() || !endElement.isValid()) {
            return null;
        }
        return new TextRange(startElement.getTextRange().getStartOffset(), endElement.getTextRange().getEndOffset());
    }
}
