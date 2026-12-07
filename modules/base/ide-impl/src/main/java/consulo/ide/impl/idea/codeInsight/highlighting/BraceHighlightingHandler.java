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
package consulo.ide.impl.idea.codeInsight.highlighting;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ReadAction;
import consulo.application.impl.internal.IdeaModalityState;
import consulo.codeEditor.*;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.MarkupModelEx;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.document.Document;
import consulo.document.internal.DocumentEx;
import consulo.document.util.TextRange;
import consulo.fileEditor.FileEditorManager;
import consulo.language.editor.CodeInsightSettings;
import consulo.language.editor.action.BraceHighlightingAndNavigationContext;
import consulo.language.editor.action.BraceMatchingUtil;
import consulo.language.editor.inject.EditorWindow;
import consulo.language.editor.inject.InjectedEditorManager;
import consulo.language.editor.ui.internal.EditorFragmentComponent;
import consulo.language.editor.util.PsiUtilBase;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.plain.PlainTextFileType;
import consulo.language.plain.psi.PsiPlainTextFile;
import consulo.language.psi.*;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.awt.hint.LightweightHint;
import consulo.ui.ex.awt.util.Alarm;
import consulo.ui.util.ColorValueUtil;
import consulo.util.dataholder.Key;
import consulo.util.lang.CharArrayUtil;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * @author mike
 * @since 2002-09-27
 */
public class BraceHighlightingHandler {
    private static final Key<List<RangeHighlighter>> BRACE_HIGHLIGHTERS_IN_EDITOR_VIEW_KEY =
        Key.create("BraceHighlighter.BRACE_HIGHLIGHTERS_IN_EDITOR_VIEW_KEY");
    private static final Key<RangeHighlighter> LINE_MARKER_IN_EDITOR_KEY = Key.create("BraceHighlighter.LINE_MARKER_IN_EDITOR_KEY");
    private static final Key<LightweightHint> HINT_IN_EDITOR_KEY = Key.create("BraceHighlighter.HINT_IN_EDITOR_KEY");

    private final Project myProject;
    
    private final Editor myEditor;
    private final Alarm myAlarm;

    private final DocumentEx myDocument;
    private final PsiFile myPsiFile;
    private final CodeInsightSettings myCodeInsightSettings;

    private BraceHighlightingHandler(Project project, Editor editor, Alarm alarm, PsiFile psiFile) {
        myProject = project;

        myEditor = editor;
        myAlarm = alarm;
        myDocument = (DocumentEx)myEditor.getDocument();

        myPsiFile = psiFile;
        myCodeInsightSettings = CodeInsightSettings.getInstance();
    }

    @RequiredUIAccess
    static void lookForInjectedAndMatchBracesInOtherThread(
        Editor editor,
        Alarm alarm,
        Consumer<BraceHighlightingHandler> processor
    ) {
        UIAccess.assertIsUIThread();
        if (!isValidEditor(editor)) {
            return;
        }
        Caret caret = editor.getCaretModel().getCurrentCaret();
        int offset = caret.getOffset();
        int languageOffset = offset == caret.getSelectionEnd() ? caret.getSelectionStart() : offset;
        Project project = editor.getProject();
        Document document = editor.getDocument();
        // finding the file at the caret loads the tree of the file, it must not be done on the UI thread
        ReadAction.nonBlocking(() -> {
                if (!isValidEditor(editor)) {
                    return null;
                }
                PsiFile psiFile = getPsiFileAtOffset(project, document, languageOffset);
                if (psiFile instanceof PsiBinaryFile || !isValidFile(psiFile)) {
                    return null;
                }
                return getInjectedFileIfAny(editor, project, offset, psiFile, alarm);
            })
            .expireWhen(() -> !isValidEditor(editor))
            .coalesceBy(BraceHighlightingHandler.class, editor)
            .finishOnUiThread(
                app -> app.getModalityStateForComponent(editor.getComponent()),
                injected -> {
                    if (isValidEditor(editor) && isValidFile(injected)) {
                        Editor newEditor = InjectedEditorManager.getInstance(project).getInjectedEditorForInjectedFile(editor, injected);
                        BraceHighlightingHandler handler = new BraceHighlightingHandler(project, newEditor, alarm, injected);
                        processor.accept(handler);
                    }
                }
            )
            .submitDefault();
    }

