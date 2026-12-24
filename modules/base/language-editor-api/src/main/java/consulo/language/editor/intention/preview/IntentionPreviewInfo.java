// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.language.editor.intention.preview;

import consulo.application.util.HtmlBuilder;
import consulo.application.util.HtmlChunk;
import consulo.colorScheme.TextAttributesKey;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.NavigatablePsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiNamedElement;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.Pair;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Possible result for IntentionPreview.
 * <p>
 * Not intended to be implemented outside of this file.
 */
public interface IntentionPreviewInfo {
    /**
     * No intention preview is available.
     */
    IntentionPreviewInfo EMPTY = new IntentionPreviewInfo() {
        @Override
        public String toString() {
            return "EMPTY";
        }
    };

    /**
     * Try to use fallback mechanism for intention preview instead.
     * Do not use this directly
     */
    IntentionPreviewInfo FALLBACK_DIFF = new IntentionPreviewInfo() {
        @Override
        public String toString() {
            return "FALLBACK";
        }
    };

    /**
     * Changes in the file copy should be displayed as intention preview. Differences in leading/trailing
     * whitespaces will be shown only if there are no other differences. Otherwise, whitespaces will be trimmed before shown the diff.
     */
    IntentionPreviewInfo DIFF = new IntentionPreviewInfo() {
        @Override
        public String toString() {
            return "DIFF";
        }
    };

    /**
     * Changes in the file copy should be displayed as intention preview, without trimming any whitespaces.
     */
    IntentionPreviewInfo DIFF_NO_TRIM = new IntentionPreviewInfo() {
        @Override
        public String toString() {
            return "DIFF_NO_TRIM";
        }
    };

    /**
     * Diff preview for multiple files. UI may show only some of them if there are too many.
     */
    final class MultiFileDiff implements IntentionPreviewInfo {
        private final List<CustomDiff> myDiffs;

        public MultiFileDiff(List<CustomDiff> diffs) {
            myDiffs = diffs;
        }

        /**
         * @return list of individual CustomDiff objects to display
         */
        public List<CustomDiff> getDiffs() {
            return myDiffs;
        }
    }

    final class ModernDiff implements IntentionPreviewInfo {
        private final List<DiffInfo> myDiffs;
        private final @Nullable String myHighlightingMessage;
        private final @Nullable String myInspectionTitle;
        private final @Nullable String myCurrentContextDisplayName;

        public ModernDiff(
            List<DiffInfo> diffs,
            @Nullable String highlightingMessage,
            @Nullable String inspectionTitle,
            @Nullable String currentContextDisplayName
        ) {
            myDiffs = diffs;
            myHighlightingMessage = highlightingMessage;
            myInspectionTitle = inspectionTitle;
            myCurrentContextDisplayName = currentContextDisplayName;
        }

        public ModernDiff(List<DiffInfo> diffs) {
            this(diffs, null, null, null);
        }

        public List<DiffInfo> getDiffs() {
            return myDiffs;
        }

        public @Nullable String getHighlightingHtml() {
            return myHighlightingMessage;
        }

        public @Nullable String getInspectionTitle() {
            return myInspectionTitle;
        }

        public @Nullable String getCurrentContextDisplayName() {
            return myCurrentContextDisplayName;
        }

        public static final class DiffInfo {
            private final String myOriginalText;
            private final List<Pair<TextRange, TextAttributesKey>> myOriginalHighlighters;
            private final String myModifiedText;
            private final List<Pair<TextRange, TextAttributesKey>> myModifiedHighlighters;
            private final @Nullable String myFileName;
            private final @Nullable String myFilePath;
            private final FileType myFileType;
            private final int myStartLineIndex;

            public DiffInfo(
                String originalText,
                List<Pair<TextRange, TextAttributesKey>> originalHighlighters,
                String modifiedText,
                List<Pair<TextRange, TextAttributesKey>> modifiedHighlighters,
                @Nullable String fileName,
                @Nullable String filePath,
                FileType fileType,
                int startLineIndex
            ) {
                myOriginalText = originalText;
                myOriginalHighlighters = originalHighlighters;
                myModifiedText = modifiedText;
                myModifiedHighlighters = modifiedHighlighters;
                myFileName = fileName;
                myFilePath = filePath;
                myFileType = fileType;
                myStartLineIndex = startLineIndex;
            }

            public String getOriginalText() {
                return myOriginalText;
            }

            public String getModifiedText() {
                return myModifiedText;
            }

