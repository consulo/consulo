/*
 * Copyright 2013-2022 consulo.io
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
package consulo.codeEditor.util;

import consulo.application.util.registry.Registry;
import consulo.codeEditor.internal.CodeEditorAssertion;
import consulo.application.util.Dumpable;
import consulo.codeEditor.*;
import consulo.codeEditor.event.EditorFactoryAdapter;
import consulo.codeEditor.event.EditorFactoryEvent;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.EditorFontType;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.util.DocumentUtil;
import consulo.document.util.TextRange;
import consulo.logging.Logger;
import consulo.logging.util.LoggerUtil;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.dataholder.Key;
import consulo.util.lang.Couple;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;
import java.awt.*;
import java.util.List;
import java.util.function.Supplier;

public class EditorUtil {
    private static final char RIGHT_ARROW = '\u2192';
    private static final String RIGHT_ARROW_FALLBACK = "->";

    /**
     * Returns the right arrow to show in a placeholder of a folded region: the arrow char,
     * or {@code ->} when the editor font cannot display it.
     */
    public static String rightArrow() {
        return rightArrow(EditorColors.FOLDED_TEXT_ATTRIBUTES);
    }

    /**
     * Returns the right arrow to show in a text drawn with the given attributes: the arrow char,
     * or {@code ->} when the editor font cannot display it.
     */
    public static String rightArrow(TextAttributesKey textAttributesKey) {
        return displayCharInEditor(RIGHT_ARROW, textAttributesKey, RIGHT_ARROW_FALLBACK);
    }

    /**
     * Returns the char when the editor font of the global scheme can display it, otherwise the fallback text.
     * The font is taken with the font type of the given attributes, for example to choose between an arrow
     * and its ASCII form in a placeholder of a folded region.
     */
    public static String displayCharInEditor(char c, TextAttributesKey textAttributesKey, String fallback) {
        EditorColorsScheme scheme = EditorColorsManager.getInstance().getGlobalScheme();
        TextAttributes textAttributes = scheme.getAttributes(textAttributesKey);
        int style = textAttributes != null ? textAttributes.getFontType() : 0;
        EditorFontType fontType = switch (style & 3) {
            case 1 -> EditorFontType.BOLD;
            case 2 -> EditorFontType.ITALIC;
            case 3 -> EditorFontType.BOLD_ITALIC;
            default -> EditorFontType.PLAIN;
        };
        return scheme.getFont(fontType).canDisplay(c) ? String.valueOf(c) : fallback;
    }

    private static final Logger LOG = Logger.getInstance(EditorUtil.class);

    /**
     * @return the range of the line with the caret - what folding keeps unfolded when the editor is opened at it
     */
    public static TextRange getRangeToUnfoldOnNavigation(Editor editor) {
        int offset = editor.getCaretModel().getOffset();
        int line = editor.getDocument().getLineNumber(offset);
        int start = editor.getDocument().getLineStartOffset(line);
        int end = editor.getDocument().getLineEndOffset(line);
        return new TextRange(start, end);
    }

    public static int calcRelativeCaretPosition(Editor editor) {
        return CodeEditorAssertion.compute(() -> {
            int caretY = editor.visualLineToY(editor.getCaretModel().getVisualPosition().line);
            int viewAreaPosition = editor.getScrollingModel().getVisibleAreaOnScrollingFinished().y;
            return caretY - viewAreaPosition;
        });
    }

    public static void setRelativeCaretPosition(Editor editor, int position) {
        CodeEditorAssertion.run(() -> {
            int caretY = editor.visualLineToY(editor.getCaretModel().getVisualPosition().line);
            editor.getScrollingModel().scrollVertically(caretY - position);
        });
    }

    public static boolean isAtLineEnd(Editor editor, int offset) {
        Document document = editor.getDocument();
        if (offset < 0 || offset > document.getTextLength()) {
            return false;
        }
        int line = document.getLineNumber(offset);
        return offset == document.getLineEndOffset(line);
    }

    /**
     * Number of virtual soft wrap introduced lines on a current logical line before the visual position that corresponds
     * to the current logical position.
     *
     * @see LogicalPosition#softWrapLinesOnCurrentLogicalLine
     */
    public static int getSoftWrapCountAfterLineStart(Editor editor, LogicalPosition position) {
        if (position.visualPositionAware) {
            return position.softWrapLinesOnCurrentLogicalLine;
        }
        int startOffset = editor.getDocument().getLineStartOffset(position.line);
        int endOffset = editor.logicalPositionToOffset(position);
        return editor.getSoftWrapModel().getSoftWrapsForRange(startOffset, endOffset).size();
    }

    /**
     * Performs inlay-aware conversion of offset to visual position in editor. If there are inlays at given position, their
     * 'related to preceding text' property will be taken account to determine resulting position. Specifically, resulting position will
     * match caret's visual position if it's moved to the given offset using {@link Caret#moveToOffset(int)} call.
     * <p>
     * NOTE: if editor is an {@link EditorWindow}, corresponding offset is treated as an offset in injected editor, but returned position
     * is always related to host editor.
     *
     * @see Inlay#isRelatedToPrecedingText()
     */
    public static VisualPosition inlayAwareOffsetToVisualPosition(Editor editor, int offset) {
        return CodeEditorAssertion.compute(() -> {
            Editor e = editor;
            LogicalPosition logicalPosition = e.offsetToLogicalPosition(offset);
            if (e instanceof InjectedEditor) {
                logicalPosition = ((InjectedEditor) e).injectedToHost(logicalPosition);
                e = ((InjectedEditor) e).getDelegate();
            }

            VisualPosition pos = e.logicalToVisualPosition(logicalPosition);
            Inlay inlay;
            while ((inlay = e.getInlayModel().getInlineElementAt(pos)) != null) {
                if (inlay.isRelatedToPrecedingText()) {
                    break;
                }
                pos = new VisualPosition(pos.line, pos.column + 1);
            }
            return pos;
        });
    }

    public static boolean attributesImpactFontStyle(@Nullable TextAttributes attributes) {
        return attributes == TextAttributes.ERASE_MARKER || (attributes != null && attributes.getFontType() != Font.PLAIN);
    }

    public static boolean attributesImpactForegroundColor(@Nullable TextAttributes attributes) {
        return attributes == TextAttributes.ERASE_MARKER || (attributes != null && attributes.getForegroundColor() != null);
    }

    public static boolean attributesImpactFontStyleOrColor(@Nullable TextAttributes attributes) {
        return attributes == TextAttributes.ERASE_MARKER
            || (attributes != null && (attributes.getFontType() != Font.PLAIN || attributes.getForegroundColor() != null));
    }

    public static int getTabSize(Editor editor) {
        return editor.getSettings().getTabSize(editor.getProject());
    }

    public static int getInlaysHeight(Editor editor, int visualLine, boolean above) {
        return getInlaysHeight(editor.getInlayModel(), visualLine, above);
    }

    public static int getInlaysHeight(InlayModel inlayModel, int visualLine, boolean above) {
        return getTotalInlaysHeight(inlayModel.getBlockElementsForVisualLine(visualLine, above));
    }

    public static int getTotalInlaysHeight(List<? extends Inlay> inlays) {
        int sum = 0;
        for (Inlay inlay : inlays) {
            sum += inlay.getHeightInPixels();
        }
        return sum;
    }

    public static boolean inVirtualSpace(Editor editor, LogicalPosition logicalPosition) {
        return !editor.offsetToLogicalPosition(editor.logicalPositionToOffset(logicalPosition)).equals(logicalPosition);
    }

    /**
     * Delegates to the {@link #calcSurroundingRange(Editor, VisualPosition, VisualPosition)} with the
     * {@link CaretModel#getVisualPosition() caret visual position} as an argument.
     *
     * @param editor target editor
     * @return surrounding logical positions
     * @see #calcSurroundingRange(Editor, VisualPosition, VisualPosition)
     */
    public static Couple<LogicalPosition> calcCaretLineRange(Editor editor) {
        return calcSurroundingRange(editor, editor.getCaretModel().getVisualPosition(), editor.getCaretModel().getVisualPosition());
    }

    public static Couple<LogicalPosition> calcCaretLineRange(Caret caret) {
        return calcSurroundingRange(caret.getEditor(), caret.getVisualPosition(), caret.getVisualPosition());
    }

    /**
     * Calculates logical positions that surround given visual positions and conform to the following criteria:
     * <pre>
     * <ul>
     *   <li>located at the start or the end of the visual line;</li>
     *   <li>doesn't have soft wrap at the target offset;</li>
     * </ul>
     * </pre>
     * Example:
     * <pre>
     *   first line [soft-wrap] some [start-position] text [end-position] [fold-start] fold line 1
     *   fold line 2
     *   fold line 3[fold-end] [soft-wrap] end text
     * </pre>
     * The very first and the last positions will be returned here.
     *
     * @param editor target editor to use
     * @param start  target start coordinate
     * @param end    target end coordinate
     * @return pair of the closest surrounding non-soft-wrapped logical positions for the visual line start and end
     * @see #getNotFoldedLineStartOffset(Editor, int)
     * @see #getNotFoldedLineEndOffset(Editor, int)
     */
    @SuppressWarnings("AssignmentToForLoopParameter")
    public static Couple<LogicalPosition> calcSurroundingRange(Editor editor, VisualPosition start, VisualPosition end) {
        Document document = editor.getDocument();
        FoldingModel foldingModel = editor.getFoldingModel();

        LogicalPosition first = editor.visualToLogicalPosition(new VisualPosition(start.line, 0));
        for (int line = first.line, offset = document.getLineStartOffset(line); offset >= 0; offset = document.getLineStartOffset(line)) {
            FoldRegion foldRegion = foldingModel.getCollapsedRegionAtOffset(offset);
            if (foldRegion == null) {
                first = new LogicalPosition(line, 0);
                break;
            }
            int foldEndLine = document.getLineNumber(foldRegion.getStartOffset());
            if (foldEndLine <= line) {
                first = new LogicalPosition(line, 0);
                break;
            }
            line = foldEndLine;
        }

        LogicalPosition second = editor.visualToLogicalPosition(new VisualPosition(end.line, 0));
        for (int line = second.line, offset = document.getLineEndOffset(line); offset <= document.getTextLength();
             offset = document.getLineEndOffset(line)) {
            FoldRegion foldRegion = foldingModel.getCollapsedRegionAtOffset(offset);
            if (foldRegion == null) {
                second = new LogicalPosition(line + 1, 0);
                break;
            }
            int foldEndLine = document.getLineNumber(foldRegion.getEndOffset());
            if (foldEndLine <= line) {
                second = new LogicalPosition(line + 1, 0);
                break;
            }
            line = foldEndLine;
        }

        if (second.line >= document.getLineCount()) {
            second = editor.offsetToLogicalPosition(document.getTextLength());
        }
        return Couple.of(first, second);
    }

    /**
     * Finds the end offset of visual line at which given offset is located, not taking soft wraps into account.
     */
    public static int getNotFoldedLineEndOffset(Editor editor, int offset) {
        while (true) {
            offset = getLineEndOffset(offset, editor.getDocument());
            FoldRegion foldRegion = editor.getFoldingModel().getCollapsedRegionAtOffset(offset);
            if (foldRegion == null || foldRegion.getEndOffset() <= offset) {
                break;
            }
            offset = foldRegion.getEndOffset();
        }
        return offset;
    }

    public static int getNotFoldedLineEndOffset(Document document, FoldingModel foldingModel, int startOffset, boolean stopAtInvisibleFoldRegions) {
        int offset = startOffset;
        while (true) {
            offset = getLineEndOffset(offset, document);
            FoldRegion foldRegion = foldingModel.getCollapsedRegionAtOffset(offset);
            if (foldRegion == null ||
                stopAtInvisibleFoldRegions && foldRegion.getPlaceholderText().isEmpty() ||
                foldRegion.getEndOffset() <= offset) {
                break;
            }
            offset = foldRegion.getEndOffset();
        }
        return offset;
    }

    private static int getLineEndOffset(int offset, Document document) {
        if (offset >= document.getTextLength()) {
            return offset;
        }
        int lineNumber = document.getLineNumber(offset);
        return document.getLineEndOffset(lineNumber);
    }

    public static int getNotFoldedLineStartOffset(
        Document document,
        FoldingModel foldingModel,
        int startOffset,
        boolean stopAtInvisibleFoldRegions
    ) {
        int offset = startOffset;
        while (true) {
            offset = DocumentUtil.getLineStartOffset(offset, document);
            FoldRegion foldRegion = foldingModel.getCollapsedRegionAtOffset(offset - 1);
            if (foldRegion == null
                || stopAtInvisibleFoldRegions && foldRegion.getPlaceholderText().isEmpty()
                || foldRegion.getStartOffset() >= offset) {
                break;
            }
            offset = foldRegion.getStartOffset();
        }
        return offset;
    }

    /**
     * Finds the start offset of visual line at which given offset is located, not taking soft wraps into account.
     */
    public static int getNotFoldedLineStartOffset(Editor editor, int offset) {
        while (true) {
            offset = DocumentUtil.getLineStartOffset(offset, editor.getDocument());
            FoldRegion foldRegion = editor.getFoldingModel().getCollapsedRegionAtOffset(offset - 1);
            if (foldRegion == null || foldRegion.getStartOffset() >= offset) {
                break;
            }
            offset = foldRegion.getStartOffset();
        }
        return offset;
    }

    /**
     * Maps {@code y} to a logical line in editor (in the same way as {@link #yPositionToLogicalLine(Editor, int)} does), except that for
     * coordinates, corresponding to block inlay or custom fold region locations, {@code -1} is returned.
     */
    public static int yToLogicalLineNoCustomRenderers(Editor editor, int y) {
        int visualLine = editor.yToVisualLine(y);
        int visualLineStartY = editor.visualLineToY(visualLine);
        if (y < visualLineStartY || y >= visualLineStartY + editor.getLineHeight()) {
            return -1;
        }
        int line = editor.visualToLogicalPosition(new VisualPosition(visualLine, 0)).line;
        Document document = editor.getDocument();
        if (line < document.getLineCount()) {
            int lineStartOffset = document.getLineStartOffset(line);
            FoldRegion foldRegion = editor.getFoldingModel().getCollapsedRegionAtOffset(lineStartOffset);
            if (foldRegion instanceof CustomFoldRegion) {
                return -1;
            }
        }
        return line;
    }

    public static int calcColumnNumber(Editor editor, CharSequence text, int start, int offset) {
        return calcColumnNumber(editor, text, start, offset, getTabSize(editor));
    }

    public static int calcColumnNumber(@Nullable Editor editor, CharSequence text, int start, int offset, int tabSize) {
        if (editor instanceof TextComponentEditor) {
            return offset - start;
        }
        boolean useOptimization = true;
        if (editor != null) {
            SoftWrap softWrap = editor.getSoftWrapModel().getSoftWrap(start);
            useOptimization = softWrap == null;
        }
        if (useOptimization) {
            boolean hasNonTabs = false;
            for (int i = start; i < offset; i++) {
                if (text.charAt(i) == '\t') {
                    if (hasNonTabs) {
                        useOptimization = false;
                        break;
                    }
                }
                else {
                    hasNonTabs = true;
                }
            }
        }

        if (editor != null && useOptimization) {
            Document document = editor.getDocument();
            if (start < offset - 1 && document.getLineNumber(start) != document.getLineNumber(offset - 1)) {
                String editorInfo = editor instanceof Dumpable ? ". Editor info: " + ((Dumpable) editor).dumpState() : "";
                String documentInfo;
                if (text instanceof Dumpable) {
                    documentInfo = ((Dumpable) text).dumpState();
                }
                else {
                    documentInfo = "Text holder class: " + text.getClass();
                }
                LoggerUtil.error(LOG,
                    "detected incorrect offset -> column number calculation",
                    "start: " + start + ", given offset: " + offset + ", given tab size: " + tabSize + ". " + documentInfo + editorInfo);
            }
        }

        int shift = 0;
        for (int i = start; i < offset; i++) {
            char c = text.charAt(i);
            if (c == '\t') {
                shift += getTabLength(i + shift - start, tabSize) - 1;
            }
        }
        return offset - start + shift;
    }

    public static int getDefaultCaretWidth() {
        return Registry.intValue("editor.caret.width", 2);
    }

    private static int getTabLength(int colNumber, int tabSize) {
        if (tabSize <= 0) {
            tabSize = 1;
        }
        return tabSize - colNumber % tabSize;
    }

    public static TextRange getSelectionInAnyMode(Editor editor) {
        SelectionModel selection = editor.getSelectionModel();
        int[] starts = selection.getBlockSelectionStarts();
        int[] ends = selection.getBlockSelectionEnds();
        int start = starts.length > 0 ? starts[0] : selection.getSelectionStart();
        int end = ends.length > 0 ? ends[ends.length - 1] : selection.getSelectionEnd();
        return TextRange.create(start, end);
    }

    public static int yPositionToLogicalLine(Editor editor, int y) {
        int line = editor instanceof RealEditor ? editor.yToVisualLine(y) : y / editor.getLineHeight();
        return line > 0 ? editor.visualToLogicalPosition(new VisualPosition(line, 0)).line : 0;
    }

    public static boolean isBlockLikeCaret(Caret caret) {
        return switch (caret.getVisualAttributes().getShape()) {
            case DEFAULT -> caret.getEditor().isInsertMode() == caret.getEditor().getSettings().isBlockCursor();
            case BLOCK, BOX, UNDERSCORE -> true;
            case BAR -> caret.getVisualAttributes().getThickness() > 0.5f;
        };
    }

    /**
     * Tells whether maximum allowed number of carets is reached in editor. If it's the case, notification is shown
     */
    public static boolean checkMaxCarets(Editor editor) {
        return CodeEditorAssertion.compute(() -> {
            CaretModel caretModel = editor.getCaretModel();
            if (caretModel.getCaretCount() >= caretModel.getMaxCaretCount()) {
                notifyMaxCarets(editor);
                return true;
            }
            return false;
        });
    }

    /**
     * Shows notification about maximum number of carets reached in editor.
     */
    public static void notifyMaxCarets(Editor editor) {
//        Long lastTimeStamp = editor.getUserData(EditorNotification.LAST_MAX_CARETS_NOTIFY_TIMESTAMP);
//        long currentTimeStamp = System.currentTimeMillis();
//        if (lastTimeStamp != null && (currentTimeStamp - lastTimeStamp) < EditorNotification.MAX_CARETS_NOTIFY_INTERVAL_MS) return;
//        editor.putUserData(EditorNotification.LAST_MAX_CARETS_NOTIFY_TIMESTAMP, currentTimeStamp);
//        NotificationGroupManager.getInstance().getNotificationGroup("too.many.carets")
//            .createNotification(
//                EditorBundle.message("editor.max.carets.hint", editor.getCaretModel().getMaxCaretCount()),
//                NotificationType.INFORMATION)
//            .notify(editor.getProject());
    }

    
    public static DataContext getEditorDataContext(Editor editor) {
        DataContext context = DataManager.getInstance().getDataContext(editor.getContentComponent());
        if (context.getData(Project.KEY) == editor.getProject()) {
            return context;
        }
        return new DataContext() {
            @Override
            public <T> @Nullable T getData(Key<T> dataId) {
                if (Project.KEY == dataId) {
                    return (T) editor.getProject();
                }
                return context.getData(dataId);
            }
        };
    }

    public static void scrollToTheEnd(Editor editor) {
        scrollToTheEnd(editor, false);
    }

    public static void scrollToTheEnd(Editor editor, boolean preferVerticalScroll) {
        editor.getSelectionModel().removeSelection();
        Document document = editor.getDocument();
        int lastLine = Math.max(0, document.getLineCount() - 1);
        boolean caretWasAtLastLine = editor.getCaretModel().getLogicalPosition().line == lastLine;
        editor.getCaretModel().moveToOffset(document.getTextLength());
        ScrollingModel scrollingModel = editor.getScrollingModel();
        if (preferVerticalScroll && document.getLineStartOffset(lastLine) == document.getLineEndOffset(lastLine)) {
            // don't move 'focus' to empty last line
            int scrollOffset;
            if (editor instanceof EditorEx) {
                JScrollBar verticalScrollBar = ((EditorEx) editor).getScrollPane().getVerticalScrollBar();
                scrollOffset = verticalScrollBar.getMaximum() - verticalScrollBar.getModel().getExtent();
            }
            else {
                scrollOffset = editor.getContentComponent().getHeight() - scrollingModel.getVisibleArea().height;
            }
            scrollingModel.scrollVertically(scrollOffset);
        }
        else if (!caretWasAtLastLine) {
            // don't scroll to the end of the last line (IDEA-124688)...
            scrollingModel.scrollTo(new LogicalPosition(lastLine, 0), ScrollType.RELATIVE);
        }
        else {
            // ...unless the caret was already on the last line - then scroll to the end of it.
            scrollingModel.scrollToCaret(ScrollType.RELATIVE);
        }
    }

    public static boolean isCurrentCaretPrimary(Editor editor) {
        return editor.getCaretModel().getCurrentCaret() == editor.getCaretModel().getPrimaryCaret();
    }

    /**
     * Arranges for {@code disposable} to be disposed when {@code editor} is released.
     * If the editor is already disposed, the disposable is disposed immediately.
     * If the disposable is already disposed, this method does nothing.
     */
    @RequiredUIAccess
    public static void disposeWithEditor(Editor editor, Disposable disposable) {
        UIAccess.assertIsUIThread();
        if (Disposer.isDisposed(disposable)) {
            return;
        }
        if (editor.isDisposed()) {
            Disposer.dispose(disposable);
            return;
        }
        // for injected editors disposal will happen only when host editor is disposed,
        // but this seems to be the best we can do (there are no notifications on disposal of injected editor)
        Editor hostEditor = editor instanceof InjectedEditor injectedEditor ? injectedEditor.getDelegate() : editor;
        EditorFactory.getInstance().addEditorFactoryListener(
            new EditorFactoryAdapter() {
                @Override
                public void editorReleased(EditorFactoryEvent event) {
                    if (event.getEditor() == hostEditor) {
                        Disposer.dispose(disposable);
                    }
                }
            },
            disposable
        );
    }

    @RequiredUIAccess
    public static void runWhenViewportReady(EditorEx editor, Runnable scrollLambda) {
        runWhenViewportReady(editor, scrollLambda, () -> {
            Disposable disposable = Disposable.newDisposable();
            disposeWithEditor(editor, disposable);
            return disposable;
        });
    }

    @RequiredUIAccess
    private static void runWhenViewportReady(EditorEx editor, Runnable scrollLambda, Supplier<Disposable> lazyDisposable) {
        UIAccess.assertIsUIThread();
        JViewport viewport = editor.getScrollPane().getViewport();
        if (isReady(viewport)) {
            scrollLambda.run();
        }
        else {
            Disposable disposable = lazyDisposable.get();
            ViewportReadyAwaiter awaiter = new ViewportReadyAwaiter(editor.getComponent(), viewport, scrollLambda);
            Disposer.register(disposable, awaiter);
        }
    }

    private static boolean isReady(JViewport viewport) {
        if (!viewport.isShowing()) {
            return false;
        }
        Dimension extentSize = viewport.getExtentSize();
        return extentSize.getWidth() != 0 && extentSize.getHeight() != 0;
    }

    private record ViewportReadyAwaiter(JComponent editorComponent, JViewport viewport, Runnable onReady)
        implements ChangeListener, Disposable {

        ViewportReadyAwaiter {
            viewport.addChangeListener(this);
        }

        @Override
        public void stateChanged(ChangeEvent e) {
            if (isReady(viewport)) {
                Disposer.dispose(this);
                editorComponent.validate(); // ensure scrollbar is ready. Otherwise, incorrect scrolling may occur
                onReady.run();
            }
        }

        @Override
        public void dispose() {
            viewport.removeChangeListener(this);
        }
    }
}
