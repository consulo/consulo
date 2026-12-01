// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.idea.codeInsight.completion;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.WriteAction;
import consulo.codeEditor.Caret;
import consulo.codeEditor.Editor;
import consulo.codeEditor.util.EditorModificationUtil;
import consulo.document.Document;
import consulo.document.DocumentWindow;
import consulo.document.FileDocumentManager;
import consulo.document.internal.DocumentEx;
import consulo.util.lang.ref.SoftReference;
import consulo.language.editor.completion.*;
import consulo.language.editor.impl.internal.completion.CompletionAssertions;
import consulo.language.editor.impl.internal.completion.CopyFileUpdateTask;
import consulo.language.editor.impl.internal.completion.OffsetTranslatorImpl;
import consulo.language.editor.impl.internal.completion.OffsetsInFile;
import consulo.language.editor.inject.EditorWindow;
import consulo.language.editor.util.PsiUtilBase;
import consulo.language.impl.psi.PsiFileImpl;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.internal.InjectedLanguageManagerInternal;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiFileEx;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.dataholder.Key;
import consulo.util.lang.Pair;
import consulo.util.lang.ref.Ref;
import consulo.virtualFileSystem.VirtualFile;

import java.util.Objects;

/**
 * @author yole
 */
public class CompletionInitializationUtil {
    private static final Logger LOG = Logger.getInstance(CompletionInitializationUtil.class);

    static CompletionInitializationContextImpl createCompletionInitializationContext(Project project,
                                                                                     Editor editor,
                                                                                     Caret caret,
                                                                                     int invocationCount,
                                                                                     CompletionType completionType) {
        return WriteAction.compute(() -> {
            EditorModificationUtil.fillVirtualSpaceUntilCaret(editor);
            PsiDocumentManager.getInstance(project).commitAllDocuments();
            CompletionAssertions.checkEditorValid(editor);

            PsiFile psiFile = PsiUtilBase.getPsiFileInEditor(caret, project);
            assert psiFile != null : "no PSI file: " + FileDocumentManager.getInstance().getFile(editor.getDocument());
            psiFile.putUserData(PsiFileEx.BATCH_REFERENCE_PROCESSING, Boolean.TRUE);
            CompletionAssertions.assertCommitSuccessful(editor, psiFile);

            return runContributorsBeforeCompletion(editor, psiFile, invocationCount, caret, completionType);
        });
    }

    private static CompletionInitializationContextImpl runContributorsBeforeCompletion(Editor editor, PsiFile psiFile, int invocationCount, Caret caret, CompletionType completionType) {
        final Ref<CompletionContributor> current = Ref.create(null);
        CompletionInitializationContextImpl context = new CompletionInitializationContextImpl(editor, caret, psiFile, completionType, invocationCount) {
            CompletionContributor dummyIdentifierChanger;

            @Override
            public void setDummyIdentifier(String dummyIdentifier) {
                super.setDummyIdentifier(dummyIdentifier);

                if (dummyIdentifierChanger != null) {
                    LOG.error("Changing the dummy identifier twice, already changed by " + dummyIdentifierChanger);
                }
                dummyIdentifierChanger = current.get();
            }
        };
        Project project = psiFile.getProject();
        for (CompletionContributor contributor : CompletionContributor.forLanguageHonorDumbness(context.getPositionLanguage(), project)) {
            current.set(contributor);
            contributor.beforeCompletion(context);
            CompletionAssertions.checkEditorValid(editor);
            assert !PsiDocumentManager.getInstance(project).isUncommited(editor.getDocument()) : "Contributor " + contributor + " left the document uncommitted";
        }
        return context;
    }

    
    static CompletionParameters createCompletionParameters(CompletionInitializationContext initContext, CompletionProcessEx indicator, OffsetsInFile finalOffsets) {
        int offset = finalOffsets.getOffsets().getOffset(CompletionInitializationContext.START_OFFSET);
        PsiFile fileCopy = finalOffsets.getFile();
        PsiFile originalFile = fileCopy.getOriginalFile();
        PsiElement insertedElement = findCompletionPositionLeaf(finalOffsets, offset, originalFile);
        insertedElement.putUserData(CompletionContext.COMPLETION_CONTEXT_KEY, new CompletionContext(fileCopy, finalOffsets.getOffsets()));
        return new CompletionParameters(insertedElement, originalFile, initContext.getCompletionType(), offset, initContext.getInvocationCount(), initContext.getEditor(), indicator);
    }

