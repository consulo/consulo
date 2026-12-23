/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.introduce.inplace;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.Editor;
import consulo.codeEditor.ScrollType;
import consulo.codeEditor.SelectionModel;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.colorScheme.TextAttributesKey;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.document.util.TextRange;
import consulo.language.codeStyle.PostprocessReformattingAspect;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.editor.inject.EditorWindow;
import consulo.language.editor.refactoring.action.RefactoringActionHandler;
import consulo.language.editor.refactoring.event.RefactoringEventData;
import consulo.language.editor.refactoring.event.RefactoringEventListener;
import consulo.language.editor.refactoring.rename.inplace.InplaceRefactoring;
import consulo.language.editor.refactoring.rename.inplace.VariableInplaceRenamer;
import consulo.language.editor.template.TemplateManager;
import consulo.language.editor.template.TemplateState;
import consulo.language.editor.template.TextResult;
import consulo.language.editor.ui.EditorBox;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.*;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.ReadonlyStatusHandlerUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.undoRedo.CommandProcessor;
import consulo.undoRedo.StartMarkAction;
import consulo.util.dataholder.Key;
import consulo.util.lang.Pair;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.SequencedSet;

/**
 * @author anna
 * @since 2011-03-15
 */
public abstract class AbstractInplaceIntroducer<V extends PsiNameIdentifierOwner, E extends PsiElement> extends InplaceVariableIntroducer<E> {
    protected V myLocalVariable;
    protected RangeMarker myLocalMarker;

    protected final String myExprText;
    private final String myLocalName;

    public static final Key<AbstractInplaceIntroducer<?, ?>> ACTIVE_INTRODUCE = Key.create("ACTIVE_INTRODUCE");

    private @Nullable EditorBox myPreview;
    private final Component myPreviewComponent;

    private @Nullable DocumentListener myDocumentAdapter;
    protected final VerticalLayout myWholePanel;
    protected boolean myFinished = false;

    @RequiredUIAccess
    public AbstractInplaceIntroducer(
        Project project,
        Editor editor,
        @Nullable E expr,
        @Nullable V localVariable,
        E[] occurrences,
        String title,
        FileType languageFileType
    ) {
        super(null, editor, project, title, occurrences, expr);
        myLocalVariable = localVariable;
        if (localVariable != null) {
            PsiElement nameIdentifier = localVariable.getNameIdentifier();
            if (nameIdentifier != null) {
                myLocalMarker = createMarker(nameIdentifier);
            }
        }
        else {
            myLocalMarker = null;
        }
        myExprText = getExpressionText(expr);
        myLocalName = localVariable != null ? localVariable.getName() : null;

        EditorBox preview = createPreviewComponent(project, languageFileType);
        myPreview = preview;
        DockLayout previewComponent = DockLayout.create();
        previewComponent.center(preview);
        previewComponent.paddingBuilder()
            .topSet(Space.X_SMALL)
            .leftSet(Space.X_SMALL)
            .bottomSet(Space.MEDIUM)
            .rightSet(Space.X_SMALL)
            .apply();
        myPreviewComponent = previewComponent;

        // the rows bring their own room, as the preview does with its padding: a gap between them would add to it
        myWholePanel = VerticalLayout.create(Space.NONE);

        showDialogAdvertisement(getActionName());
    }

    @RequiredReadAction
    protected @Nullable String getExpressionText(E expr) {
        return expr != null ? expr.getText() : null;
    }

    @RequiredUIAccess
    protected final void setPreviewText(String text) {
        EditorBox preview = myPreview;
        if (preview == null) {
            return; //already disposed
        }
        Document document = preview.getDocument();
        Application.get().runWriteAction(() -> document.replaceString(0, document.getTextLength(), text));
        preview.setVisibleLength(text.length() + 1);
    }

    protected final Component getPreviewComponent() {
        return myPreviewComponent;
    }

    protected final @Nullable Editor getPreviewEditor() {
        EditorBox preview = myPreview;
        return preview != null ? preview.getEditor() : null;
    }

    /**
     * The template runs in the top level editor, also when the refactoring was started in an injected fragment.
     */
    private @Nullable TemplateState getTemplateState() {
        return TemplateManager.getInstance(myProject).getTemplateState(EditorWindow.getTopLevelEditor(myEditor));
    }

