// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.highlight;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.progress.ProgressIndicator;
import consulo.codeEditor.Editor;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributesKey;
import consulo.document.Document;
import consulo.document.util.ProperTextRange;
import consulo.document.util.TextRange;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.ObjectUtil;
import consulo.language.Language;
import consulo.language.ast.IElementType;
import consulo.language.ast.IFileElementType;
import consulo.language.ast.ILazyParseableElementType;
import consulo.language.editor.highlight.SyntaxHighlighter;
import consulo.language.editor.highlight.SyntaxHighlighterFactory;
import consulo.language.editor.impl.highlight.HighlightInfoProcessor;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.editor.rawHighlight.HighlightInfoHolder;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.language.psi.SyntaxTraverser;
import consulo.project.Project;
import consulo.util.collection.TreeTraversal;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class ChameleonSyntaxHighlightingPass extends ProgressableTextEditorHighlightingPass {
    static final Object CHAMELEON_SYNTAX_TOOL_ID = ObjectUtil.sentinel("CHAMELEON_SYNTAX_TOOL_ID");

    private final ProperTextRange myPriorityRange;
    private final HighlightInfoUpdater myHighlightInfoUpdater;
    private volatile List<HighlightInfo> myHighlights = List.of();

    @RequiredReadAction
    ChameleonSyntaxHighlightingPass(
        Project project,
        PsiFile file,
        Document document,
        ProperTextRange restrictRange,
        ProperTextRange priorityRange,
        @Nullable Editor editor,
        HighlightInfoUpdater highlightInfoUpdater
    ) {
        super(project, document, "Chameleon", file, editor, restrictRange, false, HighlightInfoProcessor.getEmpty());
        myPriorityRange = priorityRange;
        myHighlightInfoUpdater = highlightInfoUpdater;
    }

    @Override
    public List<HighlightInfo> getInfos() {
        return myHighlights;
    }

    @Override
    @RequiredReadAction
    public void collectInformationWithProgress(ProgressIndicator progress) {
        SyntaxTraverser<PsiElement> s = SyntaxTraverser.psiTraverser(myFile).filter(o -> {
            IElementType type = PsiUtilCore.getElementType(o);
            return type instanceof ILazyParseableElementType && !(type instanceof IFileElementType);
        });

        List<PsiElement> lazyOutside = new ArrayList<>(100);
        List<PsiElement> lazyInside = new ArrayList<>(100);

        for (PsiElement e : s) {
            (e.getTextRange().intersects(myPriorityRange) ? lazyInside : lazyOutside).add(e);
        }
        List<HighlightInfo> highlights = new ArrayList<>();
        Consumer<ManagedHighlighterRecycler> recyclerConsumer = invalidPsiRecycler -> {
            visitElements(lazyInside, highlights, invalidPsiRecycler);
            visitElements(lazyOutside, highlights, invalidPsiRecycler);
        };
        if (myHighlightInfoUpdater instanceof HighlightInfoUpdaterImpl impl) {
            impl.runWithInvalidPsiRecycler(myHighlightingSession, HighlightInfoUpdaterImpl.WhatTool.CHAMELEON_SYNTAX, recyclerConsumer);
        }
        else {
            ManagedHighlighterRecycler.runWithRecycler(myHighlightingSession, "ChameleonSyntaxHighlightingPass", recyclerConsumer);
        }
        myHighlights = List.copyOf(highlights);
        setProgressLimit(1);
        advanceProgress(1);
    }

    @RequiredReadAction
    private void visitElements(
        List<? extends PsiElement> elements,
        List<? super HighlightInfo> allHighlights,
        ManagedHighlighterRecycler invalidPsiRecycler
    ) {
        for (PsiElement element : elements) {
            List<HighlightInfo> highlights = collectHighlights(element);
            myHighlightInfoUpdater.psiElementVisited(CHAMELEON_SYNTAX_TOOL_ID, element, highlights, getDocument(), myFile, myProject,
                myHighlightingSession, invalidPsiRecycler);
            allHighlights.addAll(highlights);
        }
    }

    @RequiredReadAction
    private List<HighlightInfo> collectHighlights(PsiElement element) {
        EditorColorsScheme scheme = ObjectUtil.notNull(getColorsScheme(), EditorColorsManager.getInstance().getGlobalScheme());

        Language language = ILazyParseableElementType.LANGUAGE_KEY.get(element.getNode());
        if (language == null) {
            return List.of();
        }

        HighlightInfoHolder holder = new HighlightInfoHolder(myFile, List.of());
        SyntaxHighlighter syntaxHighlighter = SyntaxHighlighterFactory.getSyntaxHighlighter(language, myProject, myFile.getVirtualFile());
        for (PsiElement token : SyntaxTraverser.psiTraverser(element).traverse(TreeTraversal.LEAVES_DFS)) {
            TextRange tokenRange = token.getTextRange();
            if (tokenRange.isEmpty()) {
                continue;
            }
            IElementType type = PsiUtilCore.getElementType(token);
            TextAttributesKey[] keys = type == null ? TextAttributesKey.EMPTY_ARRAY : syntaxHighlighter.getTokenHighlights(type);
            List<HighlightInfo> infos =
                InjectedLanguageFragmentSyntaxUtil.addSyntaxInjectedFragmentInfo(scheme, tokenRange, keys, CHAMELEON_SYNTAX_TOOL_ID);
            for (HighlightInfo info : infos) {
                holder.add(info);
            }
        }
        List<HighlightInfo> highlights = new ArrayList<>(holder.size());
        for (int i = 0; i < holder.size(); i++) {
            highlights.add(holder.get(i));
        }
        return highlights;
    }

    @Override
    @RequiredUIAccess
    protected void applyInformationWithProgress() {
    }

    @Override
    public @Nullable String getPresentableName() {
        return null; // do not show progress for
    }
}
