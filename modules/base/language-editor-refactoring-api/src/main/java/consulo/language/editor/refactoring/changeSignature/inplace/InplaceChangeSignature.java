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
package consulo.language.editor.refactoring.changeSignature.inplace;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ui.UISettings;
import consulo.codeEditor.CodeInsightColors;
import consulo.codeEditor.DocumentMarkupModel;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.EditorPopupTracker;
import consulo.codeEditor.InjectedEditor;
import consulo.codeEditor.ScrollType;
import consulo.codeEditor.internal.CaretPixelLocationProvider;
import consulo.codeEditor.internal.CaretPixelLocationProvider.CaretPixelLocation;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.MarkupModel;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.DocumentWindow;
import consulo.document.FileDocumentManager;
import consulo.document.RangeMarker;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.document.util.TextRange;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.TextEditor;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.editor.refactoring.changeSignature.ChangeInfo;
import consulo.language.editor.refactoring.changeSignature.ChangeSignatureHandler;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.inplace.InplaceRefactoring;
import consulo.language.editor.template.TemplateManager;
import consulo.language.editor.template.TemplateState;
import consulo.language.editor.ui.EditorBox;
import consulo.language.findUsage.DescriptiveNameUtil;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiWhiteSpace;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.navigation.NavigationRunner;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Label;
import consulo.ui.LightPopup;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageButtonRole;
import consulo.ui.Point2D;
import consulo.ui.PopupOptions;
import consulo.ui.PopupPosition;
import consulo.ui.RelativePoint2D;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.undoRedo.CommandProcessor;
import consulo.undoRedo.FinishMarkAction;
import consulo.undoRedo.StartMarkAction;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class InplaceChangeSignature implements DocumentListener {
    private static final Logger LOG = Logger.getInstance(InplaceChangeSignature.class);
    private static final Key<InplaceChangeSignature> INPLACE_CHANGE_SIGNATURE = Key.create("EditorInplaceChangeSignature");
    private ChangeInfo myCurrentInfo;
    private ChangeInfo myStableChange;
    private String myInitialSignature;
    private String myInitialName;
    private Editor myEditor;
    private LanguageChangeSignatureDetector<ChangeInfo> myDetector;

    private final Project myProject;
    private final PsiDocumentManager myDocumentManager;
    private final List<RangeHighlighter> myHighlighters = new ArrayList<>();
    private StartMarkAction myMarkAction;
    private LightPopup myPopup;
    private @Nullable EditorPopupTracker myPopupTracker;
    private @Nullable RangeMarker myMethodOffset;
    private boolean myDelegate;
    private EditorBox myPreview;

    @RequiredUIAccess
    public InplaceChangeSignature(Project project, Editor editor, PsiElement element) {
        myDocumentManager = PsiDocumentManager.getInstance(project);
        myProject = project;
        try {
            myMarkAction = StartMarkAction.start(editor.getDocument(), project, ChangeSignatureHandler.REFACTORING_NAME.get());
        }
        catch (StartMarkAction.AlreadyStartedException e) {
            Document oldDocument = e.getDocument();
            MessageBoxBuilder.<Boolean>create()
                .asError()
                .title(ChangeSignatureHandler.REFACTORING_NAME)
                .text(LocalizeValue.ofNullable(e.getMessage()))
                .button(MessageButtonRole.YES, RefactoringLocalize.inplaceRefactoringNavigateToStarted(), Boolean.TRUE)
                .asDefaultButton()
                .button(MessageButtonRole.NO, RefactoringLocalize.inplaceRefactoringCancelCurrent(), Boolean.FALSE)
                .asExitButton()
                .showAsync(myProject)
                .thenAcceptAsync(navigate -> {
                    if (Boolean.TRUE.equals(navigate)) {
                        navigateToAlreadyStarted(oldDocument, project);
                    }
                }, UIAccess.current())
                .whenComplete((result, error) -> {
                    if (error != null) {
                        LOG.error(error);
                    }
                });
            return;
        }

        myEditor = editor;
        myDetector = LanguageChangeSignatureDetector.forLanguage(element.getLanguage());
        myStableChange = myDetector.createInitialChangeInfo(element);
        myInitialSignature = myDetector.extractSignature(myStableChange);
        myInitialName = DescriptiveNameUtil.getDescriptiveName(myStableChange.getMethod());
        TextRange highlightingRange = myDetector.getHighlightingRange(myStableChange);

        HighlightManager highlightManager = HighlightManager.getInstance(myProject);
        highlightManager.addRangeHighlight(
            editor,
            highlightingRange.getStartOffset(),
            highlightingRange.getEndOffset(),
            EditorColors.LIVE_TEMPLATE_ATTRIBUTES,
            false,
            myHighlighters
        );
        for (RangeHighlighter highlighter : myHighlighters) {
            highlighter.setGreedyToRight(true);
            highlighter.setGreedyToLeft(true);
        }
        myEditor.getDocument().addDocumentListener(this);
        myEditor.putUserData(INPLACE_CHANGE_SIGNATURE, this);
        myPreview = InplaceRefactoring.createPreviewComponent(project, myDetector.getFileType());
        showPopup();
    }

    @RequiredUIAccess
    private static void navigateToAlreadyStarted(Document oldDocument, Project project) {
        Document hostDocument = oldDocument instanceof DocumentWindow documentWindow ? documentWindow.getDelegate() : oldDocument;
        VirtualFile virtualFile = FileDocumentManager.getInstance().getFile(hostDocument);
        if (virtualFile == null) {
            LOG.warn("Unable to navigate to the started refactoring, no file for " + oldDocument);
            return;
        }
        OpenFileDescriptorFactory.Builder descriptor = OpenFileDescriptorFactory.getInstance(project).newBuilder(virtualFile);
        for (FileEditor editor : FileEditorManager.getInstance(project).getEditors(virtualFile)) {
            if (editor instanceof TextEditor textEditor) {
                int offset = getStartedOffset(textEditor.getEditor(), project);
                if (offset >= 0) {
                    descriptor.offset(offset);
                    break;
                }
            }
        }
        NavigationRunner.navigate(project, descriptor.build(), true);
    }

    private static int getStartedOffset(Editor editor, Project project) {
        InplaceChangeSignature changeSignature = getCurrentRefactoring(editor);
        RangeMarker methodOffset = changeSignature != null ? changeSignature.myMethodOffset : null;
        if (methodOffset != null && methodOffset.isValid()) {
            return methodOffset.getStartOffset();
        }
        TemplateState templateState = TemplateManager.getInstance(project).getTemplateState(editor);
        TextRange range = templateState != null ? templateState.getCurrentVariableRange() : null;
        return range != null ? range.getStartOffset() : -1;
    }

    public static @Nullable InplaceChangeSignature getCurrentRefactoring(Editor editor) {
        return editor.getUserData(INPLACE_CHANGE_SIGNATURE);
    }

    public ChangeInfo getCurrentInfo() {
        return myCurrentInfo;
    }

    public String getInitialName() {
        return myInitialName;
    }

    public String getInitialSignature() {
        return myInitialSignature;
    }

    public ChangeInfo getStableChange() {
        return myStableChange;
    }

    @RequiredUIAccess
    public void cancel() {
        TextRange highlightingRange = myDetector.getHighlightingRange(getStableChange());
        Document document = myEditor.getDocument();
        String initialSignature = myInitialSignature;
        detach();
        temporallyRevertChanges(highlightingRange, document, initialSignature, myProject);
    }

    @Override
    public void documentChanged(DocumentEvent event) {
        RangeMarker marker = event.getDocument().createRangeMarker(event.getOffset(), event.getOffset());
        myDocumentManager.performWhenAllCommitted(() -> {
            if (myDetector == null) {
                return;
            }
            PsiFile file = myDocumentManager.getPsiFile(event.getDocument());
            if (file == null) {
                return;
            }
            PsiElement element = file.findElementAt(marker.getStartOffset());
            marker.dispose();
            if (element == null || myDetector.ignoreChanges(element)) {
                return;
            }

            if (element instanceof PsiWhiteSpace) {
                PsiElement method = myStableChange.getMethod();
                if (PsiTreeUtil.skipWhitespacesForward(element) == method) {
                    return;
                }
            }

            if (!myDetector.isChangeSignatureAvailableOnElement(element, myStableChange)) {
                detach();
                return;
            }

            updateCurrentInfo();
        });
    }

    @RequiredUIAccess
    private void updateCurrentInfo() {
        if (myCurrentInfo == null) {
            myCurrentInfo = myStableChange;
        }
        String signature = myDetector.extractSignature(myCurrentInfo);
        ChangeInfo changeInfo = myDetector.createNextChangeInfo(signature, myCurrentInfo, myDelegate);
        if (changeInfo == null && myCurrentInfo != null) {
            myStableChange = myCurrentInfo;
        }
        updateMethodOffset();
        if (changeInfo != null) {
            updateMethodSignature(changeInfo);
        }
        myCurrentInfo = changeInfo;
    }

    @RequiredReadAction
    private void updateMethodOffset() {
        PsiElement method = myStableChange.getMethod();
        Document document = myEditor.getDocument();
        RangeMarker methodOffset = myMethodOffset;
        if (!method.isValid() || methodOffset != null && !myDocumentManager.isCommitted(document)) {
            return;
        }
        int offset = Math.min(method.getTextOffset(), document.getTextLength());
        if (methodOffset != null) {
            if (methodOffset.isValid() && methodOffset.getStartOffset() == offset) {
                return;
            }
            methodOffset.dispose();
        }
        myMethodOffset = document.createRangeMarker(offset, offset);
    }

    @RequiredUIAccess
    private void updateMethodSignature(ChangeInfo changeInfo) {
        List<TextRange> deleteRanges = new ArrayList<>();
        List<TextRange> newRanges = new ArrayList<>();
        String methodSignature = myDetector.getMethodSignaturePreview(changeInfo, deleteRanges, newRanges);

        Document previewDocument = myPreview.getDocument();
        MarkupModel markupModel = DocumentMarkupModel.forDocument(previewDocument, myProject, true);
        markupModel.removeAllHighlighters();
        CommandProcessor.getInstance().newCommand()
            .inWriteAction()
            .run(() -> previewDocument.replaceString(0, previewDocument.getTextLength(), methodSignature));
        for (TextRange range : deleteRanges) {
            markupModel.addRangeHighlighter(
                CodeInsightColors.DEPRECATED_ATTRIBUTES,
                range.getStartOffset(),
                range.getEndOffset(),
                HighlighterLayer.ADDITIONAL_SYNTAX,
                HighlighterTargetArea.EXACT_RANGE
            );
        }
        for (TextRange range : newRanges) {
            markupModel.addRangeHighlighter(
                CodeInsightColors.TODO_DEFAULT_ATTRIBUTES,
                range.getStartOffset(),
                range.getEndOffset(),
                HighlighterLayer.ADDITIONAL_SYNTAX,
                HighlighterTargetArea.EXACT_RANGE
            );
        }
        myPreview.setVisibleLength(methodSignature.length() + 1);
        if (myPopupTracker != null) {
            myPopupTracker.revalidate();
        }
    }

    @RequiredUIAccess
    private void showPopup() {
        CheckBox checkBox = CheckBox.create(RefactoringLocalize.delegationPanelDelegateViaOverloadingMethod());
        if (!UISettings.getShadowInstance().DISABLE_MNEMONICS_IN_CONTROLS) { // Or that won't be keyboard accessible at all
            checkBox.setFocusable(false);
        }
        checkBox.addValueListener(e -> {
            myDelegate = checkBox.getValue();
            updateCurrentInfo();
        });
        DockLayout content = DockLayout.create();
        content.top(Label.create(RefactoringLocalize.inplaceChangeSignaturePreviewLabel()));
        content.center(myPreview);
        updateMethodSignature(myStableChange);
        content.bottom(checkBox);
        content.paddingBuilder().verticalSet(Space.SMALL).horizontalSet(Space.MEDIUM).apply();
        myPopup = LightPopup.create(
            PopupOptions.builder()
                .position(PopupPosition.TOP)
                .arrow()
                .closeButton()
                .disableCancelOnClickOutside()
                .disableCancelOnEscape()
                .disableRequestFocus()
                .build()
        );
        myPopup.setContent(content);
        myEditor.getScrollingModel().scrollToCaret(ScrollType.MAKE_VISIBLE);
        updateMethodOffset();
        myPopupTracker = EditorPopupTracker.show(myEditor, myPopup, myEditor.getLineHeight(), this::recalculateLocation);
    }

    private @Nullable RelativePoint2D recalculateLocation() {
        RangeMarker methodOffset = myMethodOffset;
        if (methodOffset == null || !methodOffset.isValid()) {
            return null;
        }
        int offset = methodOffset.getStartOffset();
        Editor editor = myEditor;
        if (editor instanceof InjectedEditor injectedEditor) {
            if (injectedEditor.getDocument() instanceof DocumentWindow documentWindow) {
                offset = documentWindow.injectedToHost(offset);
            }
            editor = injectedEditor.getDelegate();
        }
        CaretPixelLocation location =
            editor instanceof CaretPixelLocationProvider provider ? provider.getOffsetPixelLocation(offset) : null;
        if (location == null) {
            return null;
        }
        return RelativePoint2D.of(editor.getContentUIComponent(), new Point2D(location.x(), location.y()));
    }

    @RequiredUIAccess
    public void detach() {
        myEditor.getDocument().removeDocumentListener(this);
        HighlightManager highlightManager = HighlightManager.getInstance(myProject);
        for (RangeHighlighter highlighter : myHighlighters) {
            highlightManager.removeSegmentHighlighter(myEditor, highlighter);
        }
        myHighlighters.clear();
        myPopup.close();
        EditorPopupTracker popupTracker = myPopupTracker;
        if (popupTracker != null) {
            Disposer.dispose(popupTracker);
        }
        RangeMarker methodOffset = myMethodOffset;
        if (methodOffset != null) {
            methodOffset.dispose();
            myMethodOffset = null;
        }
        myDetector = null;
        FinishMarkAction.finish(myProject, myEditor.getDocument(), myMarkAction);
        myEditor.putUserData(INPLACE_CHANGE_SIGNATURE, null);
    }

    @RequiredUIAccess
    public static void temporallyRevertChanges(
        TextRange signatureRange,
        Document document,
        String initialSignature,
        Project project
    ) {
        CommandProcessor.getInstance().newCommand()
            .project(project)
            .inWriteAction()
            .run(() -> {
                document.replaceString(signatureRange.getStartOffset(), signatureRange.getEndOffset(), initialSignature);
                PsiDocumentManager.getInstance(project).commitDocument(document);
            });
    }
}