    protected final @Nullable Document getPreviewDocument() {
        EditorBox preview = myPreview;
        return preview != null ? preview.getDocument() : null;
    }

    @Override
    @RequiredUIAccess
    protected StartMarkAction startRename() throws StartMarkAction.AlreadyStartedException {
        return StartMarkAction.start(myEditor.getDocument(), myProject, getCommandName());
    }

    /**
     * Returns ID of the action the shortcut of which is used to show the non-in-place refactoring dialog.
     *
     * @return action ID
     */
    protected abstract @Nullable String getActionName();

    /**
     * Creates an initial version of the declaration for the introduced element. Note that this method is not called in a write action
     * and most likely needs to create one itself.
     *
     * @param replaceAll whether all occurrences are going to be replaced
     * @param names      the suggested names for the declaration
     * @return the declaration
     */
    protected abstract @Nullable V createFieldToStartTemplateOn(boolean replaceAll, String[] names);

    /**
     * Returns the suggested names for the introduced element.
     *
     * @param replaceAll whether all occurrences are going to be replaced
     * @param variable   introduced element declaration, if already created.
     * @return the suggested names
     */
    protected abstract String[] suggestNames(boolean replaceAll, @Nullable V variable);

    protected abstract void performIntroduce();

    protected void performPostIntroduceTasks() {
    }

    public abstract boolean isReplaceAllOccurrences();

    public abstract void setReplaceAllOccurrences(boolean allOccurrences);

    @Override
    protected abstract @Nullable Component getComponent();

    protected abstract void saveSettings(V variable);

    @Override
    @RequiredReadAction
    protected abstract V getVariable();

    public abstract E restoreExpression(PsiFile containingFile, V variable, RangeMarker marker, String exprText);

    /**
     * Begins the in-place refactoring operation.
     *
     * @return true if the in-place refactoring was successfully started, false if it failed to start and a dialog should be shown instead.
     */
    @RequiredUIAccess
    public boolean startInplaceIntroduceTemplate() {
        boolean replaceAllOccurrences = isReplaceAllOccurrences();
        return CommandProcessor.getInstance().<Boolean>newCommand()
            .project(myProject)
            .name(LocalizeValue.ofNullable(getCommandName()))
            .groupId(getCommandName())
            .compute(() -> {
                String[] names = suggestNames(replaceAllOccurrences, getLocalVariable());
                boolean started = false;
                try {
                    V variable = createFieldToStartTemplateOn(replaceAllOccurrences, names);
                    if (variable != null) {
                        int caretOffset = getCaretOffset();
                        myEditor.getCaretModel().moveToOffset(caretOffset);
                        myEditor.getScrollingModel().scrollToCaret(ScrollType.MAKE_VISIBLE);

                        SequencedSet<String> nameSuggestions = new LinkedHashSet<>();
                        nameSuggestions.add(variable.getName());
                        nameSuggestions.addAll(Arrays.asList(names));
                        initOccurrencesMarkers();
                        setElementToRename(variable);
                        updateTitle(getVariable());
                        started = AbstractInplaceIntroducer.super.performInplaceRefactoring(nameSuggestions);
                        TemplateState state = getTemplateState();
                        if (started && state != null && !state.isFinished()) {
                            myDocumentAdapter = new DocumentListener() {
                                @Override
                                public void documentChanged(DocumentEvent e) {
                                    if (myPreview == null) {
                                        return;
                                    }
                                    TemplateState templateState = getTemplateState();
                                    if (templateState != null) {
                                        TextResult value = templateState.getVariableValue(InplaceRefactoring.PRIMARY_VARIABLE_NAME);
                                        if (value != null) {
                                            updateTitle(getVariable(), value.getText());
                                        }
                                    }
                                }
                            };
                            myEditor.getDocument().addDocumentListener(myDocumentAdapter);
                            updateTitle(getVariable());
                            if (getTemplateState() != null) {
                                myEditor.putUserData(ACTIVE_INTRODUCE, AbstractInplaceIntroducer.this);
                            }
                        }
                    }
                    return started;
                }
                finally {
                    if (!started) {
                        finish(true);
                    }
                }
            });
    }