    /**
     * The file at the offset: the file of the document, or the file of another language which the offset is inside of
     */
    @RequiredReadAction
    private static @Nullable PsiFile getPsiFileAtOffset(Project project, Document document, int offset) {
        PsiFile file = PsiDocumentManager.getInstance(project).getPsiFile(document);
        if (file == null || !file.isValid()) {
            return null;
        }
        if (offset < 0 || offset > file.getTextLength()) {
            return file;
        }
        if (PsiUtilCore.getLanguageAtOffset(file, offset) == file.getLanguage()) {
            return file;
        }
        return PsiUtilBase.getPsiFileAtOffset(file, offset);
    }

    @RequiredReadAction
    private static boolean isValidFile(@Nullable PsiFile file) {
        return file != null && file.isValid() && !file.getProject().isDisposed();
    }

    public static boolean isValidEditor(Editor editor) {
        Project editorProject = editor.getProject();
        return editorProject != null && !editorProject.isDisposed() && !editor.isDisposed() && editor.isShowing() && !editor.isViewer();
    }

    
    private static PsiFile getInjectedFileIfAny(
        Editor editor,
        Project project,
        int offset,
        PsiFile psiFile,
        Alarm alarm
    ) {
        Document document = editor.getDocument();
        // when document is committed, try to highlight braces in injected lang - it's fast
        if (PsiDocumentManager.getInstance(project).isCommitted(document)) {
            PsiElement injectedElement =
                InjectedLanguageManager.getInstance(psiFile.getProject()).findInjectedElementAt(psiFile, offset);
            if (injectedElement != null /*&& !(injectedElement instanceof PsiWhiteSpace)*/) {
                PsiFile injected = injectedElement.getContainingFile();
                if (injected != null) {
                    return injected;
                }
            }
        }
        else {
            PsiDocumentManager.getInstance(project).performForCommittedDocument(document, () -> {
                if (!project.isDisposed() && !editor.isDisposed()) {
                    BackgroundHighlighter.updateBraces(editor, alarm);
                }
            });
        }
        return psiFile;
    }

    @RequiredUIAccess
    void updateBraces() {
        UIAccess.assertIsUIThread();

        if (myPsiFile == null || !myPsiFile.isValid()) {
            return;
        }

        clearBraceHighlighters();

        if (!myCodeInsightSettings.HIGHLIGHT_BRACES) {
            return;
        }

        if (myEditor.getSelectionModel().hasSelection()) {
            return;
        }

        if (myEditor.getSoftWrapModel().isInsideOrBeforeSoftWrap(myEditor.getCaretModel().getVisualPosition())) {
            return;
        }

        int offset = myEditor.getCaretModel().getOffset();
        CharSequence chars = myEditor.getDocument().getCharsSequence();

        myAlarm.cancelAllRequests();

        BraceHighlightingAndNavigationContext context = BraceMatchingUtil.computeHighlightingAndNavigationContext(myEditor, myPsiFile);
        if (context != null) {
            doHighlight(context.currentBraceOffset(), context.isCaretAfterBrace());
            offset = context.currentBraceOffset();
        }
        else if (offset > 0 && offset < chars.length()) {
            // There is a possible case that there are paired braces nearby the caret position and the document contains only white
            // space symbols between them. We want to highlight such braces as well.
            // Example:
            //     public void test() { <caret>
            //     }
            char c = chars.charAt(offset);
            boolean searchForward = c != '\n';

            // Try to find matched brace backwards.
            int backwardNonSpaceEndOffset = CharArrayUtil.shiftBackward(chars, offset - 1, "\t ") + 1;
            if (backwardNonSpaceEndOffset > 0 && backwardNonSpaceEndOffset < offset) {
                context = BraceMatchingUtil.computeHighlightingAndNavigationContext(myEditor, myPsiFile, backwardNonSpaceEndOffset);
                if (context != null) {
                    doHighlight(context.currentBraceOffset(), true);
                    offset = context.currentBraceOffset();
                    searchForward = false;
                }
            }

            // try to find matched brace forward.
            if (searchForward) {
                int nextNonSpaceCharOffset = CharArrayUtil.shiftForward(chars, offset, "\t ");
                if (nextNonSpaceCharOffset > offset) {
                    context = BraceMatchingUtil.computeHighlightingAndNavigationContext(myEditor, myPsiFile, nextNonSpaceCharOffset);
                    if (context != null) {
                        doHighlight(context.currentBraceOffset(), true);
                        offset = context.currentBraceOffset();
                    }
                }
            }
        }

        //highlight scope
        if (!myCodeInsightSettings.HIGHLIGHT_SCOPE) {
            removeLineMarkers();
            return;
        }

        int _offset = offset;
        myAlarm.addRequest(
            () -> {
                if (!myProject.isDisposed() && !myEditor.isDisposed()) {
                    highlightScope(_offset);
                }
            },
            300
        );
    }

    
    private FileType getFileTypeByOffset(int offset) {
        return PsiUtilBase.getPsiFileAtOffset(myPsiFile, offset).getFileType();
    }

    
    @RequiredReadAction
    private EditorHighlighter getEditorHighlighter() {
        return BraceMatchingUtil.getLazyParsableHighlighterIfAny(myProject, myEditor, myPsiFile);
    }

