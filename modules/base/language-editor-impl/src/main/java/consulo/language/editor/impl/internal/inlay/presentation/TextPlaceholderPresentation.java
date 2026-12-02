// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.inlay.presentation;

import consulo.codeEditor.impl.util.EditorImplUtil;
import consulo.colorScheme.TextAttributes;
import consulo.language.editor.impl.internal.inlay.InlayTextMetrics;
import consulo.language.editor.impl.internal.inlay.InlayTextMetricsStorage;
import consulo.language.editor.inlay.BasePresentation;
import consulo.ui.annotation.RequiredUIAccess;

import java.awt.*;

public class TextPlaceholderPresentation extends BasePresentation {
    private final int length;
    private final InlayTextMetricsStorage textMetricsStorage;
    private final boolean small;

    public TextPlaceholderPresentation(int length, InlayTextMetricsStorage textMetricsStorage, boolean small) {
        this.length = length;
        this.textMetricsStorage = textMetricsStorage;
        this.small = small;
    }

    @Override
    @RequiredUIAccess
    public int getWidth() {
        return EditorImplUtil.getPlainSpaceWidth(textMetricsStorage.getEditor()) * length;
    }

    @Override
    @RequiredUIAccess
    public int getHeight() {
        return getMetrics().fontHeight();
    }

    @RequiredUIAccess
    private InlayTextMetrics getMetrics() {
        return textMetricsStorage.getFontMetrics(small);
    }

    @Override
    @RequiredUIAccess
    public void paint(Graphics2D g, TextAttributes attributes) {
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length; i++) {
            sb.append(' ');
        }
        return sb.toString();
    }
}