    protected int getCaretOffset() {
        RangeMarker r;
        if (myLocalMarker != null) {
            PsiReference reference = myExpr != null ? myExpr.getReference() : null;
            if (reference != null && reference.resolve() == myLocalVariable) {
                r = myExprMarker;
            }
            else {
                r = myLocalMarker;
            }
        }
        else {
            r = myExprMarker;
        }
        return r != null ? r.getStartOffset() : 0;
    }

    @RequiredUIAccess
    protected void updateTitle(@Nullable V variable, String value) {
        if (variable == null) {
            return;
        }

        String variableText = variable.getText();
        PsiElement identifier = variable.getNameIdentifier();
        if (identifier != null) {
            int startOffsetInParent = identifier.getStartOffsetInParent();
            setPreviewText(
                variableText.substring(0, startOffsetInParent) + value +
                    variableText.substring(startOffsetInParent + identifier.getTextLength())
            );
        }
        else {
            setPreviewText(variableText.replaceFirst(variable.getName(), value));
        }
        revalidate();
    }

    @RequiredUIAccess
    protected void updateTitle(@Nullable V variable) {
        if (variable == null) {
            return;
        }
        setPreviewText(variable.getText());
        revalidate();
    }

    @RequiredUIAccess
    protected void revalidate() {
        if (myBalloonTracker != null) {
            myBalloonTracker.revalidate();
        }
    }

    private @Nullable RangeMarker mySelectedRange = null;
    /**
     * The selection inside the name, counted from the start of the name: what is left to go by when the restart rewrote the
     * text around {@link #mySelectedRange}.
     */
    private @Nullable TextRange mySelectedInName = null;
    private boolean myShouldSelect = true;

    @Override
    protected boolean shouldSelectAll() {
        return myShouldSelect;
    }

    @RequiredUIAccess
    public void restartInplaceIntroduceTemplate() {
        CommandProcessor.getInstance().newCommand()
            .project(myProject)
            .name(LocalizeValue.ofNullable(getCommandName()))
            .groupId(getCommandName())
            .run(() -> {
                TemplateState templateState = getTemplateState();
                if (templateState != null) {
                    myEditor.putUserData(INTRODUCE_RESTART, true);
                    try {
                        SelectionModel selectionModel = myEditor.getSelectionModel();
                        if (selectionModel.hasSelection()) {
                            mySelectedRange = myEditor.getDocument()
                                .createRangeMarker(selectionModel.getSelectionStart(), selectionModel.getSelectionEnd());
                            mySelectedRange.setGreedyToRight(true);
                            mySelectedRange.setGreedyToLeft(true);
                        }
                        else {
                            mySelectedRange = null;
                        }
                        TextRange range = templateState.getCurrentVariableRange();
                        mySelectedInName = selectedInName(selectionModel, range);
                        if (range != null) {
                            TextResult inputText = templateState.getVariableValue(PRIMARY_VARIABLE_NAME);
                            String inputName = inputText != null ? inputText.getText() : null;
                            V variable = getVariable();
                            if (inputName == null || variable == null || !isIdentifier(inputName, variable.getLanguage())) {
                                String[] names = suggestNames(isReplaceAllOccurrences(), getLocalVariable());
                                Application.get().runWriteAction(
                                    () -> myEditor.getDocument().replaceString(range.getStartOffset(), range.getEndOffset(), names[0])
                                );
                            }
                        }
                        templateState.gotoEnd(true);
                        try {
                            myShouldSelect = false;
                            startInplaceIntroduceTemplate();
                        }
                        finally {
                            if (mySelectedRange != null) {
                                mySelectedRange.dispose();
                                mySelectedRange = null;
                            }
                            mySelectedInName = null;
                            myShouldSelect = true;
                        }
                    }
                    finally {
                        myEditor.putUserData(INTRODUCE_RESTART, false);
                    }
                }
                updateTitle(getVariable());
            });
    }

    @Override
    protected void restoreSelection() {
        if (!shouldSelectAll()) {
            RangeMarker selectedRange = mySelectedRange;
            // the restart rewrites the text: a selection which did not come through it as a part of the template is dropped
            if (selectedRange != null && selectedRange.isValid() && isInTemplate(selectedRange.getTextRange())) {
                VariableInplaceRenamer.restoreSelection(myEditor, selectedRange.getTextRange());
            }
            else if (!restoreSelectionInName()) {
                myEditor.getSelectionModel().removeSelection();
            }
        }
    }