    @RequiredUIAccess
    private void highlightScope(int offset) {
        if (!myPsiFile.isValid()) {
            return;
        }
        if (myEditor.getFoldingModel().isOffsetCollapsed(offset)) {
            return;
        }
        if (myEditor.getDocument().getTextLength() <= offset) {
            return;
        }

        HighlighterIterator iterator = getEditorHighlighter().createIterator(offset);
        CharSequence chars = myDocument.getCharsSequence();

        FileType fileType = getFileTypeByOffset(offset);

        if (BraceMatchingUtil.isStructuralBraceToken(fileType, iterator, chars) &&
            (BraceMatchingUtil.isRBraceToken(iterator, chars, fileType) ||
                BraceMatchingUtil.isLBraceToken(iterator, chars, fileType))) {
            return;
        }

        if (!BraceMatchingUtil.findStructuralLeftBrace(fileType, iterator, chars)) {
            removeLineMarkers();
            return;
        }

        highlightLeftBrace(iterator, true, fileType);
    }

    /**
     * Highlighting braces at {@code offset}
     *
     * @param isAdjustedPosition true mean s that {@code offset} been adjusted, e.g. spaces been skipped before or after caret position
     */
    @RequiredUIAccess
    private void doHighlight(int offset, boolean isAdjustedPosition) {
        if (myEditor.getFoldingModel().isOffsetCollapsed(offset)) {
            return;
        }

        HighlighterIterator iterator = getEditorHighlighter().createIterator(offset);
        CharSequence chars = myDocument.getCharsSequence();
        FileType fileType = getFileTypeByOffset(offset);
        if (BraceMatchingUtil.isLBraceToken(iterator, chars, fileType)) {
            highlightLeftBrace(iterator, false, fileType);

            if (offset > 0 && !isAdjustedPosition && !myEditor.getSettings().isBlockCursor()) {
                iterator = getEditorHighlighter().createIterator(offset - 1);
                if (BraceMatchingUtil.isRBraceToken(iterator, chars, fileType)) {
                    highlightRightBrace(iterator, fileType);
                }
            }
        }
        else if (BraceMatchingUtil.isRBraceToken(iterator, chars, fileType)) {
            highlightRightBrace(iterator, fileType);
        }
    }

    @RequiredUIAccess
    private void highlightRightBrace(HighlighterIterator iterator, FileType fileType) {
        TextRange brace1 = TextRange.create(iterator.getStart(), iterator.getEnd());

        boolean matched = BraceMatchingUtil.matchBrace(myDocument.getCharsSequence(), fileType, iterator, false);

        TextRange brace2 = iterator.atEnd() ? null : TextRange.create(iterator.getStart(), iterator.getEnd());

        highlightBraces(brace2, brace1, matched, false, fileType);
    }