            public @Nullable String getFileName() {
                return myFileName;
            }

            public @Nullable String getFilePath() {
                return myFilePath;
            }

            public FileType getFileType() {
                return myFileType;
            }

            public int getStartLineIndex() {
                return myStartLineIndex;
            }

            public List<Pair<TextRange, TextAttributesKey>> getOriginalHighlighters() {
                return myOriginalHighlighters;
            }

            public List<Pair<TextRange, TextAttributesKey>> getModifiedHighlighters() {
                return myModifiedHighlighters;
            }
        }
    }

    /**
     * Diff preview where original text and new text are explicitly specified.
     * Could be used to generate custom diff previews (e.g. when changes are to be applied to another file).
     * <p>
     * In most of the cases, original text could be empty, so simply the new text will be displayed.
     * However, sometimes you may provide carefully crafted original and new text, in order to get some diff highlighting
     * (added/removed parts).
     */
    final class CustomDiff implements IntentionPreviewInfo {
        private final FileType myFileType;
        private final String myOrigText;
        private final String myModifiedText;
        private final @Nullable String myFileName;
        private final boolean myLineNumbers;

        /**
         * Construct a custom diff. Please prefer another constructor and specify a file name if it's applicable.
         *
         * @param type         file type, used for highlighting
         * @param origText     original file text
         * @param modifiedText changed file text
         */
        public CustomDiff(FileType type, String origText, String modifiedText) {
            this(type, null, origText, modifiedText);
        }

        /**
         * @param type         file type, used for highlighting
         * @param name         file name, can be displayed to user if specified
         * @param origText     original file text
         * @param modifiedText changed file text
         */
        public CustomDiff(FileType type, @Nullable String name, String origText, String modifiedText) {
            this(type, name, origText, modifiedText, false);
        }

        /**
         * @param type         file type, used for highlighting
         * @param name         file name, can be displayed to user if specified
         * @param origText     original file text
         * @param modifiedText changed file text
         * @param lineNumbers  if true then diff will display line numbers
         */
        public CustomDiff(FileType type, @Nullable String name, String origText, String modifiedText, boolean lineNumbers) {
            myFileType = type;
            myFileName = name;
            myOrigText = origText;
            myModifiedText = modifiedText;
            myLineNumbers = lineNumbers;
        }

        public boolean showLineNumbers() {
            return myLineNumbers;
        }

        public @Nullable String fileName() {
            return myFileName;
        }

        public FileType fileType() {
            return myFileType;
        }

        public String originalText() {
            return myOrigText;
        }

        public String modifiedText() {
            return myModifiedText;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            if (this == o) {
                return true;
            }
            if (o == null || getClass() != o.getClass()) {
                return false;
            }

            CustomDiff diff = (CustomDiff) o;
            return myLineNumbers == diff.myLineNumbers
                && myFileType.equals(diff.myFileType)
                && myOrigText.equals(diff.myOrigText)
                && myModifiedText.equals(diff.myModifiedText)
                && Objects.equals(myFileName, diff.myFileName);
        }

        @Override
        public int hashCode() {
            int result = myFileType.hashCode();
            result = 31 * result + myOrigText.hashCode();
            result = 31 * result + myModifiedText.hashCode();
            result = 31 * result + Objects.hashCode(myFileName);
            result = 31 * result + Boolean.hashCode(myLineNumbers);
            return result;
        }

        @Override
        public String toString() {
            return "CustomDiff{" +
                "myFileType=" + myFileType +
                ", myOrigText='" + myOrigText + '\'' +
                ", myModifiedText='" + myModifiedText + '\'' +
                ", myFileName='" + myFileName + '\'' +
                ", myLineNumbers=" + myLineNumbers +
                '}';
        }
    }

    /**
     * Kind of information displayed in HTML preview
     */
    enum InfoKind {
        /**
         * Informational preview (default)
         */
        INFORMATION,
        /**
         * Error
         */
        ERROR
    }

