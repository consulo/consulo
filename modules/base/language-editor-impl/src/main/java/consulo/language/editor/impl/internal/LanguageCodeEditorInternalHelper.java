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
package consulo.language.editor.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ServiceImpl;
import consulo.application.ReadAction;
import consulo.codeEditor.*;
import consulo.codeEditor.impl.DocumentMarkupModelImpl;
import consulo.codeEditor.impl.StickyLinesCollector;
import consulo.codeEditor.impl.StickyLinesModelImpl;
import consulo.codeEditor.impl.util.EditorImplUtil;
import consulo.codeEditor.internal.CodeEditorInternalHelper;
import consulo.codeEditor.internal.stickyLine.StickyLinesModel;
import consulo.codeEditor.markup.MarkupModel;
import consulo.codeEditor.markup.MarkupModelEx;
import consulo.codeEditor.markup.RangeHighlighterEx;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.dataContext.DataContext;
import consulo.document.Document;
import consulo.fileEditor.EditorNotifications;
import consulo.fileEditor.history.IdeDocumentHistory;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.codeEditor.localize.CodeEditorLocalize;
import consulo.document.FileDocumentManager;
import consulo.language.editor.hint.HintManager;
import consulo.language.Language;
import consulo.language.ast.IElementType;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.DaemonCodeAnalyzerSettings;
import consulo.language.editor.IndentStrategy;
import consulo.language.editor.LanguageLineWrapPositionStrategy;
import consulo.language.editor.action.WordBoundaryFilter;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.folding.CodeFoldingManager;
import consulo.language.editor.highlight.EmptyEditorHighlighter;
import consulo.language.editor.internal.EditorHighlighterCache;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.util.MacUIUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

import java.awt.*;
import java.util.List;

/**
 * @author VISTALL
 * @since 2022-03-18
 */
@Singleton
@ServiceImpl
public class LanguageCodeEditorInternalHelper implements CodeEditorInternalHelper {
    private static class FileEditorAffectCaretContext extends CaretDataContext {
        public FileEditorAffectCaretContext(DataContext delegate, Caret caret) {
            super(delegate, caret);
        }
    }

    private final Provider<DaemonCodeAnalyzerSettings> myDaemonCodeAnalyzerSettings;

    @Inject
    public LanguageCodeEditorInternalHelper(Provider<DaemonCodeAnalyzerSettings> daemonCodeAnalyzerSettings) {
        myDaemonCodeAnalyzerSettings = daemonCodeAnalyzerSettings;
    }

    @Override
    @RequiredUIAccess
    public boolean requestWriting(Editor editor) {
        if (!FileDocumentManager.getInstance().requestWriting(editor.getDocument(), editor.getProject())) {
            HintManager.getInstance().showInformationHint(editor, CodeEditorLocalize.editingReadOnlyFileHint());
            return false;
        }
        return true;
    }

    @Override
    public @Nullable String getProperIndent(Project project, Document document, int offset) {
        PsiDocumentManager.getInstance(project).commitDocument(document); // Sync document and PSI before formatting.
        return offset >= document.getTextLength() ? "" : CodeStyleManager.getInstance(project).getLineIndent(document, offset);
    }

    @Override
    public CaretDataContext createCaretDataContext(DataContext delegate, Caret caret) {
        return new FileEditorAffectCaretContext(delegate, caret);
    }

    @Override
    public boolean ensureInjectionUpToDate(Caret hostCaret) {
        Editor editor = hostCaret.getEditor();
        Project project = editor.getProject();
        if (project != null
            && InjectedLanguageManager.getInstance(project).mightHaveInjectedFragmentAtOffset(editor.getDocument(), hostCaret.getOffset())) {
            PsiDocumentManager.getInstance(project).commitDocument(editor.getDocument());
            return true;
        }
        return false;
    }

    @Override
    public boolean isLexemeBoundary(@Nullable Object left, @Nullable Object right) {
        IElementType leftTokenType = (IElementType) left;
        IElementType rightTokenType = (IElementType) right;
        return leftTokenType != null && rightTokenType != null
            && WordBoundaryFilter.forLanguage(rightTokenType.getLanguage()).isWordBoundary(leftTokenType, rightTokenType);
    }

    @Override
    public void rememberEditorHighlighterForCachesOptimization(Document document, EditorHighlighter highlighter) {
        if (!(highlighter instanceof EmptyEditorHighlighter)) {
            EditorHighlighterCache.rememberEditorHighlighterForCachesOptimization(document, highlighter);
        }
    }

    @Override
    public void updateNotifications(Project project, VirtualFile file) {
        EditorNotifications.getInstance(project).updateNotifications(file);
    }

    @Override
    @RequiredReadAction
    public boolean shouldUseSmartTabs(Project project, Editor editor) {
        if (!(editor instanceof EditorEx)) {
            return false;
        }
        PsiFile file = PsiDocumentManager.getInstance(project).getPsiFile(editor.getDocument());
        return CodeStyleSettingsManager.getSettings(project).getIndentOptionsByFile(file).SMART_TABS;
    }