    private @Nullable TextRange selectedInName(SelectionModel selectionModel, @Nullable TextRange nameRange) {
        if (nameRange == null || !selectionModel.hasSelection() || myEditor instanceof EditorWindow) {
            return null;
        }
        TextRange selection = new TextRange(selectionModel.getSelectionStart(), selectionModel.getSelectionEnd());
        return nameRange.contains(selection) ? selection.shiftLeft(nameRange.getStartOffset()) : null;
    }

    private boolean restoreSelectionInName() {
        TextRange selectedInName = mySelectedInName;
        TemplateState templateState = getTemplateState();
        TextRange nameRange = templateState != null ? templateState.getCurrentVariableRange() : null;
        if (selectedInName == null || nameRange == null) {
            return false;
        }
        TextRange selection = selectedInName.shiftRight(nameRange.getStartOffset()).intersection(nameRange);
        if (selection == null || selection.isEmpty()) {
            return false;
        }
        myEditor.getCaretModel().moveToOffset(selection.getEndOffset());
        myEditor.getSelectionModel().setSelection(selection.getStartOffset(), selection.getEndOffset());
        return true;
    }

    private boolean isInTemplate(TextRange range) {
        TemplateState templateState = getTemplateState();
        if (templateState == null) {
            return false;
        }
        TextRange hostRange = myEditor instanceof EditorWindow editorWindow
            ? InjectedLanguageManager.getInstance(myProject).injectedToHost(editorWindow.getInjectedFile(), range)
            : range;
        for (int i = 0; i < templateState.getSegmentsCount(); i++) {
            if (templateState.getSegmentRange(i).intersection(hostRange) != null) {
                return true;
            }
        }
        return false;
    }

    public String getInputName() {
        return myInsertedName;
    }

    @Override
    @RequiredUIAccess
    public void finish(boolean success) {
        myFinished = true;
        myEditor.putUserData(ACTIVE_INTRODUCE, null);
        if (myDocumentAdapter != null) {
            myEditor.getDocument().removeDocumentListener(myDocumentAdapter);
        }
        if (myBalloon == null) {
            releaseIfNotRestart();
        }
        super.finish(success);
        if (success) {
            PsiDocumentManager.getInstance(myProject).commitAllDocuments();
            V variable = getVariable();
            if (variable == null) {
                return;
            }
            restoreState(variable);
        }
    }

    @Override
    protected void releaseResources() {
        super.releaseResources();
        myPreview = null;
    }

    @Override
    @RequiredReadAction
    protected void addReferenceAtCaret(Collection<PsiReference> refs) {
        V variable = getLocalVariable();
        if (variable != null) {
            for (PsiReference reference : ReferencesSearch.search(variable)) {
                refs.add(reference);
            }
        }
        else {
            refs.clear();
        }
    }

    @Override
    @RequiredReadAction
    protected void collectAdditionalElementsToRename(List<Pair<PsiElement, TextRange>> stringUsages) {
        if (isReplaceAllOccurrences()) {
            for (E expression : getOccurrences()) {
                LOG.assertTrue(expression.isValid(), expression.getText());
                stringUsages.add(Pair.<PsiElement, TextRange>create(expression, new TextRange(0, expression.getTextLength())));
            }
        }
        else if (getExpr() != null) {
            correctExpression();
            E expr = getExpr();
            LOG.assertTrue(expr.isValid(), expr.getText());
            stringUsages.add(Pair.<PsiElement, TextRange>create(expr, new TextRange(0, expr.getTextLength())));
        }

        V localVariable = getLocalVariable();
        if (localVariable != null) {
            PsiElement nameIdentifier = localVariable.getNameIdentifier();
            if (nameIdentifier != null) {
                int length = nameIdentifier.getTextLength();
                stringUsages.add(Pair.<PsiElement, TextRange>create(nameIdentifier, new TextRange(0, length)));
            }
        }
    }

    protected void correctExpression() {
    }

