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
package consulo.lsp.ide.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.document.util.TextRange;
import consulo.ide.impl.idea.codeInsight.daemon.impl.IdentifierHighlighterPass;
import consulo.ide.impl.idea.codeInsight.highlighting.HighlightUsagesHandler;
import consulo.language.editor.TargetElementUtil;
import consulo.language.editor.TargetElementUtilExtender;
import consulo.language.editor.highlight.usage.HighlightUsagesHandlerBase;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiPolyVariantReference;
import consulo.language.psi.PsiReference;
import consulo.language.psi.ResolveResult;
import consulo.lsp.server.impl.internal.LspUsageHighlighter;
import consulo.lsp.server.impl.internal.LspUsages;
import consulo.util.lang.Couple;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * The same search the identifier highlighting of the editor does: a handler of the language first, then the usages
 * of the element the caret stands on.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspUsageHighlighterImpl implements LspUsageHighlighter {
    private static final Set<String> FLAGS =
        Set.of(TargetElementUtilExtender.ELEMENT_NAME_ACCEPTED, TargetElementUtilExtender.REFERENCED_ELEMENT_ACCEPTED);

    @Override
    @RequiredReadAction
    public LspUsages find(Editor editor, PsiFile file, int offset) {
        List<TextRange> read = new ArrayList<>();
        List<TextRange> write = new ArrayList<>();

        HighlightUsagesHandlerBase<PsiElement> handler = HighlightUsagesHandler.createCustomHandler(editor, file);
        if (handler != null) {
            List<PsiElement> targets = handler.getTargets();
            if (targets != null) {
                handler.computeUsages(targets);
                read.addAll(handler.getReadUsages());
                write.addAll(handler.getWriteUsages());
            }

            if (!handler.highlightReferences()) {
                return new LspUsages(read, write);
            }
        }

        PsiElement target = TargetElementUtil.findTargetElement(editor, FLAGS, offset);
        if (target != null) {
            collect(target, file, read, write);
        }
        else if (TargetElementUtil.findReference(editor, offset) instanceof PsiPolyVariantReference reference
            && reference.getElement().isValid()) {
            for (ResolveResult result : reference.multiResolve(false)) {
                PsiElement element = result.getElement();
                if (element != null && element.isValid()) {
                    collect(element, file, read, write);
                }
            }
        }
        return new LspUsages(read, write);
    }

    @RequiredReadAction
    private static void collect(PsiElement target, PsiFile file, List<TextRange> read, List<TextRange> write) {
        Couple<Collection<TextRange>> usages = IdentifierHighlighterPass.getHighlightUsages(target, file, true);
        read.addAll(usages.getFirst());
        write.addAll(usages.getSecond());
    }
}
