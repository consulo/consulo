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
package consulo.language.editor.impl.internal.intention.preview;

import consulo.application.progress.DumbProgressIndicator;
import consulo.diff.comparison.ComparisonManager;
import consulo.diff.comparison.ComparisonPolicy;
import consulo.diff.fragment.DiffFragment;
import consulo.diff.fragment.LineFragment;
import consulo.language.Commenter;
import consulo.language.Language;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.file.LanguageFileType;
import consulo.language.plain.PlainTextFileType;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.fileType.FileType;
import org.jetbrains.annotations.TestOnly;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public final class IntentionPreviewDiffResult implements IntentionPreviewInfo {
    public enum HighlightingType {
        ADDED,
        UPDATED,
        DELETED
    }

    public record Fragment(HighlightingType type, int start, int end) {
    }

    /**
     * Preview texts with specified fragment highlighting.
     *
     * @param fileType  type of file from which fileText is taken
     * @param fileText  preview text
     * @param startLine line in the file where fileText starts
     * @param length    fileText's line count
     * @param fragments list fragments to be highlighted in preview
     */
    public record DiffInfo(FileType fileType, String fileText, int startLine, int length, List<Fragment> fragments) {
        public DiffInfo cutLines(int length) {
            if (this.length <= length) {
                return this;
            }
            List<String> lines = lines(fileText);
            String newText = String.join("\n", lines.subList(0, Math.min(length, lines.size())));
            List<Fragment> newFragments = new ArrayList<>();
            for (Fragment fragment : fragments) {
                if (fragment.start() >= newText.length()) {
                    continue;
                }
                newFragments.add(
                    fragment.end() <= newText.length() ? fragment : new Fragment(fragment.type(), fragment.start(), newText.length())
                );
            }
            return new DiffInfo(fileType, newText, startLine, length, newFragments);
        }
    }

    private final List<DiffInfo> myDiffs;
    private final String myNewText;

    public IntentionPreviewDiffResult(List<DiffInfo> diffs, String newText) {
        myDiffs = diffs;
        myNewText = newText;
    }

    public List<DiffInfo> getDiffs() {
        return myDiffs;
    }

    @TestOnly
    public String getNewText() {
        return myNewText;
    }

    public IntentionPreviewDiffResult shorten(int maxLines) {
        int length = 0;
        for (int idx = 0; idx < myDiffs.size(); idx++) {
            DiffInfo info = myDiffs.get(idx);
            int nextLength = length + info.length();
            if (nextLength < maxLines) {
                length = nextLength;
                continue;
            }
            DiffInfo ellipsis = new DiffInfo(PlainTextFileType.INSTANCE, "...", -1, 1, List.of());
            if (nextLength == maxLines) {
                if (idx == myDiffs.size() - 1) {
                    return this;
                }
                List<DiffInfo> shortened = new ArrayList<>(myDiffs.subList(0, idx + 1));
                shortened.add(ellipsis);
                return new IntentionPreviewDiffResult(shortened, myNewText);
            }
            List<DiffInfo> shortened = new ArrayList<>(myDiffs.subList(0, idx));
            shortened.add(info.cutLines(maxLines - length));
            shortened.add(ellipsis);
            return new IntentionPreviewDiffResult(shortened, myNewText);
        }
        return this;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof IntentionPreviewDiffResult that && myDiffs.equals(that.myDiffs) && myNewText.equals(that.myNewText);
    }

    @Override
    public int hashCode() {
        return Objects.hash(myDiffs, myNewText);
    }

    @Override
    public String toString() {
        return "IntentionPreviewDiffResult(diffs=" + myDiffs + ", newText=" + myNewText + ")";
    }

    private static int getOffset(String fileText, int lineNumber) {
        int pos = StringUtil.lineColToOffset(fileText, lineNumber, 0);
        return pos == -1 ? fileText.length() : pos;
    }

    private static List<LineFragment> squash(List<LineFragment> lines) {
        List<LineFragment> result = new ArrayList<>();
        LineFragment previous = null;
        for (LineFragment f2 : lines) {
            LineFragment f1 = previous;
            if (f1 != null && f2.getStartLine1() - f1.getEndLine1() == 1 && f2.getStartLine2() - f1.getEndLine2() == 1) {
                int lastIndex = result.size() - 1;
                LineFragment merged = result.get(lastIndex);
                result.set(
                    lastIndex,
                    new SquashedLineFragment(
                        merged.getStartLine1(), f2.getEndLine1(), merged.getStartLine2(), f2.getEndLine2(),
                        merged.getStartOffset1(), f2.getEndOffset1(), merged.getStartOffset2(), f2.getEndOffset2()
                    )
                );
            }
            else {
                result.add(f2);
            }
            previous = f2;
        }
        return result;
    }

    private static @Nullable DiffInfo createFileNamePresentation(FileType fileType, @Nullable String fileName) {
        if (fileName == null) {
            return null;
        }
        Language language = fileType instanceof LanguageFileType languageFileType ? languageFileType.getLanguage() : null;
        if (language == null) {
            return null;
        }
        Commenter commenter = Commenter.forLanguage(language);
        if (commenter == null) {
            return null;
        }
        String comment = null;
        String linePrefix = commenter.getLineCommentPrefix();
        if (linePrefix != null) {
            comment = linePrefix + " " + fileName;
        }
        else {
            String prefix = commenter.getBlockCommentPrefix();
            String suffix = commenter.getBlockCommentSuffix();
            if (prefix != null && suffix != null) {
                comment = prefix + " " + fileName + " " + suffix;
            }
        }
        if (comment == null) {
            return null;
        }
        return new DiffInfo(fileType, comment, -1, StringUtil.getLineBreakCount(comment) + 1, List.of());
    }

    public static IntentionPreviewDiffResult create(FileType fileType, String updatedText, String origText, ComparisonPolicy policy) {
        return create(fileType, updatedText, origText, policy, true, null);
    }

    public static IntentionPreviewDiffResult create(
        FileType fileType,
        String updatedText,
        String origText,
        ComparisonPolicy policy,
        boolean normalDiff,
        @Nullable String fileName
    ) {
        List<LineFragment> lineFragments =
            ComparisonManager.getInstance().compareLines(origText, updatedText, policy, DumbProgressIndicator.INSTANCE);
        if (lineFragments.isEmpty() && policy == ComparisonPolicy.TRIM_WHITESPACES) {
            lineFragments = ComparisonManager.getInstance()
                .compareLines(origText, updatedText, ComparisonPolicy.DEFAULT, DumbProgressIndicator.INSTANCE);
        }
        List<LineFragment> diff = squash(lineFragments);
        List<DiffInfo> diffs = new ArrayList<>();
        for (LineFragment fragment : diff) {
            DiffInfo info = createDiffInfo(fileType, updatedText, origText, policy, normalDiff, fragment);
            if (info != null) {
                diffs.add(info);
            }
        }
        if (!diffs.isEmpty()) {
            DiffInfo fileNamePresentation = createFileNamePresentation(fileType, fileName);
            if (fileNamePresentation != null) {
                diffs.add(0, fileNamePresentation);
            }
        }
        return new IntentionPreviewDiffResult(diffs, updatedText);
    }

    private static @Nullable DiffInfo createDiffInfo(
        FileType fileType,
        String updatedText,
        String origText,
        ComparisonPolicy policy,
        boolean normalDiff,
        LineFragment fragment
    ) {
        int start = getOffset(updatedText, fragment.getStartLine2());
        int end = getOffset(updatedText, fragment.getEndLine2());
        if (start > end) {
            return null;
        }

        int origStart = getOffset(origText, fragment.getStartLine1());
        int origEnd = getOffset(origText, fragment.getEndLine1());
        if (origStart > origEnd) {
            return null;
        }

        String newText = trimIndent(trimLineBreaks(updatedText.substring(start, end)));
        String oldText = trimIndent(trimLineBreaks(origText.substring(origStart, origEnd)));

        boolean deleted = isBlank(newText);
        int shift = normalDiff ? fragment.getStartLine1() : -1;
        if (deleted) {
            if (isBlank(oldText)) {
                return null;
            }
            return new DiffInfo(
                fileType,
                oldText,
                shift,
                fragment.getEndLine1() - fragment.getStartLine1(),
                List.of(new Fragment(HighlightingType.DELETED, 0, oldText.length()))
            );
        }

        List<Fragment> wordFragments = List.of();
        if (fragment.getEndLine2() - fragment.getStartLine2() == 1 && fragment.getEndLine1() - fragment.getStartLine1() == 1
            || oldText.contains(newText)) {
            ComparisonManager comparisonManager = ComparisonManager.getInstance();
            List<DiffFragment> words =
                comparisonManager.compareWords(oldText, newText, ComparisonPolicy.IGNORE_WHITESPACES, DumbProgressIndicator.INSTANCE);
            if (words.isEmpty() && policy == ComparisonPolicy.TRIM_WHITESPACES) {
                words = comparisonManager.compareWords(oldText, newText, ComparisonPolicy.DEFAULT, DumbProgressIndicator.INSTANCE);
            }
            boolean allDeleted = true;
            boolean anyDeleted = false;
            for (DiffFragment word : words) {
                if (word.getStartOffset2() == word.getEndOffset2()) {
                    anyDeleted = true;
                }
                else {
                    allDeleted = false;
                }
            }
            if (allDeleted) {
                // only deleted
                List<Fragment> deletedFragments = new ArrayList<>(words.size());
                for (DiffFragment word : words) {
                    deletedFragments.add(new Fragment(HighlightingType.DELETED, word.getStartOffset1(), word.getEndOffset1()));
                }
                return new DiffInfo(fileType, oldText, shift, fragment.getEndLine1() - fragment.getStartLine1(), deletedFragments);
            }
            else if (anyDeleted) {
                return new DiffInfo(
                    fileType,
                    newText,
                    shift,
                    fragment.getEndLine2() - fragment.getStartLine2(),
                    List.of(
                        new Fragment(
                            HighlightingType.UPDATED,
                            words.get(0).getStartOffset2(),
                            words.get(words.size() - 1).getEndOffset2()
                        )
                    )
                );
            }
            else {
                List<Fragment> fragments = new ArrayList<>(words.size());
                for (DiffFragment word : words) {
                    HighlightingType type =
                        word.getStartOffset1() == word.getEndOffset1() ? HighlightingType.ADDED : HighlightingType.UPDATED;
                    fragments.add(new Fragment(type, word.getStartOffset2(), word.getEndOffset2()));
                }
                wordFragments = fragments;
            }
        }

        return new DiffInfo(fileType, newText, shift, fragment.getEndLine2() - fragment.getStartLine2(), wordFragments);
    }

    public static IntentionPreviewDiffResult fromCustomDiff(IntentionPreviewInfo.CustomDiff result) {
        return create(
            result.fileType(),
            result.modifiedText(),
            result.originalText(),
            ComparisonPolicy.TRIM_WHITESPACES,
            result.showLineNumbers(),
            result.fileName()
        );
    }

    public static IntentionPreviewDiffResult fromMultiDiff(IntentionPreviewInfo.MultiFileDiff info) {
        List<DiffInfo> diffInfos = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        boolean first = true;
        for (IntentionPreviewInfo.CustomDiff customDiff : info.getDiffs()) {
            IntentionPreviewDiffResult diff = fromCustomDiff(customDiff);
            diffInfos.addAll(diff.getDiffs());
            if (!first) {
                text.append("\n----------\n");
            }
            text.append(diff.myNewText);
            first = false;
        }
        return new IntentionPreviewDiffResult(diffInfos, text.toString());
    }

    public static IntentionPreviewDiffResult fromSnippet(IntentionPreviewInfo.Snippet info) {
        DiffInfo diffInfo = new DiffInfo(info.fileType(), info.text(), info.startLine(), lines(info.text()).size(), List.of());
        return new IntentionPreviewDiffResult(List.of(diffInfo), info.text());
    }

    /**
     * Splits the text by line breaks ({@code \r\n}, {@code \n}, {@code \r}); empty lines, the trailing one too, are kept.
     */
    private static List<String> lines(String text) {
        return Arrays.asList(text.split("\r\n|\n|\r", -1));
    }

    private static String trimLineBreaks(String text) {
        return StringUtil.trimTrailing(StringUtil.trimLeading(text, '\n'), '\n');
    }

    /**
     * Removes the minimal indent which all non-blank lines have in common from every line; a blank first line and a blank last
     * line are dropped.
     */
    private static String trimIndent(String text) {
        List<String> lines = lines(text);
        int minCommonIndent = Integer.MAX_VALUE;
        for (String line : lines) {
            if (!isBlank(line)) {
                minCommonIndent = Math.min(minCommonIndent, indentWidth(line));
            }
        }
        if (minCommonIndent == Integer.MAX_VALUE) {
            minCommonIndent = 0;
        }
        StringBuilder result = new StringBuilder(text.length());
        boolean first = true;
        int lastIndex = lines.size() - 1;
        for (int index = 0; index <= lastIndex; index++) {
            String line = lines.get(index);
            if ((index == 0 || index == lastIndex) && isBlank(line)) {
                continue;
            }
            if (!first) {
                result.append('\n');
            }
            result.append(line, Math.min(minCommonIndent, line.length()), line.length());
            first = false;
        }
        return result.toString();
    }

    private static int indentWidth(String line) {
        for (int i = 0; i < line.length(); i++) {
            if (!isWhitespace(line.charAt(i))) {
                return i;
            }
        }
        return line.length();
    }

    private static boolean isBlank(String text) {
        return indentWidth(text) == text.length();
    }

    private static boolean isWhitespace(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    private static final class SquashedLineFragment implements LineFragment {
        private final int myStartLine1;
        private final int myEndLine1;
        private final int myStartLine2;
        private final int myEndLine2;
        private final int myStartOffset1;
        private final int myEndOffset1;
        private final int myStartOffset2;
        private final int myEndOffset2;

        private SquashedLineFragment(
            int startLine1,
            int endLine1,
            int startLine2,
            int endLine2,
            int startOffset1,
            int endOffset1,
            int startOffset2,
            int endOffset2
        ) {
            myStartLine1 = startLine1;
            myEndLine1 = endLine1;
            myStartLine2 = startLine2;
            myEndLine2 = endLine2;
            myStartOffset1 = startOffset1;
            myEndOffset1 = endOffset1;
            myStartOffset2 = startOffset2;
            myEndOffset2 = endOffset2;
        }

        @Override
        public int getStartLine1() {
            return myStartLine1;
        }

        @Override
        public int getEndLine1() {
            return myEndLine1;
        }

        @Override
        public int getStartLine2() {
            return myStartLine2;
        }

        @Override
        public int getEndLine2() {
            return myEndLine2;
        }

        @Override
        public int getStartOffset1() {
            return myStartOffset1;
        }

        @Override
        public int getEndOffset1() {
            return myEndOffset1;
        }

        @Override
        public int getStartOffset2() {
            return myStartOffset2;
        }

        @Override
        public int getEndOffset2() {
            return myEndOffset2;
        }

        @Override
        public @Nullable List<DiffFragment> getInnerFragments() {
            return null;
        }
    }
}