    /**
     * Reparses the copy of the file with the dummy identifier at the caret, in a read action.
     *
     * @return the task which changes the PSI of the copy, in a write action of its own
     */
    @RequiredReadAction
    static CopyFileUpdateTask insertDummyIdentifier(CompletionInitializationContext initContext, CompletionProgressIndicator indicator) {
        OffsetsInFile topLevelOffsets = indicator.getHostOffsets();
        CompletionAssertions.checkEditorValid(initContext.getEditor());
        if (initContext.getDummyIdentifier().isEmpty()) {
            return () -> topLevelOffsets;
        }

        Editor hostEditor = EditorWindow.getTopLevelEditor(initContext.getEditor());
        OffsetMap hostMap = topLevelOffsets.getOffsets();

        PsiFile hostCopy = obtainFileCopy(topLevelOffsets.getFile());
        Document copyDocument = Objects.requireNonNull(hostCopy.getViewProvider().getDocument());

        String dummyIdentifier = initContext.getDummyIdentifier();
        int startOffset = hostMap.getOffset(CompletionInitializationContext.START_OFFSET);
        int endOffset = hostMap.getOffset(CompletionInitializationContext.SELECTION_END_OFFSET);

        // the PSI of the copy is changed, its document follows it: an edit of the document would leave the copy uncommitted,
        // and nothing commits a non-physical copy in background
        CopyFileUpdateTask copyFileUpdateTask = topLevelOffsets.replaceInCopy(hostCopy, startOffset, endOffset, dummyIdentifier);

        // despite being non-physical, the copy file should only be modified in a write action,
        // because it's reused in multiple completions, and it can also escape uncontrollably into other threads (e.g., quick doc)
        return () -> WriteAction.compute(() -> {
            indicator.registerChildDisposable(() -> new OffsetTranslatorImpl(hostEditor.getDocument(), initContext.getFile(), copyDocument, startOffset, endOffset, dummyIdentifier));

            OffsetsInFile copyOffsets = copyFileUpdateTask.ensureUpdatedAndGetNewOffsets();
            indicator.registerChildDisposable(copyOffsets::getOffsets);
            return copyOffsets;
        });
    }

    static OffsetsInFile toInjectedIfAny(PsiFile originalFile, OffsetsInFile hostCopyOffsets) {
        CompletionAssertions.assertHostInfo(hostCopyOffsets.getFile(), hostCopyOffsets.getOffsets());

        int hostStartOffset = hostCopyOffsets.getOffsets().getOffset(CompletionInitializationContext.START_OFFSET);
        OffsetsInFile translatedOffsets = hostCopyOffsets.toInjectedIfAny(hostStartOffset);
        if (translatedOffsets != hostCopyOffsets) {
            PsiFile injected = translatedOffsets.getFile();

            InjectedLanguageManagerInternal injectedLanguageManager = (InjectedLanguageManagerInternal) InjectedLanguageManager.getInstance(originalFile.getProject());

            if (originalFile != injected && injected instanceof PsiFileImpl && injectedLanguageManager.isInjectedFragment(originalFile)) {
                ((PsiFileImpl) injected).setOriginalFile(originalFile);
            }

            DocumentWindow documentWindow = injectedLanguageManager.getDocumentWindow(injected);

            CompletionAssertions.assertInjectedOffsets(hostStartOffset, injected, documentWindow);

            if (injected.getTextRange().contains(translatedOffsets.getOffsets().getOffset(CompletionInitializationContext.START_OFFSET))) {
                return translatedOffsets;
            }
        }

        return hostCopyOffsets;
    }

    
    @RequiredReadAction
    private static PsiElement findCompletionPositionLeaf(OffsetsInFile offsets, int offset, PsiFile originalFile) {
        PsiElement insertedElement = offsets.getFile().findElementAt(offset);
        if (insertedElement == null && offsets.getFile().getTextLength() == offset) {
            insertedElement = PsiTreeUtil.getDeepestLast(offsets.getFile());
        }
        CompletionAssertions.assertCompletionPositionPsiConsistent(offsets, offset, originalFile, insertedElement);
        return insertedElement;
    }

    private static PsiFile obtainFileCopy(PsiFile file) {
        VirtualFile virtualFile = file.getVirtualFile();
        boolean mayCacheCopy = file.isPhysical() &&
            // we don't want to cache code fragment copies even if they appear to be physical
            virtualFile != null && virtualFile.isInLocalFileSystem();
        if (mayCacheCopy) {
            Pair<PsiFile, Document> cached = SoftReference.dereference(file.getUserData(FILE_COPY_KEY));
            if (cached != null && isCopyUpToDate(cached.second, cached.first, file)) {
                PsiFile copy = cached.first;
                CompletionAssertions.assertCorrectOriginalFile("Cached", file, copy);
                return copy;
            }
        }

        PsiFile copy = (PsiFile) file.copy();
        if (copy.isPhysical() || copy.getViewProvider().isEventSystemEnabled()) {
            LOG.error("File copy should be non-physical and non-event-system-enabled! Language=" + file.getLanguage() + "; file=" + file + " of " + file.getClass());
        }
        CompletionAssertions.assertCorrectOriginalFile("New", file, copy);

        if (mayCacheCopy) {
            Document document = copy.getViewProvider().getDocument();
            assert document != null;
            syncAcceptSlashR(file.getViewProvider().getDocument(), document);
            file.putUserData(FILE_COPY_KEY, new SoftReference<>(Pair.create(copy, document)));
        }
        return copy;
    }

    private static final Key<SoftReference<Pair<PsiFile, Document>>> FILE_COPY_KEY = Key.create("CompletionFileCopy");

    private static boolean isCopyUpToDate(Document document, PsiFile copyFile, PsiFile originalFile) {
        if (!copyFile.getClass().equals(originalFile.getClass()) || !copyFile.isValid() || !copyFile.getName().equals(originalFile.getName())) {
            return false;
        }
        // the psi file cache might have been cleared by some external activity,
        // in which case PSI-document sync may stop working
        PsiFile current = PsiDocumentManager.getInstance(copyFile.getProject()).getPsiFile(document);
        return current != null && current.getViewProvider().getPsi(copyFile.getLanguage()) == copyFile;
    }

    private static void syncAcceptSlashR(Document originalDocument, Document documentCopy) {
        if (!(originalDocument instanceof DocumentEx) || !(documentCopy instanceof DocumentEx)) {
            return;
        }

        ((DocumentEx) documentCopy).setAcceptSlashR(((DocumentEx) originalDocument).acceptsSlashR());
    }

}
