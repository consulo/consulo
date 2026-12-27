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
package consulo.language.editor.impl.internal;

import consulo.codeEditor.DocumentMarkupModel;
import consulo.codeEditor.Editor;
import consulo.codeEditor.markup.MarkupModelEx;
import consulo.colorScheme.EditorColorsScheme;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.language.Language;
import consulo.language.codeStyle.CodeStyle;
import consulo.language.codeStyle.impl.internal.CodeFormatterFacade;
import consulo.language.editor.annotation.Annotation;
import consulo.language.editor.annotation.AnnotationSession;
import consulo.language.editor.annotation.Annotator;
import consulo.language.editor.impl.internal.highlight.AnnotationHolderImpl;
import consulo.language.editor.impl.highlight.HighlightingSession;
import consulo.language.editor.impl.internal.highlight.BackgroundUpdateHighlightersUtilImpl;
import consulo.language.editor.impl.internal.highlight.HighlightingSessionImpl;
import consulo.language.editor.impl.inspection.GlobalInspectionContextBase;
import consulo.language.editor.inspection.GlobalInspectionContext;
import consulo.language.editor.internal.DaemonProgressIndicator;
import consulo.language.editor.internal.DaemonCodeAnalyzerInternal;
import consulo.language.editor.internal.LanguageEditorInternalHelper;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.editor.refactoring.rename.inplace.InplaceRefactoring;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * What every frontend does the same: running annotators, putting the highlighting of the daemon into the markup of the
 * document, wrapping long lines. The frontends add what they show.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
public class BaseLanguageEditorInternalHelper implements LanguageEditorInternalHelper {
    @Override
    public GlobalInspectionContext createGlobalInspectionContext(Project project) {
        return new GlobalInspectionContextBase(project);
    }

    @Override
    @RequiredUIAccess
    public void doWrapLongLinesIfNecessary(
        Editor editor,
        Project project,
        Language language,
        Document document,
        int startOffset,
        int endOffset,
        List<? extends TextRange> enabledRanges
    ) {
        CodeFormatterFacade codeFormatter = new CodeFormatterFacade(CodeStyle.getSettings(project, document), language);

        codeFormatter.doWrapLongLinesIfNecessary(editor, project, document, startOffset, endOffset, enabledRanges);
    }

    @Override
    public List<Annotation> runAnnotator(Language language, Annotator annotator, PsiFile file, PsiElement context, boolean batchMode) {
        AnnotationHolderImpl holder = new AnnotationHolderImpl(language, new AnnotationSession(file), batchMode);
        holder.runAnnotatorWithContext(context, annotator);
        return holder;
    }

    @Override
    public boolean isInlineRefactoringActive(Editor editor) {
        return editor.getUserData(InplaceRefactoring.INPLACE_RENAMER) != null;
    }

    @Override
    @RequiredUIAccess
    public void setHighlightersToEditor(
        Project project,
        Document document,
        int startOffset,
        int endOffset,
        Collection<HighlightInfo> highlights,
        // if null global scheme will be used
        @Nullable EditorColorsScheme colorsScheme,
        int group
    ) {
        TextRange range = new TextRange(startOffset, endOffset);
        UIAccess.assertIsUIThread();

        PsiFile psiFile = PsiDocumentManager.getInstance(project).getPsiFile(document);
        if (psiFile == null) {
            return;
        }
        DaemonCodeAnalyzerInternal codeAnalyzer = DaemonCodeAnalyzerInternal.getInstanceEx(project);
        codeAnalyzer.cleanFileLevelHighlights(project, group, psiFile);

        MarkupModelEx markup = DocumentMarkupModel.forDocument(document, project, true);
        HighlightingSession session = HighlightingSessionImpl.getOrCreateHighlightingSession(psiFile, new DaemonProgressIndicator(), colorsScheme);
        BackgroundUpdateHighlightersUtilImpl.setHighlightersInRange(range, new ArrayList<>(highlights), markup, group, session);
    }
}