    @RequiredUIAccess
    private void highlightLeftBrace(HighlighterIterator iterator, boolean scopeHighlighting, FileType fileType) {
        TextRange brace1Start = TextRange.create(iterator.getStart(), iterator.getEnd());
        boolean matched = BraceMatchingUtil.matchBrace(myDocument.getCharsSequence(), fileType, iterator, true);

        TextRange brace2End = iterator.atEnd() ? null : TextRange.create(iterator.getStart(), iterator.getEnd());

        highlightBraces(brace1Start, brace2End, matched, scopeHighlighting, fileType);
    }

    @RequiredUIAccess
    private void highlightBraces(
        @Nullable TextRange lBrace,
        @Nullable TextRange rBrace,
        boolean matched,
        boolean scopeHighlighting,
        FileType fileType
    ) {
        if (!matched && fileType == PlainTextFileType.INSTANCE) {
            return;
        }

        EditorColorsScheme scheme = myEditor.getColorsScheme();
        TextAttributes attributes = matched
            ? scheme.getAttributes(CodeInsightColors.MATCHED_BRACE_ATTRIBUTES)
            : scheme.getAttributes(CodeInsightColors.UNMATCHED_BRACE_ATTRIBUTES);

        if (rBrace != null && !scopeHighlighting) {
            highlightBrace(rBrace, matched);
        }

        if (lBrace != null && !scopeHighlighting) {
            highlightBrace(lBrace, matched);
        }

        FileEditorManager fileEditorManager = FileEditorManager.getInstance(myProject); // null in default project
        if (fileEditorManager == null || !myEditor.equals(fileEditorManager.getSelectedTextEditor())) {
            return;
        }

        if (lBrace != null && rBrace != null) {
            int startLine = myEditor.offsetToLogicalPosition(lBrace.getStartOffset()).line;
            int endLine = myEditor.offsetToLogicalPosition(rBrace.getEndOffset()).line;
            if (endLine - startLine > 0) {
                @RequiredUIAccess
                Runnable runnable = () -> {
                    if (myProject.isDisposed() || myEditor.isDisposed()) {
                        return;
                    }
                    ColorValue color = attributes.getBackgroundColor();
                    if (color == null) {
                        return;
                    }
                    color = ColorValueUtil.isDark(EditorColorsManager.getInstance()
                        .getGlobalScheme()
                        .getDefaultBackground()) ? ColorValueUtil.shift(color, 1.5d) : ColorValueUtil.darker(color);
                    lineMarkFragment(startLine, endLine, color);
                };

                if (!scopeHighlighting) {
                    myAlarm.addRequest(runnable, 300);
                }
                else {
                    runnable.run();
                }
            }
            else {
                removeLineMarkers();
            }

            if (!scopeHighlighting) {
                showScopeHint(lBrace.getStartOffset(), lBrace.getEndOffset());
            }
        }
        else if (!myCodeInsightSettings.HIGHLIGHT_SCOPE) {
            removeLineMarkers();
        }
    }

    private void highlightBrace(TextRange braceRange, boolean matched) {
        EditorColorsScheme scheme = myEditor.getColorsScheme();
        TextAttributes attributes = matched
            ? scheme.getAttributes(CodeInsightColors.MATCHED_BRACE_ATTRIBUTES)
            : scheme.getAttributes(CodeInsightColors.UNMATCHED_BRACE_ATTRIBUTES);

        RangeHighlighter rbraceHighlighter = myEditor.getMarkupModel().addRangeHighlighter(
            braceRange.getStartOffset(),
            braceRange.getEndOffset(),
            HighlighterLayer.LAST + 1,
            attributes,
            HighlighterTargetArea.EXACT_RANGE
        );
        rbraceHighlighter.setGreedyToLeft(false);
        rbraceHighlighter.setGreedyToRight(false);
        registerHighlighter(rbraceHighlighter);
    }

    private void registerHighlighter(RangeHighlighter highlighter) {
        getHighlightersList().add(highlighter);
    }

    
    private List<RangeHighlighter> getHighlightersList() {
        // braces are highlighted across the whole editor, not in each injected editor separately
        Editor editor = myEditor instanceof EditorWindow editorWindow ? editorWindow.getDelegate() : myEditor;
        List<RangeHighlighter> highlighters = editor.getUserData(BRACE_HIGHLIGHTERS_IN_EDITOR_VIEW_KEY);
        if (highlighters == null) {
            highlighters = new ArrayList<>();
            editor.putUserData(BRACE_HIGHLIGHTERS_IN_EDITOR_VIEW_KEY, highlighters);
        }
        return highlighters;
    }

