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
package consulo.web.editor.impl.internal;

import com.vaadin.flow.component.html.Div;
import consulo.codeEditor.Editor;
import consulo.codeEditor.FoldRegionContent;
import consulo.colorScheme.EditorColorKey;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.document.Document;
import consulo.ui.color.ColorValue;
import consulo.web.ui.impl.internal.WebColors;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document.OutputSettings;
import org.jsoup.safety.Safelist;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * The element standing in for a fold region which only says what it shows - see
 * {@link consulo.codeEditor.ContentFoldRegionRenderer}. It lives in the layer of the component inlays, over a line the
 * placeholder of the region reserves.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
class WebContentFold {
    private static final AtomicInteger ourIds = new AtomicInteger();

    /**
     * The content comes out of the file which is open, so nothing of it may run in the page.
     */
    private static final Safelist SAFELIST = Safelist.relaxed()
        .addTags("hr", "details", "summary", "section", "article", "font", "tt", "kbd", "samp", "var", "s", "del", "ins", "center", "big")
        .addAttributes(":all", "class", "style")
        .addAttributes("font", "color")
        .addAttributes("a", "name")
        .addProtocols("a", "href", "psi_element", "#");

    private static final OutputSettings OUTPUT_SETTINGS = new OutputSettings().prettyPrint(false);

    private final String myId = "cf" + ourIds.incrementAndGet();
    private final Div myHost = new Div();
    private final Div myBody = new Div();

    private @Nullable String myHtml;

    WebContentFold() {
        myHost.addClassNames("arquill-component-inlay", "arquill-content-fold");
        myHost.getElement().setAttribute("data-arquill-component-inlay", myId);
        myBody.addClassName("arquill-content-fold-body");
        myHost.add(myBody);
    }

    String getId() {
        return myId;
    }

    Div getHost() {
        return myHost;
    }

    void update(Editor editor, FoldRegionContent content) {
        if (!content.html().equals(myHtml)) {
            myHtml = content.html();
            myBody.getElement().setProperty("innerHTML", Jsoup.clean(content.html(), "", SAFELIST, OUTPUT_SETTINGS));
        }

        EditorColorsScheme scheme = editor.getColorsScheme();
        TextAttributes text = scheme.getAttributes(content.textKey());
        TextAttributes code = scheme.getAttributes(content.codeKey());

        ColorValue textColor = text == null ? null : text.getForegroundColor();
        if (textColor == null) {
            textColor = scheme.getDefaultForeground();
        }

        setVariable("text", textColor);
        setVariable("link", color(scheme, content.linkColorKey()));
        setVariable("guide", color(scheme, content.guideColorKey()));
        setVariable("code", code == null ? null : code.getForegroundColor());
        setVariable("code-background", code == null ? null : code.getBackgroundColor());

        // the host is set in the font of the code, so its padding can be counted in columns of the code
        myHost.getStyle().set("font-family", "'" + scheme.getEditorFontName() + "', monospace");
        myHost.getStyle().set("font-size", scheme.getEditorFontSize() + "px");
        myHost.getStyle().set("padding-left", indentColumns(editor, content.indentOffset()) + "ch");
    }

    private void setVariable(String name, @Nullable ColorValue color) {
        // no value at all lets the stylesheet fall back
        myHost.getStyle().set("--arquill-content-fold-" + name, color == null ? null : WebColors.toCssColor(color));
    }

    private static @Nullable ColorValue color(EditorColorsScheme scheme, @Nullable EditorColorKey key) {
        return key == null ? null : scheme.getColor(key);
    }

    private static int indentColumns(Editor editor, int offset) {
        Document document = editor.getDocument();
        if (offset < 0 || offset > document.getTextLength()) {
            return 0;
        }

        CharSequence text = document.getCharsSequence();
        int tabSize = Math.max(1, editor.getSettings().getTabSize(editor.getProject()));
        int columns = 0;
        for (int i = document.getLineStartOffset(document.getLineNumber(offset)); i < offset; i++) {
            columns += text.charAt(i) == '\t' ? tabSize - columns % tabSize : 1;
        }
        return columns;
    }
}
