// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.ide.impl.idea.refactoring.suggested;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.impl.internal.LaterInvocator;
import consulo.application.progress.EmptyProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.EditorPopupTracker;
import consulo.codeEditor.RealEditor;
import consulo.codeEditor.internal.CaretPixelLocationProvider;
import consulo.codeEditor.internal.CaretPixelLocationProvider.CaretPixelLocation;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.codeEditor.util.EditorUtil;
import consulo.colorScheme.TextAttributes;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.TextRange;
import consulo.fileEditor.FileEditorManager;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.refactoring.RefactoringFactory;
import consulo.language.editor.refactoring.RenameRefactoring;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.suggested.SuggestedChangeSignatureData;
import consulo.language.editor.refactoring.suggested.SuggestedRefactoringData;
import consulo.language.editor.refactoring.suggested.SuggestedRefactoringExecution.NewParameterValue;
import consulo.language.editor.refactoring.suggested.SuggestedRefactoringProvider;
import consulo.language.editor.refactoring.suggested.SuggestedRefactoringState;
import consulo.language.editor.refactoring.suggested.SuggestedRefactoringState.ErrorLevel;
import consulo.language.editor.refactoring.suggested.SuggestedRefactoringSupport;
import consulo.language.editor.refactoring.suggested.SuggestedRefactoringUI.NewParameterData;
import consulo.language.editor.refactoring.suggested.SuggestedRenameData;
import consulo.language.editor.refactoring.util.TextOccurrencesUtil;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.LightPopup;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageButtonRole;
import consulo.ui.Point2D;
import consulo.ui.PopupOptions;
import consulo.ui.PopupPosition;
import consulo.ui.RelativePoint2D;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.CustomShortcutSet;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.font.Font;
import consulo.undoRedo.CommandProcessor;
import consulo.undoRedo.FinishMarkAction;
import consulo.undoRedo.ProjectUndoManager;
import consulo.undoRedo.StartMarkAction;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class PerformSuggestedRefactoring {
    private static final Logger LOG = Logger.getInstance(PerformSuggestedRefactoring.class);

    private PerformSuggestedRefactoring() {
    }

    @RequiredUIAccess
    public static void performSuggestedRefactoring(
        Project project,
        Editor originalEditor,
        @Nullable RelativePoint2D popupAnchor,
        boolean showReviewBalloon,
        String actionPlace
    ) {
        PsiDocumentManager.getInstance(project).commitAllDocuments();

        SuggestedRefactoringState state = SuggestedRefactoringProviderImpl.getInstance(project).getState();
        if (state == null || state.getErrorLevel() != ErrorLevel.NO_ERRORS) {
            return;
        }
        state = state.getRefactoringSupport().getAvailability().refineSignaturesWithResolve(state);
        performSuggestedRefactoring(state, originalEditor, project, actionPlace, showReviewBalloon, popupAnchor);
    }

    /**
     * Launch suggested refactoring based on the specified state
     */
    @RequiredUIAccess
    public static void performSuggestedRefactoring(
        SuggestedRefactoringState state,
        Editor originalEditor,
        Project project,
        String actionPlace,
        boolean showReviewBalloon,
        @Nullable RelativePoint2D popupAnchor
    ) {
        if (state.getErrorLevel() != ErrorLevel.NO_ERRORS || state.getOldSignature().equals(state.getNewSignature())) {
            return;
        }
        SuggestedRefactoringSupport refactoringSupport = state.getRefactoringSupport();

        PsiElement declaration = refactoringSupport.getStateChanges().findDeclaration(state.getAnchor());
        if (declaration == null) {
            return;
        }
        PsiFile file = declaration.getContainingFile();
        if (originalEditor.getDocument() == file.getViewProvider().getDocument()) {
            performSuggestedRefactoring(state, originalEditor, project, actionPlace, showReviewBalloon, popupAnchor, refactoringSupport);
            return;
        }

        OpenFileDescriptor descriptor = OpenFileDescriptorFactory.getInstance(project).builder(file.getVirtualFile()).build();
        UIAccess uiAccess = UIAccess.current();
        FileEditorManager.getInstance(project).openTextEditorAsync(descriptor, true).whenCompleteAsync((editor, error) -> {
            if (error != null || editor == null || project.isDisposed() || editor.isDisposed() || !declaration.isValid()) {
                return;
            }
            // the command of the caller is finished by now
            CommandProcessor.getInstance().newCommand()
                .project(project)
                .run(() -> performSuggestedRefactoring(
                    state, editor, project, actionPlace, showReviewBalloon, popupAnchor, refactoringSupport
                ));
        }, uiAccess);
    }

    @RequiredUIAccess
    private static void performSuggestedRefactoring(
        SuggestedRefactoringState state,
        Editor editor,
        Project project,
        String actionPlace,
        boolean showReviewBalloon,
        @Nullable RelativePoint2D popupAnchor,
        SuggestedRefactoringSupport refactoringSupport
    ) {
        SuggestedRefactoringData refactoringData = refactoringSupport.getAvailability().detectAvailableRefactoring(state);
        if (refactoringData instanceof SuggestedRenameData renameData) {
            Runnable doRefactor = () -> doRefactor(
                renameData, state, editor, actionPlace,
                RefactoringLocalize.suggestedRefactoringRenameCommandName(),
                () -> performRename(refactoringSupport, renameData, project, editor)
            );

            if (!showReviewBalloon || Application.get().isHeadlessEnvironment()) {
                doRefactor.run();
                return;
            }

            RenamePopup popup = new RenamePopup(renameData.getOldName(), renameData.getNewName());

            TextRange rangeToHighlight = Objects.requireNonNull(state.getRefactoringSupport().nameRange(state.getAnchor()));

            BalloonCallbacks<Object> callbacks = createAndShowBalloon(
                popup.getComponent(), project, editor, popupAnchor, rangeToHighlight,
                RefactoringLocalize.suggestedRefactoringRenameCommandName(),
                data -> doRefactor.run(),
                popup::onRefactor,
                () -> true,
                () -> true,
                isOk -> {
                }
            );
            popup.setOnRefactor(() -> callbacks.onOk().accept(new Object()));
        }
        else if (refactoringData instanceof SuggestedChangeSignatureData changeSignatureData) {
            List<NewParameterData> newParameterData = refactoringSupport.getUi().extractNewParameterData(changeSignatureData);

            List<NewParameterInfo> newParameterValues = new ArrayList<>(newParameterData.size());
            for (NewParameterData data : newParameterData) {
                newParameterValues.add(new NewParameterInfo(
                    data,
                    data.getPresentableName(),
                    data.getOfferToUseAnyVariable()
                        ? NewParameterValue.ANY_VARIABLE
                        : new NewParameterValue.Expression(data.getValueFragment())
                ));
            }
            LocalizeValue commandName =
                RefactoringLocalize.suggestedRefactoringChangeSignatureCommandName(changeSignatureData.getNameOfStuffToUpdate());
            CommandProcessor.getInstance().newCommand()
                .project(project)
                .name(commandName)
                .run(() -> doRefactor(
                    changeSignatureData, state, editor, actionPlace, commandName,
                    () -> {
                        SuggestedRefactoringSupport.Signature sig = changeSignatureData.getNewSignature();
                        List<SuggestedRefactoringSupport.Parameter> parameters = new ArrayList<>();
                        for (SuggestedRefactoringSupport.Parameter param : sig.getParameters()) {
                            NewParameterInfo updated = null;
                            for (NewParameterInfo info : newParameterValues) {
                                if (info.newParameterData().getPresentableName().equals(param.getName())) {
                                    updated = info;
                                    break;
                                }
                            }
                            parameters.add(updated == null ? param : param.withName(updated.name()));
                        }
                        SuggestedRefactoringSupport.Signature newSig = Objects.requireNonNull(
                            SuggestedRefactoringSupport.Signature.create(sig.getName(), sig.getType(), parameters, sig.getAdditionalData())
                        );
                        List<NewParameterValue> values = new ArrayList<>(newParameterValues.size());
                        for (NewParameterInfo info : newParameterValues) {
                            values.add(info.value());
                        }
                        return performChangeSignature(
                            refactoringSupport, changeSignatureData.withNewSignature(newSig), values, commandName, project, editor
                        );
                    }
                ));
        }
    }

    record NewParameterInfo(NewParameterData newParameterData, String name, NewParameterValue value) {
    }

    /**
     * Starts the refactoring, which goes on in commands of its own once its usages are found and its questions are answered;
     * the marks make one undo step of them all.
     */
    @RequiredUIAccess
    private static void doRefactor(
        SuggestedRefactoringData refactoringData,
        SuggestedRefactoringState state,
        Editor editor,
        String actionPlace,
        LocalizeValue commandName,
        Supplier<CompletableFuture<?>> doRefactor
    ) {
        Project project = state.getAnchor().getProject();
        Document document = editor.getDocument();
        // made before the mark is set: nothing which may fail stands between the mark and what takes it down again
        SuggestedRefactoringUndoableAction undoableAction = SuggestedRefactoringUndoableAction.create(document, state);
        StartMarkAction markAction = startMark(document, project, commandName);
        Runnable finish = () -> {
            try {
                if (editor instanceof RealEditor realEditor && !editor.isDisposed()) {
                    realEditor.stopDumbLater();
                }
                if (!project.isDisposed()) {
                    // no refactoring availability anymore even if no usages updated
                    SuggestedRefactoringProvider.getInstance(project).reset();
                }
            }
            finally {
                finishMark(project, document, markAction, commandName);
            }
        };

        CompletableFuture<?> refactored;
        try {
            ProjectUndoManager.getInstance(project).undoableActionPerformed(undoableAction);
            if (editor instanceof RealEditor realEditor) {
                realEditor.startDumb();
            }
            refactored = doRefactor.get();
        }
        catch (Throwable e) {
            finish.run();
            throw e;
        }
        if (refactored.isDone()) {
            // nothing to wait for: the marks stay inside the command which is running
            refactored.whenComplete((result, error) -> finishRefactor(error, finish));
        }
        else {
            refactored.whenCompleteAsync((result, error) -> finishRefactor(error, finish), UIAccess.current());
        }
    }

    private static void finishRefactor(@Nullable Throwable error, Runnable finish) {
        try {
            if (error != null) {
                LOG.error(error);
            }
        }
        finally {
            finish.run();
        }
    }

    /**
     * Sets the mark which ends the undo step. Its command is the last one of the step, and the step is named after it.
     */
    @RequiredUIAccess
    private static void finishMark(Project project, Document document, @Nullable StartMarkAction markAction, LocalizeValue commandName) {
        if (markAction == null) {
            return;
        }
        if (project.isDisposed()) {
            FinishMarkAction.finish(project, document, markAction);
            return;
        }
        CommandProcessor.getInstance().newCommand()
            .project(project)
            .name(commandName)
            .run(() -> FinishMarkAction.finish(project, document, markAction));
    }

    private static @Nullable StartMarkAction startMark(Document document, Project project, LocalizeValue commandName) {
        try {
            return StartMarkAction.start(document, project, commandName.get());
        }
        catch (StartMarkAction.AlreadyStartedException e) {
            // an in-place refactoring holds the mark of the project: this one is undone command by command
            return null;
        }
    }

    private record BalloonCallbacks<TData>(Consumer<TData> onOk, Runnable onNext) {
    }

    @RequiredUIAccess
    private static <TData> BalloonCallbacks<TData> createAndShowBalloon(
        Component content,
        Project project,
        Editor editor,
        @Nullable RelativePoint2D popupAnchor,
        TextRange rangeToHighlight,
        LocalizeValue commandName,
        Consumer<TData> doRefactoring,
        Runnable onEnter,
        BooleanSupplier isEnterEnabled,
        BooleanSupplier isEscapeEnabled,
        Consumer<Boolean> onClosed
    ) {
        LightPopup balloon = LightPopup.create(
            PopupOptions.builder()
                .position(PopupPosition.BOTTOM)
                .arrow()
                .disableCancelOnEscape()
                .build()
        );
        balloon.setContent(content);

        Disposable balloonDisposable = Disposable.newDisposable();
        AtomicBoolean isOk = new AtomicBoolean();

        EditorPopupTracker tracker = positionAndShowBalloon(balloon, popupAnchor, editor, rangeToHighlight);

        Consumer<TData> hideBalloonAndRefactor = data -> {
            if (Disposer.isDisposed(balloonDisposable)) {
                return;
            }
            isOk.set(true);
            balloon.close();

            CommandProcessor.getInstance().newCommand()
                .project(project)
                .name(commandName)
                .run(() -> doRefactoring.accept(data));
        };

        new BalloonAction(onEnter, isEnterEnabled)
            .registerCustomShortcutSet(CustomShortcutSet.fromString("ENTER"), balloon, balloonDisposable);

        new BalloonAction(balloon::close, isEscapeEnabled)
            .registerCustomShortcutSet(CustomShortcutSet.fromString("ESCAPE"), balloon, balloonDisposable);

        TextAttributes attributes = new TextAttributes(
            null,
            editor.getColorsScheme().getColor(EditorColors.CARET_ROW_COLOR),
            null,
            null,
            Font.PLAIN
        );
        RangeHighlighter highlighter = editor.getMarkupModel().addRangeHighlighter(
            rangeToHighlight.getStartOffset(),
            rangeToHighlight.getEndOffset(),
            HighlighterLayer.FIRST,
            attributes,
            HighlighterTargetArea.LINES_IN_RANGE
        );

        LaterInvocator.enterModal(balloon);

        Disposer.register(balloonDisposable, () -> {
            LaterInvocator.leaveModal(balloon);
            editor.getMarkupModel().removeHighlighter(highlighter);
        });
        // the editor may go away without the popup being closed by its frontend; closing a closed popup does nothing
        Disposer.register(balloonDisposable, balloon::close);

        balloon.addCloseListener(event -> {
            onClosed.accept(isOk.get());
            Disposer.dispose(balloonDisposable);
        });

        if (Disposer.isDisposed(tracker)) {
            Disposer.dispose(balloonDisposable);
        }
        else {
            Disposer.register(balloonDisposable, tracker);
            EditorUtil.disposeWithEditor(editor, balloonDisposable);
        }

        return new BalloonCallbacks<>(hideBalloonAndRefactor, tracker::revalidate);
    }

    private static class BalloonAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private final Runnable myAction;
        private final BooleanSupplier myIsEnabled;

        BalloonAction(Runnable action, BooleanSupplier isEnabled) {
            myAction = action;
            myIsEnabled = isEnabled;
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            myAction.run();
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(myIsEnabled.getAsBoolean());
        }
    }

    @RequiredUIAccess
    private static EditorPopupTracker positionAndShowBalloon(
        LightPopup balloon,
        @Nullable RelativePoint2D popupAnchor,
        Editor editor,
        TextRange signatureRange
    ) {
        if (popupAnchor != null && popupAnchor.getUIComponent() != null) {
            return EditorPopupTracker.show(editor, balloon, 0, () -> popupAnchor);
        }
        else {
            CaretPixelLocation top = offsetPixelLocation(editor, signatureRange.getStartOffset());
            CaretPixelLocation bottom = offsetPixelLocation(editor, signatureRange.getEndOffset());
            int signatureHeight = top != null && bottom != null
                ? Math.max(bottom.y() + bottom.height() - top.y(), editor.getLineHeight())
                : editor.getLineHeight();

            return EditorPopupTracker.show(editor, balloon, signatureHeight, () -> signatureTopAtCaret(editor, signatureRange));
        }
    }

    private static RelativePoint2D signatureTopAtCaret(Editor editor, TextRange signatureRange) {
        CaretPixelLocation top = offsetPixelLocation(editor, signatureRange.getStartOffset());
        CaretPixelLocation caret = offsetPixelLocation(editor, editor.getCaretModel().getOffset());
        Point2D point = top != null && caret != null ? new Point2D(caret.x(), top.y()) : new Point2D(0, 0);
        return RelativePoint2D.of(editor.getContentUIComponent(), point);
    }

    private static @Nullable CaretPixelLocation offsetPixelLocation(Editor editor, int offset) {
        if (!(editor instanceof CaretPixelLocationProvider provider)) {
            return null;
        }
        return provider.getOffsetPixelLocation(Math.min(offset, editor.getDocument().getTextLength()));
    }

    @RequiredUIAccess
    private static CompletableFuture<Boolean> performRename(
        SuggestedRefactoringSupport refactoringSupport,
        SuggestedRenameData data,
        Project project,
        Editor editor
    ) {
        if (!FileModificationService.getInstance().preparePsiElementForWrite(data.getDeclaration())) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }

        int relativeCaretOffset = editor.getCaretModel().getOffset() - anchorOffset(refactoringSupport, data.getDeclaration());

        String newName = data.getNewName();
        Application.get().runWriteAction(() -> {
            data.getDeclaration().setName(data.getOldName());
        });

        boolean textOccurrencesEnabled = TextOccurrencesUtil.isSearchTextOccurencesEnabled(data.getDeclaration());

        RenameRefactoring refactoring =
            RefactoringFactory.getInstance(project).createRename(data.getDeclaration(), newName, true, textOccurrencesEnabled);
        refactoring.respectAllAutomaticRenames();
        boolean hasNonCodeUsages = ProgressManager.getInstance().runProcess(
            () -> Application.get().runReadAction(refactoring::hasNonCodeUsages),
            new EmptyProgressIndicator()
        );
        if (hasNonCodeUsages && !Application.get().isHeadlessEnvironment()) {
            UIAccess uiAccess = UIAccess.current();
            return MessageBoxBuilder.<Boolean>create()
                .asQuestion()
                .title(RefactoringLocalize.suggestedRefactoringRenameTextOccurrencesTitle())
                .text(RefactoringLocalize.suggestedRefactoringRenameTextOccurrences(data.getOldName(), newName))
                .button(MessageButtonRole.OK, RefactoringLocalize.suggestedRefactoringRenameWithPreviewButtonText(), Boolean.TRUE)
                .asDefaultButton()
                .button(MessageButtonRole.CANCEL, RefactoringLocalize.suggestedRefactoringIgnoreButtonText(), Boolean.FALSE)
                .asExitButton()
                .showAsync(project)
                .handleAsync((renameTextOccurrences, error) -> {
                    if (error != null) {
                        LOG.error(error);
                    }
                    if (project.isDisposed() || !data.getDeclaration().isValid()) {
                        return CompletableFuture.completedFuture(Boolean.FALSE);
                    }
                    if (!Boolean.TRUE.equals(renameTextOccurrences)) {
                        refactoring.setSearchInComments(false);
                        refactoring.setSearchInNonJavaFiles(false);
                    }
                    return runRename(refactoringSupport, data, refactoring, editor, relativeCaretOffset);
                }, uiAccess)
                .thenCompose(Function.identity());
        }

        return runRename(refactoringSupport, data, refactoring, editor, relativeCaretOffset);
    }

    @RequiredUIAccess
    private static CompletableFuture<Boolean> runRename(
        SuggestedRefactoringSupport refactoringSupport,
        SuggestedRenameData data,
        RenameRefactoring refactoring,
        Editor editor,
        int relativeCaretOffset
    ) {
        // a rename that failed has reported the failure itself
        return refactoring.runAsync().handleAsync((renamed, error) -> {
            if (!editor.isDisposed() && data.getDeclaration().isValid()) {
                editor.getCaretModel().moveToOffset(relativeCaretOffset + anchorOffset(refactoringSupport, data.getDeclaration()));
            }
            return Boolean.TRUE.equals(renamed);
        }, UIAccess.current());
    }

    @RequiredUIAccess
    private static CompletableFuture<?> performChangeSignature(
        SuggestedRefactoringSupport refactoringSupport,
        SuggestedChangeSignatureData data,
        List<NewParameterValue> newParameterValues,
        LocalizeValue commandName,
        Project project,
        Editor editor
    ) {
        Object preparedData = refactoringSupport.getExecution().prepareChangeSignature(data);

        int relativeCaretOffset = editor.getCaretModel().getOffset() - anchorOffset(refactoringSupport, data.getDeclaration());

        Runnable restoreNewSignature = Application.get().runWriteAction(() -> data.restoreInitialState(refactoringSupport));
        Document document = editor.getDocument();

        // the refactoring works on the old signature: the user's one is put back once it is over, also when it changed nothing
        // or its editor is gone
        return refactoringSupport.getExecution().performChangeSignature(data, newParameterValues, preparedData)
            .handleAsync((result, error) -> {
                VirtualFile file = FileDocumentManager.getInstance().getFile(document);
                if (project.isDisposed() || file == null || !file.isValid()) {
                    return null;
                }
                CommandProcessor.getInstance().newCommand()
                    .project(project)
                    .name(commandName)
                    .inWriteAction()
                    .run(() -> {
                        PsiDocumentManager psiDocumentManager = PsiDocumentManager.getInstance(project);
                        psiDocumentManager.doPostponedOperationsAndUnblockDocument(document);
                        psiDocumentManager.commitDocument(document);
                        restoreNewSignature.run();
                        if (editor.isDisposed()) {
                            return;
                        }
                        int offset;
                        if (!data.getAnchor().equals(data.getDeclaration())) {
                            offset = anchorOffset(refactoringSupport, data.getDeclaration());
                        }
                        else {
                            offset = relativeCaretOffset + anchorOffset(refactoringSupport, data.getDeclaration());
                        }
                        editor.getCaretModel().moveToOffset(offset);
                    });
                return null;
            }, UIAccess.current());
    }

    @RequiredReadAction
    private static int anchorOffset(SuggestedRefactoringSupport refactoringSupport, PsiElement declaration) {
        TextRange nameRange = refactoringSupport.nameRange(declaration);
        return nameRange != null ? nameRange.getStartOffset() : declaration.getTextRange().getStartOffset();
    }
}
