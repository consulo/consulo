// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.execution.debug.impl.internal.ui;

import consulo.codeEditor.DocumentMarkupModel;
import consulo.codeEditor.Editor;
import consulo.codeEditor.ScrollType;
import consulo.codeEditor.EditorMouseHoverPopupControl;
import consulo.codeEditor.markup.GutterIconRenderer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.MarkupModel;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.event.EditorColorsListener;
import consulo.document.Document;
import consulo.document.util.DocumentUtil;
import consulo.document.util.TextRange;
import consulo.execution.debug.XSourcePosition;
import consulo.execution.debug.XSourcePositionWithHighlighter;
import consulo.execution.debug.impl.internal.XDebuggerUtilImpl;
import consulo.execution.debug.impl.internal.XSourcePositionImpl;
import consulo.execution.debug.impl.internal.setting.XDebuggerSettingManagerImpl;
import consulo.execution.debug.ui.DebuggerColors;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.TextEditor;
import consulo.navigation.Navigatable;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * @author nik
 */
public class ExecutionPointHighlighter {
    private final Project myProject;
    private RangeHighlighter myRangeHighlighter;
    private Editor myEditor;
    private XSourcePosition mySourcePosition;
    private OpenFileDescriptor myOpenFileDescriptor;
    private boolean myNotTopFrame;
    private GutterIconRenderer myGutterIconRenderer;
    public static final Key<Boolean> EXECUTION_POINT_HIGHLIGHTER_TOP_FRAME_KEY = Key.create("EXECUTION_POINT_HIGHLIGHTER_TOP_FRAME_KEY");

    private final AtomicBoolean updateRequested = new AtomicBoolean();
    // changed on UI thread only, drops results of file openings which are not actual anymore
    private int myShowRequest;

    public ExecutionPointHighlighter(Project project) {
        myProject = project;

        // Update highlighter colors if global color schema was changed
        project.getMessageBus().connect().subscribe(EditorColorsListener.class, scheme -> update(false));
    }

    public void show(XSourcePosition position, boolean notTopFrame, @Nullable GutterIconRenderer gutterIconRenderer) {
        updateRequested.set(false);
        myProject.getUIAccess().give(() -> {
            updateRequested.set(false);

            mySourcePosition = position;

            clearDescriptor();
            myOpenFileDescriptor = findOpenFileDescriptor(myProject, position);

            if (!XDebuggerSettingManagerImpl.getInstanceImpl().getGeneralSettings().isScrollToCenter()) {
                myOpenFileDescriptor.putUserData(ScrollType.KEY, notTopFrame ? ScrollType.CENTER : ScrollType.MAKE_VISIBLE);
            }
            //see IDEA-125645 and IDEA-63459
            //myOpenFileDescriptor.setUseCurrentWindow(true);

            myGutterIconRenderer = gutterIconRenderer;
            myNotTopFrame = notTopFrame;

            doShow(true);
        });
    }


    private OpenFileDescriptor findOpenFileDescriptor(Project project, XSourcePosition position) {
        Navigatable navigatable = position.createNavigatable(project);
        if (navigatable instanceof OpenFileDescriptor openFileDescriptor) {
            return openFileDescriptor;
        }
        else {
            return XSourcePositionImpl.createOpenFileDescriptor(project, position);
        }
    }

    public void hide() {
        myProject.getUIAccess().execute(() -> {
            updateRequested.set(false);

            myShowRequest++;
            removeHighlighter();
            clearDescriptor();
            myEditor = null;
            myGutterIconRenderer = null;
        });
    }

    private void clearDescriptor() {
        if (myOpenFileDescriptor != null) {
            myOpenFileDescriptor.dispose();
            myOpenFileDescriptor = null;
        }
    }

    public void navigateTo() {
        if (myOpenFileDescriptor != null && myOpenFileDescriptor.getFile().isValid()) {
            myOpenFileDescriptor.navigateInEditor(true);
        }
    }

    public @Nullable VirtualFile getCurrentFile() {
        return myOpenFileDescriptor != null ? myOpenFileDescriptor.getFile() : null;
    }

    public void update(boolean navigate) {
        if (updateRequested.compareAndSet(false, true)) {
            myProject.getUIAccess().execute(() -> {
                if (updateRequested.compareAndSet(true, false)) {
                    doShow(navigate);
                }
            });
        }
    }

    public void updateGutterIcon(@Nullable GutterIconRenderer renderer) {
        myProject.getUIAccess().execute(() -> {
            if (myRangeHighlighter != null && myGutterIconRenderer != null) {
                myRangeHighlighter.setGutterIconRenderer(renderer);
            }
        });
    }

