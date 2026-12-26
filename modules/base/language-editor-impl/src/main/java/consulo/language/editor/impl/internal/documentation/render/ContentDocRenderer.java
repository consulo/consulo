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
package consulo.language.editor.impl.internal.documentation.render;

import consulo.codeEditor.ContentFoldRegionRenderer;
import consulo.codeEditor.CustomFoldRegion;
import consulo.codeEditor.DefaultLanguageHighlighterColors;
import consulo.codeEditor.FoldRegionContent;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.platform.Platform;
import consulo.ui.RelativePoint2D;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ComponentEvent;
import consulo.ui.event.details.ModifiedInputDetails;
import consulo.ui.ex.RelativePoint;

/**
 * Only says what the comment reads - the frontend lays it out and draws it.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public class ContentDocRenderer extends DocRenderer implements ContentFoldRegionRenderer {
    private int myWidth;
    private int myHeight;

    public ContentDocRenderer(DocRenderItem item) {
        super(item);
    }

    @Override
    protected void invalidate(boolean updateSize, boolean updateContent) {
        // the size stays the last one until the frontend has laid the new content out, so the text below does not jump
    }

    @Override
    public FoldRegionContent getContent(CustomFoldRegion region) {
        String text = myItem.getTextToRender();
        return new FoldRegionContent(
            text == null ? CodeInsightLocalize.docRenderLoadingText().get() : text,
            calcIndentOffset(),
            DefaultLanguageHighlighterColors.DOC_COMMENT,
            DefaultLanguageHighlighterColors.DOC_CODE_INLINE,
            DefaultLanguageHighlighterColors.DOC_COMMENT_LINK,
            DefaultLanguageHighlighterColors.DOC_COMMENT_GUIDE
        );
    }

    @Override
    public void setContentSize(int width, int height) {
        myWidth = Math.max(0, width);
        myHeight = Math.max(0, height);
    }

    @Override
    public int calcWidthInPixels(CustomFoldRegion region) {
        return myWidth;
    }

    @Override
    public int calcHeightInPixels(CustomFoldRegion region) {
        return myHeight;
    }

    @Override
    @RequiredUIAccess
    public void handleLinkClick(CustomFoldRegion region, String href, ComponentEvent<?> event) {
        activateLink(href, isNavigation(event), RelativePoint.from(RelativePoint2D.of(event)));
    }

    private static boolean isNavigation(ComponentEvent<?> event) {
        return event.getInputDetails() instanceof ModifiedInputDetails details
            && (Platform.current().os().isMac() ? details.withMeta() : details.withCtrl());
    }
}
