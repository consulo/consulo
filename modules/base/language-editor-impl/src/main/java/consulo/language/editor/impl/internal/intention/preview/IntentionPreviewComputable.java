// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.language.editor.impl.internal.intention.preview;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.SideEffectGuard;
import consulo.application.SideEffectGuard.SideEffectNotAllowedException;
import consulo.application.progress.ProgressManager;
import consulo.codeEditor.CaretModel;
import consulo.codeEditor.Editor;
import consulo.codeEditor.SelectionModel;
import consulo.component.ProcessCanceledException;
import consulo.diff.comparison.ComparisonPolicy;
import consulo.document.Document;
import consulo.language.codeStyle.CodeStyle;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.PostprocessReformattingAspect;
import consulo.language.editor.impl.internal.daemon.ShowIntentionsPass;
import consulo.language.editor.impl.internal.intention.ShowIntentionActionsHandler;
import consulo.language.editor.intention.IntentionAction;
import consulo.language.editor.intention.IntentionActionDelegate;
import consulo.language.editor.intention.QuickFixWrapper;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.editor.internal.intention.ActionClassHolder;
import consulo.language.editor.internal.intention.CachedIntentions;
import consulo.language.editor.internal.intention.IntentionActionMetaData;
import consulo.language.editor.internal.intention.IntentionActionWithTextCaching;
import consulo.language.editor.internal.intention.IntentionManagerSettings;
import consulo.language.editor.internal.intention.IntentionsInfo;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiFileFactory;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.lang.LocalTimeCounter;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.lang.ref.Reference;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public class IntentionPreviewComputable {
    private static final Logger LOG = Logger.getInstance(IntentionPreviewComputable.class);

    /**
     * Specifies a default offset. In this case, the offset will be taken from the editor.
     * It should be used with {@link IntentionPreviewComputable}
     */
    public static final int OFFSET_FROM_EDITOR = -1;

    private static final Pattern HTML_COMMENT_REGEX = Pattern.compile("<!--.+-->");

    private final Project myProject;
    private final IntentionAction myAction;
    private final PsiFile myOriginalFile;
    private final Editor myOriginalEditor;
    private final int myFixOffset;

    public IntentionPreviewComputable(Project project, IntentionAction action, PsiFile originalFile, Editor originalEditor, int fixOffset) {
        myProject = project;
        myAction = action;
        myOriginalFile = originalFile;
        myOriginalEditor = originalEditor;
        myFixOffset = fixOffset;
    }

    @RequiredReadAction
    public IntentionPreviewInfo call() {
        IntentionPreviewInfo diffContent = tryCreateDiffContent();
        return diffContent != null ? diffContent : tryCreateFallbackDescriptionContent();
    }

    private IntentionPreviewInfo tryCreateFallbackDescriptionContent() {
        IntentionAction originalAction = IntentionActionDelegate.unwrap(myAction);
        IntentionActionMetaData actionMetaData = null;
        for (IntentionActionMetaData metaData : IntentionManagerSettings.getInstance().getMetaData()) {
            if (IntentionActionDelegate.unwrap(metaData.getAction()).getClass() == originalAction.getClass()) {
                if (actionMetaData != null) {
                    return IntentionPreviewInfo.EMPTY;
                }
                actionMetaData = metaData;
            }
        }
        if (actionMetaData == null) {
            return IntentionPreviewInfo.EMPTY;
        }
        try {
            String description = HTML_COMMENT_REGEX.matcher(actionMetaData.getDescription().getText()).replaceAll("");
            if (description.isBlank()) {
                // an intention registered without a description resource
                return IntentionPreviewInfo.EMPTY;
            }
            return new IntentionPreviewInfo.Html(description);
        }
        catch (IOException e) {
            return IntentionPreviewInfo.EMPTY;
        }
    }

    @RequiredReadAction
    private @Nullable IntentionPreviewInfo tryCreateDiffContent() {
        try {
            return generatePreview();
        }
        catch (ProcessCanceledException e) {
            throw e;
        }
        catch (SideEffectNotAllowedException e) {
            RuntimeException wrapper = new RuntimeException(e.getMessage());
            wrapper.setStackTrace(e.getStackTrace());
            LOG.error(
                "Side effect occurred on invoking the intention '" + myAction.getText().get() + "'" +
                    " (" + getClassToReport(myAction) + ") on a copy of the file",
                wrapper
            );
            return null;
        }
        catch (Exception e) {
            LOG.error(
                "Exceptions occurred on invoking the intention '" + myAction.getText().get() + "'" +
                    " (" + getClassToReport(myAction) + ") on a copy of the file.",
                e
            );
            return null;
        }
    }

    @RequiredReadAction
    public @Nullable IntentionPreviewInfo generatePreview() {
        if (myProject.isDisposed()) {
            return null;
        }
        Pair<PsiFile, Editor> origPair = ShowIntentionActionsHandler.chooseFileForAction(myOriginalFile, myOriginalEditor, myAction);
        if (origPair == null) {
            return null;
        }
        ProgressManager.checkCanceled();
        return invokePreview(origPair.getFirst(), origPair.getSecond());
    }

    @RequiredReadAction
    private @Nullable IntentionPreviewInfo invokePreview(PsiFile origFile, Editor origEditor) {
        PsiElement elementToMakeWritable = myAction.getElementToMakeWritable(origFile);
        PsiFile writableFile = elementToMakeWritable == null ? null : elementToMakeWritable.getContainingFile();
        PsiFile fileToCopy = writableFile != null ? writableFile : origFile;
        PsiFile psiFileCopy;
        IntentionPreviewEditor editorCopy;
        boolean anotherFile = fileToCopy != origFile;
        if (!anotherFile) {
            PsiFileFactory fileFactory = PsiFileFactory.getInstance(myProject);
            if (origFile != myOriginalFile) { // injection
                InjectedLanguageManager manager = InjectedLanguageManager.getInstance(myProject);
                fileToCopy = fileFactory.createFileFromText(
                    origFile.getName(),
                    origFile.getFileType(),
                    manager.getUnescapedText(origFile),
                    LocalTimeCounter.currentTime(),
                    true
                );
            }
            psiFileCopy = IntentionPreviewUtils.obtainCopyForPreview(fileToCopy, origFile);
            editorCopy = new IntentionPreviewEditor(psiFileCopy, myOriginalEditor.getSettings());
            setupEditor(editorCopy, origFile, origEditor);
        }
        else {
            psiFileCopy = IntentionPreviewUtils.obtainCopyForPreview(fileToCopy);
            editorCopy = new IntentionPreviewEditor(psiFileCopy, myOriginalEditor.getSettings());
        }
        if (myFixOffset >= 0) {
            editorCopy.getCaretModel().moveToOffset(myFixOffset);
        }
        ProgressManager.checkCanceled();
        // force settings initialization, as it may spawn EDT action which is not allowed inside generatePreview()
        CodeStyleSettings settings = CodeStyle.getSettings(psiFileCopy);
        IntentionPreviewInfo[] result = {IntentionPreviewInfo.EMPTY};
        Supplier<IntentionPreviewInfo> preview =
            () -> SideEffectGuard.computeWithoutSideEffects(() -> myAction.generatePreview(myProject, editorCopy, psiFileCopy));
        IntentionPreviewUtils.previewSession(
            editorCopy,
            () -> result[0] = PostprocessReformattingAspect.getInstance(myProject).postponeFormattingInside(preview)
        );
        IntentionPreviewInfo info = result[0];
        if (info == IntentionPreviewInfo.FALLBACK_DIFF && fileToCopy == origFile) {
            info = SideEffectGuard.computeWithoutSideEffects(() -> generateFallbackDiff(editorCopy, psiFileCopy));
        }
        Reference.reachabilityFence(settings);
        PsiDocumentManager manager = PsiDocumentManager.getInstance(myProject);
        if (!psiFileCopy.getViewProvider().isEventSystemEnabled()) {
            manager.commitDocument(editorCopy.getDocument());
            manager.doPostponedOperationsAndUnblockDocument(editorCopy.getDocument());
        }
        return convertResult(info, psiFileCopy, fileToCopy, anotherFile);
    }

    @RequiredReadAction
    private static @Nullable IntentionPreviewInfo convertResult(
        IntentionPreviewInfo info,
        PsiFile copyFile,
        PsiFile origFile,
        boolean anotherFile
    ) {
        if (info == IntentionPreviewInfo.DIFF || info == IntentionPreviewInfo.DIFF_NO_TRIM) {
            Document document = copyFile.getFileDocument();
            ComparisonPolicy policy = info == IntentionPreviewInfo.DIFF ? ComparisonPolicy.TRIM_WHITESPACES : ComparisonPolicy.DEFAULT;
            String text = origFile.getText();
            return IntentionPreviewDiffResult.create(
                copyFile.getFileType(),
                document.getText(),
                text,
                policy,
                !anotherFile,
                anotherFile ? copyFile.getName() : null
            );
        }
        if (info == IntentionPreviewInfo.EMPTY || info == IntentionPreviewInfo.FALLBACK_DIFF) {
            return null;
        }
        return info;
    }

    @RequiredReadAction
    private IntentionPreviewInfo generateFallbackDiff(IntentionPreviewEditor editorCopy, PsiFile psiFileCopy) {
        // Fallback algorithm for intention actions that don't support preview normally
        // works only for registered intentions (not for compilation or inspection quick-fixes)
        // The preview editor is a viewer, but the availability check deliberately does not reject viewers: otherwise no intention would
        // be found for the copy, and every intention with a field which is not safe for preview would lose its diff
        if (!myAction.startInWriteAction()) {
            return IntentionPreviewInfo.EMPTY;
        }
        PsiElement elementToMakeWritable = myAction.getElementToMakeWritable(myOriginalFile);
        if (elementToMakeWritable == null || elementToMakeWritable.getContainingFile() != myOriginalFile) {
            return IntentionPreviewInfo.EMPTY;
        }
        IntentionAction action = findCopyIntention(myProject, editorCopy, psiFileCopy, myAction);
        if (action == null) {
            return IntentionPreviewInfo.EMPTY;
        }
        ProgressManager.checkCanceled();
        IntentionPreviewUtils.previewSession(
            editorCopy,
            () -> PostprocessReformattingAspect.getInstance(myProject)
                .postponeFormattingInside(() -> action.invoke(myProject, editorCopy, psiFileCopy))
        );
        return IntentionPreviewInfo.DIFF;
    }

    @RequiredReadAction
    private void setupEditor(IntentionPreviewEditor editorCopy, PsiFile origFile, Editor origEditor) {
        ProgressManager.checkCanceled();
        int caretOffset;
        int selectionStart;
        int selectionEnd;
        if (origFile != myOriginalFile) { // injection
            InjectedLanguageManager manager = InjectedLanguageManager.getInstance(myProject);
            SelectionModel selectionModel = origEditor.getSelectionModel();
            selectionStart = manager.mapInjectedOffsetToUnescaped(origFile, selectionModel.getSelectionStart());
            if (selectionModel.getSelectionEnd() == selectionModel.getSelectionStart()) {
                selectionEnd = selectionStart;
            }
            else {
                selectionEnd = manager.mapInjectedOffsetToUnescaped(origFile, selectionModel.getSelectionEnd());
            }
            CaretModel caretModel = origEditor.getCaretModel();
            if (caretModel.getOffset() == selectionModel.getSelectionStart()) {
                caretOffset = selectionStart;
            }
            else if (caretModel.getOffset() == selectionModel.getSelectionEnd()) {
                caretOffset = selectionEnd;
            }
            else {
                caretOffset = manager.mapInjectedOffsetToUnescaped(origFile, caretModel.getOffset());
            }
        }
        else {
            selectionStart = myOriginalEditor.getSelectionModel().getSelectionStart();
            selectionEnd = myOriginalEditor.getSelectionModel().getSelectionEnd();
            caretOffset = myOriginalEditor.getCaretModel().getOffset();
        }
        editorCopy.getCaretModel().moveToOffset(caretOffset);
        editorCopy.getSelectionModel().setSelection(selectionStart, selectionEnd);
    }

    /**
     * @return the class to name in a log message: the action a wrapper stands for
     */
    private static Class<?> getClassToReport(IntentionAction action) {
        if (action instanceof ActionClassHolder holder) {
            return holder.getActionClass();
        }
        IntentionAction unwrapped = IntentionActionDelegate.unwrap(action);
        if (unwrapped instanceof ActionClassHolder holder) {
            return holder.getActionClass();
        }
        if (unwrapped instanceof QuickFixWrapper wrapper) {
            return wrapper.getFix().getClass();
        }
        return unwrapped.getClass();
    }

    private static List<IntentionActionWithTextCaching> getFixes(CachedIntentions cachedIntentions) {
        List<IntentionActionWithTextCaching> fixes = new ArrayList<>();
        fixes.addAll(cachedIntentions.getIntentions());
        fixes.addAll(cachedIntentions.getInspectionFixes());
        fixes.addAll(cachedIntentions.getErrorFixes());
        return fixes;
    }

    @RequiredReadAction
    public static @Nullable IntentionAction findCopyIntention(
        Project project,
        Editor editorCopy,
        PsiFile psiFileCopy,
        IntentionAction originalAction
    ) {
        IntentionsInfo actionsToShow = ShowIntentionsPass.getActionsToShow(editorCopy, psiFileCopy);
        CachedIntentions cachedIntentions = CachedIntentions.createAndUpdateActions(project, psiFileCopy, editorCopy, actionsToShow);
        String originalText = originalAction.getText().get();
        for (IntentionActionWithTextCaching fix : getFixes(cachedIntentions)) {
            if (fix.getText().get().equals(originalText)) {
                return fix.getAction();
            }
        }
        return null;
    }
}