    @RequiredUIAccess
    private void doShow(boolean navigate) {
        UIAccess.assertIsUIThread();

        myShowRequest++;
        removeHighlighter();

        OpenFileDescriptor fileDescriptor = myOpenFileDescriptor;
        if (!navigate && myOpenFileDescriptor != null) {
            fileDescriptor = OpenFileDescriptorFactory.getInstance(myProject).newBuilder(myOpenFileDescriptor.getFile()).build();
        }

        myEditor = null;

        if (fileDescriptor != null) {
            if (!navigate) {
                FileEditor editor = FileEditorManager.getInstance((Project) fileDescriptor.getProject()).getSelectedEditor(fileDescriptor.getFile());
                if (editor instanceof TextEditor textEditor) {
                    myEditor = textEditor.getEditor();
                }
            }
            if (myEditor == null) {
                int showRequest = ++myShowRequest;
                UIAccess uiAccess = UIAccess.current();
                XDebuggerUtilImpl.createEditorAsync(fileDescriptor).whenCompleteAsync((editor, error) -> {
                    // skip if the position was hidden or shown again while the file was opening
                    if (error != null || editor == null || editor.isDisposed() || showRequest != myShowRequest || myEditor != null) {
                        return;
                    }
                    myEditor = editor;
                    addHighlighter();
                }, uiAccess);
                return;
            }
        }
        if (myEditor != null) {
            addHighlighter();
        }
    }

    private void removeHighlighter() {
        if (myEditor != null) {
            disableMouseHoverPopups(myEditor, false);
        }

        //if (myNotTopFrame && myEditor != null) {
        //  myEditor.getSelectionModel().removeSelection();
        //}

        if (myRangeHighlighter != null) {
            myRangeHighlighter.dispose();
            myRangeHighlighter = null;
        }
    }

    private void addHighlighter() {
        disableMouseHoverPopups(myEditor, true);
        int line = mySourcePosition.getLine();
        Document document = myEditor.getDocument();
        if (line < 0 || line >= document.getLineCount()) {
            return;
        }

        //if (myNotTopFrame) {
        //  myEditor.getSelectionModel().setSelection(document.getLineStartOffset(line), document.getLineEndOffset(line) + document.getLineSeparatorLength(line));
        //  return;
        //}

        if (myRangeHighlighter != null) {
            return;
        }

        EditorColorsScheme scheme = EditorColorsManager.getInstance().getGlobalScheme();
        TextAttributes attributes = myNotTopFrame ? scheme.getAttributes(DebuggerColors.NOT_TOP_FRAME_ATTRIBUTES) : scheme.getAttributes(DebuggerColors.EXECUTIONPOINT_ATTRIBUTES);
        MarkupModel markupModel = DocumentMarkupModel.forDocument(document, myProject, true);
        if (mySourcePosition instanceof XSourcePositionWithHighlighter) {
            TextRange range = ((XSourcePositionWithHighlighter) mySourcePosition).getHighlightRange();
            if (range != null) {
                TextRange lineRange = DocumentUtil.getLineTextRange(document, line);
                if (!range.equals(lineRange)) {
                    myRangeHighlighter = markupModel.addRangeHighlighter(range.getStartOffset(), range.getEndOffset(), DebuggerColors.EXECUTION_LINE_HIGHLIGHTERLAYER, attributes, HighlighterTargetArea.EXACT_RANGE);
                }
            }
        }
        if (myRangeHighlighter == null) {
            myRangeHighlighter = markupModel.addLineHighlighter(line, DebuggerColors.EXECUTION_LINE_HIGHLIGHTERLAYER, attributes);
        }
        myRangeHighlighter.putUserData(EXECUTION_POINT_HIGHLIGHTER_TOP_FRAME_KEY, !myNotTopFrame);
        myRangeHighlighter.setGutterIconRenderer(myGutterIconRenderer);
    }

    @RequiredUIAccess
    public boolean isFullLineHighlighter() {
        UIAccess.assertIsUIThread();
        return myRangeHighlighter != null && myRangeHighlighter.getTargetArea() == HighlighterTargetArea.LINES_IN_RANGE;
    }

    private static void disableMouseHoverPopups(Editor editor, boolean disable) {
        Project project = editor.getProject();
        if (project == null) {
            return;
        }

        // need to always invoke later to maintain order of enabling/disabling
        project.getUIAccess().execute(() -> {
            if (disable) {
                EditorMouseHoverPopupControl.disablePopups(project);
            }
            else {
                EditorMouseHoverPopupControl.enablePopups(project);
            }
        });
    }
}
