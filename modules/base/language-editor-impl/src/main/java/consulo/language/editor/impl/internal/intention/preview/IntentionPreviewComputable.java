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
import consulo.language.editor.impl.internal.intention.ShowIntentionActionsHandler;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.editor.internal.intention.IntentionItem;
import consulo.language.editor.internal.intention.IntentionToolItem;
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

import java.lang.ref.Reference;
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
    private final IntentionItem myItem;
    private final PsiFile myOriginalFile;
    private final Editor myOriginalEditor;
    private final int myFixOffset;

    public IntentionPreviewComputable(Project project, IntentionItem item, PsiFile originalFile, Editor originalEditor, int fixOffset) {
        myProject = project;
        myItem = item;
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
        if (!(myItem.getOriginal() instanceof IntentionToolItem toolItem)) {
            return IntentionPreviewInfo.EMPTY;
        }
        String description = HTML_COMMENT_REGEX.matcher(toolItem.getTool().getDescription().get()).replaceAll("");
        // an intention may have no description
        return description.isBlank() ? IntentionPreviewInfo.EMPTY : new IntentionPreviewInfo.Html(description);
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
                "Side effect occurred on invoking the intention '" + myItem.getText().get() + "'" +
                    " (" + myItem.getFix().getClass() + ") on a copy of the file",
                wrapper
            );
            return null;
        }
        catch (Exception e) {
            LOG.error(
                "Exceptions occurred on invoking the intention '" + myItem.getText().get() + "'" +
                    " (" + myItem.getFix().getClass() + ") on a copy of the file.",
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
        Pair<PsiFile, Editor> origPair = ShowIntentionActionsHandler.chooseFileForAction(myOriginalFile, myOriginalEditor, myItem);
        if (origPair == null) {
            return null;
        }
        ProgressManager.checkCanceled();
        return invokePreview(origPair.getFirst(), origPair.getSecond());
    }

    @RequiredReadAction
    private @Nullable IntentionPreviewInfo invokePreview(PsiFile origFile, Editor origEditor) {
        PsiElement elementToMakeWritable = myItem.getElementToMakeWritable(origFile);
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
            () -> SideEffectGuard.computeWithoutSideEffects(() -> myItem.generatePreview(myProject, editorCopy, psiFileCopy));
        IntentionPreviewUtils.previewSession(
            editorCopy,
            () -> result[0] = PostprocessReformattingAspect.getInstance(myProject).postponeFormattingInside(preview)
        );
        IntentionPreviewInfo info = result[0];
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
        if (info == IntentionPreviewInfo.EMPTY) {
            return null;
        }
        return info;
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
}
