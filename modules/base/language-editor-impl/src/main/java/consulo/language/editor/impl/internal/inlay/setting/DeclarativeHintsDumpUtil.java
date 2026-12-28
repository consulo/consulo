package consulo.language.editor.impl.internal.inlay.setting;

import consulo.codeEditor.Editor;
import consulo.codeEditor.Inlay;
import consulo.language.editor.impl.internal.inlay.DeclarativeIndentedBlockInlayRenderer;
import consulo.language.editor.impl.internal.inlay.DeclarativeInlayRendererBase;
import consulo.language.editor.impl.internal.inlay.InlayPresentationList;
import consulo.language.editor.inlay.*;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Reads the hints written into the preview text of a provider: {@code /*<# text #>*&#47;} is a hint at its place,
 * {@code /*<# block [one] [two] #>*&#47;} are hints above the next line.
 * <p/>
 * Directives stand between the hints of a block, or are inserted into another one as {@code /*<#] fmt:... [text] [#>*&#47;}:
 * <ul>
 * <li>{@code fmt:colorKind=Parameter,fontSize=ABitSmallerThanInEditor} is the format of all the hints after it</li>
 * <li>{@code opt:start=option.id} and {@code opt:end} surround the hints of an option</li>
 * </ul>
 */
public final class DeclarativeHintsDumpUtil {
    private DeclarativeHintsDumpUtil() {
    }

    public static List<ExtractedHintInfo> extractHints(String source) throws ParserException {
        List<InlayDumpUtil.InlayData> extractedInlays = InlayDumpUtil.extractInlays(source);
        List<ExtractedHintInfo> extractedHints = new ArrayList<>();
        DeclarativeInlayPosition position = new DeclarativeInlayPosition.InlineInlayPosition(0, true);
        HintFormat hintFormat = HintFormat.DEFAULT;
        Deque<String> activeOptions = new ArrayDeque<>();

        int verticalPriorityCounter = 0;
        InlayContentParser inlayContentParser = new InlayContentParser();

        for (InlayDumpUtil.InlayData inlayData : extractedInlays) {
            int inlayOffset = inlayData.anchorOffset;
            InlayDumpUtil.InlayDumpPlacement renderType = inlayData.placement;
            String inlayContent = inlayData.content;

            if (renderType == InlayDumpUtil.InlayDumpPlacement.Inline) {
                position = new DeclarativeInlayPosition.InlineInlayPosition(inlayOffset, true);
            }
            else {
                position = new DeclarativeInlayPosition.AboveLineIndentedPosition(inlayOffset, verticalPriorityCounter++);
            }

            if (renderType == InlayDumpUtil.InlayDumpPlacement.Inline) {
                List<InlayPart> parts = inlayContentParser.parse("[" + inlayContent + "]");
                if (parts.isEmpty()) {
                    parseFail("Expected hint content");
                }
                else if (parts.size() == 1) {
                    InlayPart.HintContent contentPart = (InlayPart.HintContent) parts.get(0);
                    extractedHints.add(new ExtractedHintInfo(position, contentPart.text.trim(), hintFormat, List.copyOf(activeOptions)));
                }
                else {
                    if (inlayContent.isEmpty()) {
                        throw new ParserException("Inlay content is empty, but multiple parts found.");
                    }
                    if (inlayContent.charAt(0) != ']') {
                        parseFail("Expected ']', got '" + inlayContent.charAt(0) + "'. Perhaps there's unpaired unescaped ']' in your hint.");
                    }
                    if (inlayContent.charAt(inlayContent.length() - 1) != '[') {
                        parseFail("Expected '[', got '" + inlayContent.charAt(inlayContent.length() - 1) + "'. Perhaps there's unpaired unescaped ']' in your hint.");
                    }
                    String content = null;
                    int hintContentCounter = 0;
                    for (InlayPart part : parts) {
                        if (part instanceof InlayPart.Directive) {
                            hintFormat = parseDirective((InlayPart.Directive) part, hintFormat, activeOptions);
                        }
                        else if (part instanceof InlayPart.HintContent) {
                            hintContentCounter++;
                            String text = ((InlayPart.HintContent) part).text;
                            if (!text.isEmpty()) {
                                if (content != null) {
                                    parseFail("Only single hint ('[...]') is allowed in inline inlay");
                                }
                                content = text;
                            }
                        }
                    }
                    if (hintContentCounter > 3) {
                        parseFail("Only one hint is allowed in inline inlay");
                    }
                    if (content != null) {
                        extractedHints.add(new ExtractedHintInfo(position, content, hintFormat, List.copyOf(activeOptions)));
                    }
                }
            }
            else {
                List<InlayPart> parts = inlayContentParser.parse(inlayContent);
                for (InlayPart part : parts) {
                    if (part instanceof InlayPart.Directive) {
                        hintFormat = parseDirective((InlayPart.Directive) part, hintFormat, activeOptions);
                    }
                    else if (part instanceof InlayPart.HintContent) {
                        extractedHints.add(new ExtractedHintInfo(
                            position,
                            ((InlayPart.HintContent) part).text,
                            hintFormat,
                            List.copyOf(activeOptions)
                        ));
                    }
                }
            }
        }

        return extractedHints;
    }

    public static String dumpHints(String sourceText,
                                   Editor editor,
                                   Function<InlayPresentationList, String> renderer) {
        return InlayDumpUtil.dumpInlays(
            sourceText,
            editor,
            inlay -> inlay.getRenderer() instanceof DeclarativeInlayRendererBase<?>,
            (rendererInstance, inlay) -> {
                DeclarativeInlayRendererBase<?> declarativeRenderer = (DeclarativeInlayRendererBase<?>) rendererInstance;
                if (inlay.getPlacement() == Inlay.Placement.INLINE
                    || inlay.getPlacement() == Inlay.Placement.AFTER_LINE_END) {
                    List<InlayPresentationList> lists = declarativeRenderer.getPresentationLists();
                    if (lists.size() != 1) {
                        throw new RuntimeException("Inline declarative inlay must carry exactly one hint");
                    }
                    return renderer.apply(lists.get(0));
                }
                if (!(declarativeRenderer instanceof DeclarativeIndentedBlockInlayRenderer)) {
                    throw new AssertionError("Expected block renderer");
                }
                List<InlayPresentationList> lists = declarativeRenderer.getPresentationLists();
                if (lists.isEmpty()) {
                    throw new RuntimeException("Declarative inlay renderer must carry at least one hint");
                }
                StringBuilder sb = new StringBuilder();
                sb.append('[').append(renderer.apply(lists.get(0))).append(']');
                for (int i = 1; i < lists.size(); i++) {
                    sb.append(' ').append('[').append(renderer.apply(lists.get(i))).append(']');
                }
                return sb.toString();
            },
            0,
            true
        );
    }

    private static void parseFail(String msg) {
        throw new ParserException(msg);
    }

    private static HintFormat parseDirective(InlayPart.Directive directive, HintFormat format, Deque<String> activeOptions) {
        switch (directive.id) {
            case "fmt":
                return parseFmtDirective(directive, format);
            case "opt":
                parseOptDirective(directive, activeOptions);
                return format;
            default:
                throw new ParserException("Unknown directive '" + directive.id + "'");
        }
    }

    private static void parseOptDirective(InlayPart.Directive directive, Deque<String> activeOptions) {
        for (Pair<String, @Nullable String> opt : directive.options) {
            String value = opt.getSecond();
            switch (opt.getFirst().toLowerCase(Locale.ROOT)) {
                case "start":
                    if (value == null) {
                        throw new ParserException("Expected value for directive option '" + opt.getFirst() + "'");
                    }
                    activeOptions.addLast(value);
                    break;
                case "end":
                    if (value != null || activeOptions.isEmpty()) {
                        parseFail("Unexpected directive option '" + opt.getFirst() + "'");
                    }
                    activeOptions.removeLast();
                    break;
                default:
                    parseFail("Unknown directive option '" + opt.getFirst() + "'");
            }
        }
    }

    private static HintFormat parseFmtDirective(InlayPart.Directive directive, HintFormat currentFormat) {
        HintFormat newFormat = currentFormat;
        for (Pair<String, @Nullable String> opt : directive.options) {
            String key = opt.getFirst().toLowerCase(Locale.ROOT);
            String value = opt.getSecond();
            if (value == null) {
                throw new ParserException("Expected value for directive option '" + key + "'");
            }
            switch (key) {
                case "colorkind":
                    newFormat = newFormat.withColorKind(Enum.valueOf(HintColorKind.class, value));
                    break;
                case "fontsize":
                    newFormat = newFormat.withFontSize(Enum.valueOf(HintFontSize.class, value));
                    break;
                case "marginpadding":
                    newFormat = newFormat.withHorizontalMargin(Enum.valueOf(HintMarginPadding.class, value));
                    break;
                default:
                    parseFail("Unknown declarative hint 'fmt' directive option '" + key + "'");
            }
        }
        return newFormat;
    }

    public static class ExtractedHintInfo {
        public final DeclarativeInlayPosition position;
        public final String text;
        public final HintFormat hintFormat;
        /**
         * The ids of the options which all have to be on for the hint.
         */
        public final List<String> options;

        public ExtractedHintInfo(DeclarativeInlayPosition position, String text, HintFormat hintFormat, List<String> options) {
            this.position = position;
            this.text = text;
            this.hintFormat = hintFormat;
            this.options = options;
        }
    }

    public static class ParserException extends RuntimeException {
        public ParserException(String message) {
            super(message);
        }
    }

    private interface InlayPart {
        class HintContent implements InlayPart {
            final String text;

            HintContent(String text) {
                this.text = text;
            }
        }

        class Directive implements InlayPart {
            final String id;
            final List<Pair<String, @Nullable String>> options;

            Directive(String id, List<Pair<String, @Nullable String>> options) {
                this.id = id;
                this.options = options;
            }
        }
    }

    private static class InlayContentParser {
        private String text;
        private int offset;
        private final List<InlayPart> inlayParts = new ArrayList<>();
        private String currentDirId;
        private String currentOptKey;
        private @Nullable String currentOptValue;
        private final StringBuilder contentBuilder = new StringBuilder();

        public List<InlayPart> parse(String text) {
            this.text = text;
            this.offset = 0;
            inlayParts.clear();
            parseMeta();
            return new ArrayList<>(inlayParts);
        }

        private void parseMeta() {
            while (hasNextChar()) {
                char ch = nextChar();
                if (ch == '[') {
                    parseContent();
                }
                else if (Character.isJavaIdentifierStart(ch)) {
                    offset--;
                    parseDir();
                }
                else if (Character.isWhitespace(ch)) {
                    // skip
                }
                else {
                    fail("Unexpected meta character '" + ch + "'");
                }
            }
        }

        private void parseContent() {
            contentBuilder.setLength(0);
            int nestingLevel = 1;
            while (hasNextChar()) {
                char ch = nextChar();
                if (ch == '[') {
                    nestingLevel++;
                    contentBuilder.append(ch);
                }
                else if (ch == ']') {
                    nestingLevel--;
                    if (nestingLevel > 0) {
                        contentBuilder.append(ch);
                    }
                    else {
                        inlayParts.add(new InlayPart.HintContent(contentBuilder.toString()));
                        return;
                    }
                }
                else if (ch == '\\') {
                    parseContentEscape();
                }
                else {
                    contentBuilder.append(ch);
                }
            }
            fail("Expected ']'\n  in '" + text + "'");
        }

        private void parseContentEscape() {
            if (!hasNextChar()) fail("Expected character after '\\\\'");
            char ch = nextChar();
            if (ch == '\\' || ch == '[' || ch == ']') {
                contentBuilder.append(ch);
            }
            else {
                fail("Unknown escape sequence '\\" + ch + "'");
            }
        }

        private void parseDir() {
            parseDirId();
            List<Pair<String, @Nullable String>> opts = new ArrayList<>();
            boolean more;
            do {
                more = parseDirOpt();
                opts.add(Pair.create(currentOptKey, currentOptValue));
            }
            while (more);
            inlayParts.add(new InlayPart.Directive(currentDirId, opts));
        }

        private void parseDirId() {
            int start = offset;
            while (hasNextChar()) {
                char ch = nextChar();
                if (ch == ':') {
                    currentDirId = text.substring(start, offset - 1);
                    return;
                }
                else if (!Character.isJavaIdentifierPart(ch)) {
                    fail("Unexpected character '" + ch + "' in directive id");
                }
            }
            fail("Expected ':' after directive id");
        }

        private boolean parseDirOpt() {
            currentOptValue = null;
            return parseDirOptKey() && parseDirOptValue();
        }

        /**
         * @return whether a value follows the key
         */
        private boolean parseDirOptKey() {
            skipWhitespace();
            int start = offset;
            if (hasNextChar()) {
                char ch = nextChar();
                if (!Character.isJavaIdentifierStart(ch)) {
                    fail("Expected valid java identifier start char, got '" + ch + "'");
                }
            }
            while (hasNextChar()) {
                char ch = nextChar();
                if (ch == '=') {
                    currentOptKey = text.substring(start, offset - 1);
                    return true;
                }
                else if (Character.isWhitespace(ch)) {
                    currentOptKey = text.substring(start, offset - 1);
                    return false;
                }
                else if (!Character.isJavaIdentifierPart(ch)) {
                    fail("Unexpected character '" + ch + "' in directive key");
                }
            }
            currentOptKey = text.substring(start, offset);
            return false;
        }

        private boolean parseDirOptValue() {
            int start = offset;
            while (hasNextChar()) {
                char ch = nextChar();
                if (ch == ',') {
                    currentOptValue = text.substring(start, offset - 1);
                    return true;
                }
                else if (Character.isWhitespace(ch)) {
                    currentOptValue = text.substring(start, offset - 1);
                    return false;
                }
            }
            currentOptValue = text.substring(start, offset);
            return false;
        }

        private void fail(String msg) {
            parseFail(msg + "\n  at " + offset + "\n  in '" + text + "'");
        }

        private char nextChar() {
            return text.charAt(offset++);
        }

        private boolean hasNextChar() {
            return offset < text.length();
        }

        private void skipWhitespace() {
            while (hasNextChar() && Character.isWhitespace(text.charAt(offset))) {
                offset++;
            }
        }
    }
}