    /**
     * HTML description. Here are some advices:
     * <ul>
     *   <li>In general, avoid using {@link HtmlChunk#raw(String)}.</li>
     *   <li>Note that the description pane has fixed width.
     *   Try to make the description not very long to avoid vertical scrollbar, as it's hardly possible to scroll it.</li>
     *   <li>In general, any user interaction with the description pane is hardly possible, as if you move the mouse it’s likely
     *   that preview for another item will be displayed. Also, preview is mostly useful for keyboard users, as it’s usually
     *   displayed as a reaction on Alt+Enter. So adding clickable links or buttons there is not a good idea.</li>
     *   <li>When possible, use generic preview methods available in {@link IntentionPreviewInfo} (e.g., {@link #rename(PsiFile, String)},
     *   {@link #navigate(NavigatablePsiElement)}, {@link #movePsi(PsiNamedElement, PsiNamedElement)},
     *   {@link #moveMultiplePsi(List, PsiNamedElement)}). They provide uniform preview for common cases.</li>
     * </ul>
     */
    final class Html implements IntentionPreviewInfo {
        private final HtmlChunk myContent;
        private final InfoKind myInfoKind;

        /**
         * Construct description from HtmlChunk
         *
         * @param content description content
         */
        public Html(HtmlChunk content) {
            this(content, InfoKind.INFORMATION);
        }

        /**
         * Construct description from HtmlChunk
         *
         * @param content  description content
         * @param infoKind kind of description box (may affect visual representation)
         */
        public Html(HtmlChunk content, InfoKind infoKind) {
            myContent = content;
            myInfoKind = infoKind;
        }

        /**
         * Construct description from raw HTML string
         *
         * @param contentHtml raw HTML content
         */
        public Html(String contentHtml) {
            this(HtmlChunk.raw(contentHtml));
        }

        /**
         * @return HTML content
         */
        public HtmlChunk content() {
            return myContent;
        }

        public InfoKind infoKind() {
            return myInfoKind;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            if (this == o) {
                return true;
            }
            if (o == null || getClass() != o.getClass()) {
                return false;
            }

            Html html = (Html) o;
            return myContent.toString().equals(html.myContent.toString()) && myInfoKind == html.myInfoKind;
        }

        @Override
        public int hashCode() {
            return 31 * myContent.toString().hashCode() + myInfoKind.hashCode();
        }

        @Override
        public String toString() {
            return "HTML [content=" + myContent + ", infoKind=" + myInfoKind + "]";
        }
    }

    /**
     * @param file    file to be renamed
     * @param newName new file name (with extension)
     * @return a preview that visualizes the file rename
     */
    static IntentionPreviewInfo rename(PsiFile file, String newName) {
        return rename(Objects.requireNonNull(file.getVirtualFile()), newName);
    }

    /**
     * @param file    file to be renamed
     * @param newName new file name (with extension)
     * @return a preview that visualizes the file rename
     */
    static IntentionPreviewInfo rename(VirtualFile file, String newName) {
        HtmlChunk fragment = new HtmlBuilder()
            .append(file.getName())
            .append(" ").append(HtmlChunk.htmlEntity("&rarr;")).append(" ")
            .append(newName)
            .toFragment();
        return new Html(fragment.wrapWith("p"));
    }

    /**
     * @param file      file to be moved
     * @param directory target directory
     * @return a preview that visualizes the file move
     */
    static IntentionPreviewInfo moveToDirectory(VirtualFile file, VirtualFile directory) {
        String location = VirtualFileUtil.getRelativeLocation(directory, file.getParent());
        if (location == null) {
            location = directory.getPath();
        }
        HtmlBuilder builder = new HtmlBuilder()
            .append(file.getName())
            .append(" ").append(HtmlChunk.htmlEntity("&rarr;")).append(" ")
            .append(location);
        return new Html(builder.wrapWith("p"));
    }

    /**
     * @param source PsiElement to move
     * @param target target PsiElement
     * @return a presentation describing moving of source element to the target
     */
    static IntentionPreviewInfo movePsi(PsiNamedElement source, PsiNamedElement target) {
        HtmlChunk moveFragment = getHtmlMoveFragment(source.getName(), target.getName());
        return new Html(moveFragment.wrapWith("p"));
    }

    /**
     * @param sources List of PsiElements to move
     * @param target  target PsiElement
     * @return a presentation describing moving of source elements to the target
     */
    static IntentionPreviewInfo moveMultiplePsi(List<PsiNamedElement> sources, PsiNamedElement target) {
        return moveMultiplePsi(sources, target, null);
    }