    @Override
    @RequiredUIAccess
    protected void addHighlights(
        Map<TextRange, TextAttributesKey> ranges,
        Editor editor,
        Collection<RangeHighlighter> highlighters,
        HighlightManager highlightManager
    ) {
        TextAttributesKey attributesKey = EditorColors.SEARCH_RESULT_ATTRIBUTES;
        V variable = getVariable();
        if (variable != null) {
            String name = variable.getName();
            LOG.assertTrue(name != null, variable);
            int variableNameLength = name.length();
            if (isReplaceAllOccurrences()) {
                for (RangeMarker marker : getOccurrenceMarkers()) {
                    int startOffset = adjustHighlightsStartOffset(marker.getStartOffset());
                    highlightManager.addOccurrenceHighlight(
                        editor,
                        startOffset,
                        startOffset + variableNameLength,
                        attributesKey,
                        0,
                        highlighters
                    );
                }
            }
            else if (getExpr() != null) {
                int startOffset = adjustHighlightsStartOffset(getExprMarker().getStartOffset());
                highlightManager.addOccurrenceHighlight(
                    editor,
                    startOffset,
                    startOffset + variableNameLength,
                    attributesKey,
                    0,
                    highlighters
                );
            }
        }

        for (RangeHighlighter highlighter : highlighters) {
            highlighter.setGreedyToLeft(true);
            highlighter.setGreedyToRight(true);
        }
    }

    protected int adjustHighlightsStartOffset(int offset) {
        return offset;
    }

    @RequiredUIAccess
    protected void restoreState(V psiField) {
        if (!ReadonlyStatusHandlerUtil.ensureDocumentWritable(myProject, EditorWindow.getTopLevelEditor(myEditor).getDocument())) {
            return;
        }
        PostprocessReformattingAspect.getInstance(myProject).disablePostprocessFormattingInside(
            () -> Application.get().runWriteAction(() -> doRestoreState(psiField))
        );
    }

    @RequiredUIAccess
    private void doRestoreState(V psiField) {
        PsiFile containingFile = psiField.getContainingFile();
        RangeMarker exprMarker = getExprMarker();
        if (exprMarker != null) {
            myExpr = restoreExpression(containingFile, psiField, exprMarker, myExprText);
        }

        if (myLocalMarker != null) {
            PsiElement refVariableElement = containingFile.findElementAt(myLocalMarker.getStartOffset());
            if (refVariableElement != null) {
                PsiElement parent = refVariableElement.getParent();
                if (parent instanceof PsiNamedElement namedElement) {
                    namedElement.setName(myLocalName);
                }
            }

            V localVariable = getLocalVariable();
            if (localVariable != null && localVariable.isPhysical()) {
                myLocalVariable = localVariable;
                PsiElement nameIdentifier = localVariable.getNameIdentifier();
                if (nameIdentifier != null) {
                    myLocalMarker = createMarker(nameIdentifier);
                }
            }
        }
        List<RangeMarker> occurrenceMarkers = getOccurrenceMarkers();
        for (int i = 0; i < occurrenceMarkers.size(); i++) {
            RangeMarker marker = occurrenceMarkers.get(i);
            if (getExprMarker() != null && marker.getStartOffset() == getExprMarker().getStartOffset() && myExpr != null) {
                myOccurrences[i] = myExpr;
                continue;
            }
            E psiExpression =
                restoreExpression(containingFile, psiField, marker, getLocalVariable() != null ? myLocalName : myExprText);
            if (psiExpression != null) {
                myOccurrences[i] = psiExpression;
            }
        }

        if (myExpr != null && myExpr.isPhysical()) {
            myExprMarker = createMarker(myExpr);
        }
        myOccurrenceMarkers = null;
        deleteTemplateField(psiField);
    }

    protected void deleteTemplateField(V psiField) {
        if (psiField.isValid()) {
            psiField.delete();
        }
    }

    @Override
    @RequiredUIAccess
    protected boolean performRefactoring() {
        if (!ensureValid()) {
            return false;
        }
        CommandProcessor.getInstance().newCommand()
            .project(myProject)
            .name(LocalizeValue.ofNullable(getCommandName()))
            .groupId(getCommandName())
            .run(() -> {
                String refactoringId = getRefactoringId();
                if (refactoringId != null) {
                    RefactoringEventData beforeData = new RefactoringEventData();
                    V localVariable = getLocalVariable();
                    if (localVariable != null) {
                        beforeData.addElement(localVariable);
                    }
                    else {
                        E beforeExpr = getBeforeExpr();
                        if (beforeExpr != null) {
                            beforeData.addElement(beforeExpr);
                        }
                    }
                    myProject.getMessageBus().syncPublisher(RefactoringEventListener.class).refactoringStarted(refactoringId, beforeData);
                }
                performIntroduce();
            });

        V variable = getVariable();
        if (variable != null) {
            saveSettings(variable);
        }
        return false;
    }

