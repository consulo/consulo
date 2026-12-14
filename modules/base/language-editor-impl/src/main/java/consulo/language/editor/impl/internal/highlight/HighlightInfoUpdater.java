// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.highlight;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.language.editor.impl.highlight.HighlightingSession;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.file.FileViewProvider;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.project.Project;

import java.util.Collection;
import java.util.List;

@ServiceAPI(ComponentScope.PROJECT)
public abstract class HighlightInfoUpdater {
    public static HighlightInfoUpdater getInstance(Project project) {
        return project.getInstance(HighlightInfoUpdater.class);
    }

    /**
     * Tool {@code toolId} has generated (maybe empty) {@code newInfos} highlights during visiting PsiElement {@code visitedPsiElement}.
     * Remove all highlights that this tool had generated earlier during visiting this psi element, and replace them with {@code newInfosGenerated}
     * Do not read below, it's very private and just for me
     *
     * @param toolId one of
     *               {@code String}: the tool is a {@link consulo.language.editor.inspection.LocalInspectionTool} with its {@link consulo.language.editor.inspection.LocalInspectionTool#getShortName()}==toolId
     *               {@code Class<? extends Annotator>}: the tool is an {@link consulo.language.editor.annotation.Annotator} of the corresponding class
     *               {@code Class<? extends HighlightVisitor>}: the tool is a {@link consulo.language.editor.rawHighlight.HighlightVisitor} of the corresponding class
     *               {@code Object}: injection or chameleon syntax
     */
    public abstract void psiElementVisited(
        Object toolId,
        PsiElement visitedPsiElement,
        List<? extends HighlightInfo> newInfos,
        Document hostDocument,
        PsiFile psiFile,
        Project project,
        HighlightingSession session,
        ManagedHighlighterRecycler invalidElementRecycler
    );

    public void removeInfosForInjectedFilesOtherThan(
        PsiFile hostPsiFile,
        TextRange restrictRange,
        HighlightingSession highlightingSession,
        Collection<? extends FileViewProvider> liveInjectedFiles
    ) {
    }

    /**
     * {@link HighlightInfoUpdater} which doesn't update markup model. Useful for obtaining highlighting without showing anything
     */
    public static final HighlightInfoUpdater EMPTY = new HighlightInfoUpdater() {
        @Override
        public void psiElementVisited(
            Object toolId,
            PsiElement visitedPsiElement,
            List<? extends HighlightInfo> newInfos,
            Document hostDocument,
            PsiFile psiFile,
            Project project,
            HighlightingSession session,
            ManagedHighlighterRecycler invalidElementRecycler
        ) {
        }
    };
}