    /**
     * @param sources            List of PsiElements to move
     * @param target             target PsiElement
     * @param explicitTargetName Explicit name of the target element to be displayed; if null {@code target.getName()} will be used instead
     * @return a presentation describing moving of source elements to the target
     */
    static IntentionPreviewInfo moveMultiplePsi(
        List<PsiNamedElement> sources,
        PsiNamedElement target,
        @Nullable String explicitTargetName
    ) {
        HtmlBuilder builder = new HtmlBuilder();

        builder.appendWithSeparators(
            HtmlChunk.br(),
            ContainerUtil.map(
                sources,
                source -> getHtmlMoveFragment(source.getName(), explicitTargetName == null ? target.getName() : explicitTargetName)
            )
        );

        return new Html(builder.wrapWith("p"));
    }

    private static HtmlChunk getHtmlMoveFragment(@Nullable String sourceName, @Nullable String targetName) {
        return new HtmlBuilder()
            .append(Objects.requireNonNull(sourceName))
            .append(" ").append(HtmlChunk.htmlEntity("&rarr;")).append(" ")
            .append(Objects.requireNonNull(targetName))
            .toFragment();
    }

    /**
     * @param target target element to navigate to
     * @return a presentation describing that the action will navigate to the specified target element
     */
    static IntentionPreviewInfo navigate(NavigatablePsiElement target) {
        PsiFile file = target.getContainingFile();
        int offset = target.getTextOffset();
        return navigate(file, offset);
    }

    /**
     * @param file   file to navigate to
     * @param offset offset within file to navigate to
     * @return a presentation describing that the action will navigate to the specified target element
     */
    static Html navigate(PsiFile file, int offset) {
        return new Html(navigatePreviewHtmlChunk(file, offset).wrapWith("p"));
    }

    static HtmlChunk navigatePreviewHtmlChunk(PsiFile file, int offset) {
        Document document = file.getFileDocument();
        HtmlBuilder builder = new HtmlBuilder();
        builder.append(HtmlChunk.htmlEntity("&rarr;")).append(" ");
        builder.append(file.getName());
        if (document.getTextLength() > offset) {
            int lineNumber = document.getLineNumber(offset);
            builder.append(CodeInsightLocalize.htmlPreviewNavigateLine())
                .append(String.valueOf(lineNumber + 1));
        }
        return builder.toFragment();
    }

    /**
     * @param updatedList list after updating (containing new option)
     * @param addedOption an option added to the list
     * @param title       a title text for the list
     * @return a presentation describing that the action will add the specified option to the options list
     */
    static IntentionPreviewInfo addListOption(List<String> updatedList, String addedOption, String title) {
        return addListOption(updatedList, title, Predicate.isEqual(addedOption));
    }

    /**
     * @param updatedList list after updating (containing new option)
     * @param title       a title text for the list
     * @param toSelect    predicate, which returns true if the option should be selected in preview
     * @return a presentation describing that the action will add the specified option to the options list
     */
    static IntentionPreviewInfo.Html addListOption(List<String> updatedList, String title, Predicate<String> toSelect) {
        int maxToList = Math.min(7, updatedList.size() + 2);
        HtmlChunk select = HtmlChunk.tag("select").attr("multiple", "multiple").attr("size", maxToList)
            .children(ContainerUtil.map2Array(updatedList, HtmlChunk.class, pref -> {
                HtmlChunk.Element chunk = HtmlChunk.tag("option").addText(pref);
                return toSelect.test(pref) ? chunk.attr("selected", "selected") : chunk;
            }));
        HtmlChunk content = new HtmlBuilder().append(title)
            .br().br()
            .append(select)
            .toFragment();
        return new Html(content);
    }

    /**
     * Preview of a code snippet. It will be rendered using the color scheme configured for specified {@code fileType}
     * with line numbers.
     *
     * @param fileType  file type of code snippet
     * @param text      snippet text
     * @param startLine line number of the first line of the snippet
     */
    record Snippet(FileType fileType, String text, int startLine) implements IntentionPreviewInfo {
    }

    /**
     * Creates snippet preview containing text of {@code element}.
     *
     * @param element element which text will be used as a snippet
     * @return snippet preview for given element
     */
    static Snippet snippet(NavigatablePsiElement element) {
        TextRange textRange = element.getTextRange();
        Document document = element.getContainingFile().getFileDocument();
        int startOffset = textRange.getStartOffset();
        int startLine = document.getLineNumber(startOffset);
        int startOffsetOfFirstLine = document.getLineStartOffset(startLine);
        int endOffset = textRange.getEndOffset();
        FileType fileType = element.getContainingFile().getFileType();
        String text = document.getText(TextRange.create(startOffsetOfFirstLine, endOffset)).stripIndent();
        return new Snippet(fileType, text, startLine);
    }
}