    private void showScopeHint(int lbraceStart, int lbraceEnd) {
        LogicalPosition bracePosition = myEditor.offsetToLogicalPosition(lbraceStart);
        Point braceLocation = myEditor.logicalPositionToXY(bracePosition);
        int y = braceLocation.y;
        myAlarm.addRequest(
            () -> {
                if (myProject.isDisposed()) {
                    return;
                }
                PsiDocumentManager.getInstance(myProject).performLaterWhenAllCommitted(() -> {
                    if (!myEditor.getComponent().isShowing()) {
                        return;
                    }
                    Rectangle viewRect = myEditor.getScrollingModel().getVisibleArea();
                    if (y < viewRect.y) {
                        int start = lbraceStart;
                        if (!(myPsiFile instanceof PsiPlainTextFile) && myPsiFile.isValid()) {
                            start = BraceMatchingUtil.getBraceMatcher(
                                getFileTypeByOffset(lbraceStart),
                                PsiUtilCore.getLanguageAtOffset(myPsiFile, lbraceStart)
                            ).getCodeConstructStart(myPsiFile, lbraceStart);
                        }
                        TextRange range = new TextRange(start, lbraceEnd);
                        int line1 = myDocument.getLineNumber(range.getStartOffset());
                        int line2 = myDocument.getLineNumber(range.getEndOffset());
                        line1 = Math.max(line1, line2 - 5);
                        range = new TextRange(myDocument.getLineStartOffset(line1), range.getEndOffset());
                        LightweightHint hint = EditorFragmentComponent.showEditorFragmentHint(myEditor, range, true, true);
                        myEditor.putUserData(HINT_IN_EDITOR_KEY, hint);
                    }
                });
            },
            300,
            IdeaModalityState.stateForComponent(myEditor.getComponent())
        );
    }

    void clearBraceHighlighters() {
        List<RangeHighlighter> highlighters = getHighlightersList();
        for (RangeHighlighter highlighter : highlighters) {
            highlighter.dispose();
        }
        highlighters.clear();

        LightweightHint hint = myEditor.getUserData(HINT_IN_EDITOR_KEY);
        if (hint != null) {
            hint.hide();
            myEditor.putUserData(HINT_IN_EDITOR_KEY, null);
        }
    }

    @RequiredUIAccess
    /**
     * Colour of the matched-brace indent guide. Carried on the highlighter rather than drawn here:
     * the new UI renders it through the indent pass, not the gutter.
     */
    public static final Key<ColorValue> MATCHED_BRACE_INDENT_COLOR = Key.create("MatchedBraceIndentColor");

    private void lineMarkFragment(int startLine, int endLine, ColorValue color) {
        removeLineMarkers();

        if (startLine >= endLine || endLine >= myDocument.getLineCount()) {
            return;
        }

        int startOffset = myDocument.getLineStartOffset(startLine);
        int endOffset = myDocument.getLineStartOffset(endLine);

        RangeHighlighter highlighter =
            myEditor.getMarkupModel().addRangeHighlighter(startOffset, endOffset, 0, null, HighlighterTargetArea.LINES_IN_RANGE);
        highlighter.putUserData(MATCHED_BRACE_INDENT_COLOR, color);
        myEditor.putUserData(LINE_MARKER_IN_EDITOR_KEY, highlighter);
    }

    @RequiredUIAccess
    private void removeLineMarkers() {
        UIAccess.assertIsUIThread();
        RangeHighlighter marker = myEditor.getUserData(LINE_MARKER_IN_EDITOR_KEY);
        if (marker != null && ((MarkupModelEx)myEditor.getMarkupModel()).containsHighlighter(marker)) {
            marker.dispose();
        }
        myEditor.putUserData(LINE_MARKER_IN_EDITOR_KEY, null);
    }
}