    protected E getBeforeExpr() {
        return getExpr();
    }

    @RequiredUIAccess
    protected boolean ensureValid() {
        String newName = getInputName();
        if (getLocalVariable() == null && myExpr == null
            || newName == null
            || getLocalVariable() != null && !getLocalVariable().isValid()
            || myExpr != null && !myExpr.isValid()) {
            super.moveOffsetAfter(false);
            return false;
        }
        if (getLocalVariable() != null) {
            CommandProcessor.getInstance().newCommand()
                .project(myProject)
                .name(LocalizeValue.ofNullable(getCommandName()))
                .groupId(getCommandName())
                .inWriteAction()
                .compute(() -> getLocalVariable().setName(myLocalName));
        }

        if (!isIdentifier(newName, myExpr != null ? myExpr.getLanguage() : getLocalVariable().getLanguage())) {
            return false;
        }
        return true;
    }

    @Override
    @RequiredReadAction
    protected void moveOffsetAfter(boolean success) {
        if (getLocalVariable() != null && getLocalVariable().isValid()) {
            myEditor.getCaretModel().moveToOffset(getLocalVariable().getTextOffset());
            myEditor.getScrollingModel().scrollToCaret(ScrollType.MAKE_VISIBLE);
        }
        else if (getExprMarker() != null) {
            RangeMarker exprMarker = getExprMarker();
            if (exprMarker.isValid()) {
                myEditor.getCaretModel().moveToOffset(exprMarker.getStartOffset());
                myEditor.getScrollingModel().scrollToCaret(ScrollType.MAKE_VISIBLE);
            }
        }
        super.moveOffsetAfter(success);
        if (myLocalMarker != null && !isRestart()) {
            myLocalMarker.dispose();
        }
        if (success) {
            performPostIntroduceTasks();
            String refactoringId = getRefactoringId();
            if (refactoringId != null) {
                RefactoringEventData afterData = new RefactoringEventData();
                afterData.addElement(getVariable());
                myProject.getMessageBus().syncPublisher(RefactoringEventListener.class).refactoringDone(refactoringId, afterData);
            }
        }
    }

    protected @Nullable String getRefactoringId() {
        return null;
    }

    @Override
    @RequiredReadAction
    protected boolean startsOnTheSameElement(RefactoringActionHandler handler, PsiElement element) {
        return super.startsOnTheSameElement(handler, element) || getLocalVariable() == element;
    }

    @RequiredReadAction
    @SuppressWarnings("unchecked")
    public V getLocalVariable() {
        if (myLocalVariable != null && myLocalVariable.isValid()) {
            return myLocalVariable;
        }
        if (myLocalMarker != null) {
            V variable = getVariable();
            PsiFile containingFile;
            if (variable != null) {
                containingFile = variable.getContainingFile();
            }
            else {
                containingFile = PsiDocumentManager.getInstance(myProject).getPsiFile(myEditor.getDocument());
            }
            PsiNameIdentifierOwner identifierOwner = PsiTreeUtil.getParentOfType(
                containingFile.findElementAt(myLocalMarker.getStartOffset()),
                PsiNameIdentifierOwner.class,
                false
            );
            return identifierOwner != null && identifierOwner.getClass() == myLocalVariable.getClass() ? (V)identifierOwner : null;

        }
        return myLocalVariable;
    }

    @Override
    @RequiredUIAccess
    protected void showBalloon() {
        if (myFinished) {
            return;
        }
        super.showBalloon();
    }

    public boolean startsOnTheSameElement(E expr, V localVariable) {
        if (myExprMarker != null && myExprMarker.isValid() && expr != null && myExprMarker.getStartOffset() == expr.getTextOffset()) {
            return true;
        }

        if (myLocalMarker != null && myLocalMarker.isValid() && localVariable != null
            && myLocalMarker.getStartOffset() == localVariable.getTextOffset()) {
            return true;
        }
        return isRestart();
    }

    public static @Nullable AbstractInplaceIntroducer<?, ?> getActiveIntroducer(@Nullable Editor editor) {
        if (editor == null) {
            return null;
        }
        return editor.getUserData(ACTIVE_INTRODUCE);
    }
}