    @Override
    public int calcColumnNumber(@Nullable Editor editor, CharSequence text, int start, int offset, int tabSize) {
        return consulo.codeEditor.util.EditorUtil.calcColumnNumber(editor, text, start, offset, tabSize);
    }

    @Override
    public int getLastVisualLineColumnNumber(Editor editor, int line) {
        return EditorImplUtil.getLastVisualLineColumnNumber(editor, line);
    }

    @Override
    public int getSpaceWidth(Editor editor) {
        return EditorImplUtil.getSpaceWidth(Font.PLAIN, editor);
    }

    @Override
    public MarkupModelEx forDocument(Document document, @Nullable Project project, boolean create) {
        return DocumentMarkupModelImpl.forDocument(document, project, create);
    }

    @Override
    public void setShowMethodSeparators(boolean value) {
        myDaemonCodeAnalyzerSettings.get().SHOW_METHOD_SEPARATORS = value;
    }

    @Override
    public boolean isShowMethodSeparators() {
        return myDaemonCodeAnalyzerSettings.get().SHOW_METHOD_SEPARATORS;
    }

    @Override
    @RequiredReadAction
    public LineWrapPositionStrategy getLineWrapPositionStrategy(Editor editor) {
        return LanguageLineWrapPositionStrategy.forEditor(editor);
    }

    @Override
    public EditorHighlighter createEmptyHighlighter(@Nullable Project project, Document document) {
        EditorHighlighter highlighter = new EmptyEditorHighlighter(new TextAttributes()) {
            @Override
            public HighlighterIterator createIterator(int startOffset) {
                setText(document.getImmutableCharSequence());
                return super.createIterator(startOffset);
            }

            @Override
            public void setColorScheme(EditorColorsScheme scheme) {
            }
        };
        highlighter.setEditor(new HighlighterClient() {
            @Override
            public Project getProject() {
                return project;
            }

            @Override
            public void repaint(int start, int end) {
            }

            @Override
            public Document getDocument() {
                return document;
            }
        });
        return highlighter;
    }

    @Override
    public void updateFoldRegions(Project project, Editor editor) {
        CodeFoldingManager foldingManager = CodeFoldingManager.getInstance(project);
        foldingManager.updateFoldRegions(editor);
    }

    @Override
    public @Nullable StickyLinesModel getStickyLinesModel(Project project, Document document) {
        return StickyLinesModelImpl.getModel(project, document);
    }

    @Override
    public StickyLinesModel getStickyLinesModel(MarkupModel markupModel) {
        return StickyLinesModelImpl.getModel(markupModel);
    }

    @Override
    public void restartStickyPass(Project project, Document document) {
        ReadAction.nonBlocking(() -> {
                StickyLinesCollector collector = new StickyLinesCollector(project, document);
                collector.forceCollectPass();

                DaemonCodeAnalyzer.getInstance(project).restart();
            })
            .expireWith(project)
            .submitDefault();
    }

    @Override
    public int compareByHighlightInfoSeverity(RangeHighlighterEx o1, RangeHighlighterEx o2) {
        HighlightInfo info1 = HighlightInfo.fromRangeHighlighter(o1);
        HighlightInfo info2 = HighlightInfo.fromRangeHighlighter(o2);
        HighlightSeverity severity1 = info1 == null ? null : info1.getSeverity();
        HighlightSeverity severity2 = info2 == null ? null : info2.getSeverity();
        if (severity1 != null && severity2 != null) {
            // higher severity should win
            return severity2.compareTo(severity1);
        }
        // having severity has more priority than no severity
        return Boolean.compare(severity1 == null, severity2 == null);
    }

    @Override
    public void hideCursorInEditor(Editor editor) {
        if (Platform.current().os().isMac()) {
            MacUIUtil.hideCursor();
        }
        else if (editor instanceof RealEditor realEditor) {
            realEditor.hideCursor();
        }
    }

    @Override
    public void includeCurrentCommandAsNavigation(Project project) {
        IdeDocumentHistory instance = IdeDocumentHistory.getInstance(project);
        instance.includeCurrentCommandAsNavigation();
    }

    @RequiredReadAction
    @Override
    public void checkNotIndentLines(Project project, Document document, List<Integer> nonModifiableLines, int startIndex, int endIndex) {
        PsiFile file = PsiDocumentManager.getInstance(project).getPsiFile(document);
        IndentStrategy indentStrategy = IndentStrategy.forFile(file);
        // it's not default indent strategy
        if (indentStrategy.getLanguage() != Language.ANY) {
            for (int i = startIndex; i <= endIndex; i++) {
                if (!canIndent(document, file, i, indentStrategy)) {
                    nonModifiableLines.add(i);
                }
            }
        }
    }

    @RequiredReadAction
    static boolean canIndent(Document document, PsiFile file, int line, IndentStrategy indentStrategy) {
        int offset = document.getLineStartOffset(line);
        if (file != null) {
            PsiElement element = file.findElementAt(offset);
            if (element != null) {
                return indentStrategy.canIndent(element);
            }
        }
        return true;
    }
}
