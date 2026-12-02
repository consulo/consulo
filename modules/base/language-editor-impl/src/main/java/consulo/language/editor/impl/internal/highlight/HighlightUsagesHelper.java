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
package consulo.language.editor.impl.internal.highlight;

import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.language.editor.highlight.usage.HighlightUsagesHandlerBase;
import consulo.language.editor.highlight.usage.HighlightUsagesHandlerFactory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.util.lang.xml.XmlStringUtil;
import org.jspecify.annotations.Nullable;

/**
 * What highlighting the usages at the caret of an editor needs: the handler a language provides for the caret, and
 * the text of a highlighted line shown on the error stripe.
 */
public final class HighlightUsagesHelper {
    private HighlightUsagesHelper() {
    }

    /**
     * @return the handler a language provides for the caret of the editor, such as one highlighting the exit points of a
     * method; null when none does
     */
    public static @Nullable HighlightUsagesHandlerBase<PsiElement> createCustomHandler(Editor editor, PsiFile file) {
        return file.getApplication().getExtensionPoint(HighlightUsagesHandlerFactory.class)
            .computeSafeIfAny(it -> it.createHighlightUsagesHandler(editor, file));
    }

    public static String getLineTextErrorStripeTooltip(Document document, int offset, boolean escape) {
        int lineNumber = document.getLineNumber(offset);
        int lineStartOffset = document.getLineStartOffset(lineNumber);
        int lineEndOffset = document.getLineEndOffset(lineNumber);
        int lineFragmentEndOffset = Math.min(lineStartOffset + 140, lineEndOffset);
        String lineText = document.getText().substring(lineStartOffset, lineFragmentEndOffset);
        if (lineFragmentEndOffset != lineEndOffset) {
            lineText = lineText.trim() + "...";
        }
        return "  " + (escape ? XmlStringUtil.escapeText(lineText.trim()) : lineText.trim()) + "  ";
    }
}
