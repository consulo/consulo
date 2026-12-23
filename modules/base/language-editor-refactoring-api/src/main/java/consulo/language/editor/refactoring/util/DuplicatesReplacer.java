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
package consulo.language.editor.refactoring.util;

import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.FoldRegion;
import consulo.codeEditor.LogicalPosition;
import consulo.codeEditor.ScrollType;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.document.util.TextRange;
import consulo.language.editor.folding.CodeFoldingManager;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.editor.refactoring.ui.ReplaceChoice;
import consulo.language.editor.refactoring.ui.ReplacePrompt;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Walks occurrences in one editor and asks about each of them with {@link ReplacePrompt}: the occurrence is highlighted
 * and scrolled to, a Replace answer replaces it in a write command, Skip goes on to the next one, All replaces it
 * and every one after it without asking, and Cancel stops. An occurrence whose range is gone by its turn, or by the time
 * the user answered, is passed over. The commands of one walk share a group, so one undo reverts all its replacements.
 * <p>
 * In unit test mode nothing is asked and every occurrence is replaced at once.
 *
 * @author VISTALL
 * @since 2026-12-23
 */
public final class DuplicatesReplacer {
    /**
     * The title of the prompt for one occurrence.
     */
    @FunctionalInterface
    public interface PromptTitle {
        /**
         * @param index 1-based place of the occurrence in the list
         * @param total size of the list
         */
        LocalizeValue get(int index, int total);
    }

    private static final Logger LOG = Logger.getInstance(DuplicatesReplacer.class);

    private DuplicatesReplacer() {
    }

    /**
     * @see #replaceAsync(Project, Editor, List, PromptTitle, LocalizeValue, Function, Consumer)
     */
    @RequiredUIAccess
    public static <T> CompletableFuture<?> replaceAsync(
        Project project,
        Editor editor,
        List<? extends T> matches,
        LocalizeValue title,
        LocalizeValue commandName,
        Function<? super T, @Nullable TextRange> rangeGetter,
        Consumer<? super T> replacer
    ) {
        return replaceAsync(project, editor, matches, (index, total) -> title, commandName, rangeGetter, replacer);
    }

    /**
     * @param matches     occurrences in the order they are asked about
     * @param title       title of the prompt for each occurrence
     * @param commandName name of the write command each replacement runs in
     * @param rangeGetter range of an occurrence in the editor's document, or null when it is no longer valid; called on
     *                    the UI thread, in the read access that thread has
     * @param replacer    replaces one occurrence; runs in a write command
     * @return completes on the UI thread when the walk is over, whatever the user answered; completes exceptionally if a
     * replacement failed
     */
    @RequiredUIAccess
    public static <T> CompletableFuture<?> replaceAsync(
        Project project,
        Editor editor,
        List<? extends T> matches,
        PromptTitle title,
        LocalizeValue commandName,
        Function<? super T, @Nullable TextRange> rangeGetter,
        Consumer<? super T> replacer
    ) {
        Walk<T> walk = new Walk<>(project, editor, matches, title, commandName, rangeGetter, replacer, UIAccess.current());
        if (project.getApplication().isUnitTestMode()) {
            walk.replaceFrom(0);
            return CompletableFuture.completedFuture(null);
        }
        return walk.askFrom(0);
    }

    private static final class Walk<T> {
        private final Project myProject;
        private final Editor myEditor;
        private final List<? extends T> myMatches;
        private final PromptTitle myTitle;
        private final LocalizeValue myCommandName;
        private final Function<? super T, @Nullable TextRange> myRangeGetter;
        private final Consumer<? super T> myReplacer;
        private final UIAccess myUIAccess;
        private final Object myCommandGroup = new Object();

        private Walk(
            Project project,
            Editor editor,
            List<? extends T> matches,
            PromptTitle title,
            LocalizeValue commandName,
            Function<? super T, @Nullable TextRange> rangeGetter,
            Consumer<? super T> replacer,
            UIAccess uiAccess
        ) {
            myProject = project;
            myEditor = editor;
            myMatches = matches;
            myTitle = title;
            myCommandName = commandName;
            myRangeGetter = rangeGetter;
            myReplacer = replacer;
            myUIAccess = uiAccess;
        }

        private boolean isGone() {
            return myProject.isDisposed() || myEditor.isDisposed();
        }

        @RequiredUIAccess
        private CompletableFuture<?> askFrom(int start) {
            for (int index = start; index < myMatches.size(); index++) {
                if (isGone()) {
                    break;
                }
                T match = myMatches.get(index);
                TextRange range = myRangeGetter.apply(match);
                if (range == null) {
                    continue;
                }
                return ask(index, match, range);
            }
            return CompletableFuture.completedFuture(null);
        }

        @RequiredUIAccess
        private CompletableFuture<?> ask(int index, T match, TextRange range) {
            RangeHighlighter highlighter = showMatch(range);
            return ReplacePrompt.showAsync(myProject, myTitle.get(index + 1, myMatches.size()))
                .handleAsync((choice, error) -> {
                    if (highlighter != null && !myEditor.isDisposed()) {
                        HighlightManager.getInstance(myProject).removeSegmentHighlighter(myEditor, highlighter);
                    }
                    if (error != null) {
                        if (!(error instanceof CancellationException)) {
                            LOG.error(error);
                        }
                        return ReplaceChoice.CANCEL;
                    }
                    return choice;
                }, myUIAccess)
                .thenCompose(choice -> answer(index, match, choice));
        }

        @RequiredUIAccess
        private CompletableFuture<?> answer(int index, T match, ReplaceChoice choice) {
            if (isGone()) {
                return CompletableFuture.completedFuture(null);
            }
            return switch (choice) {
                case REPLACE -> {
                    replaceIfValid(match);
                    yield askFrom(index + 1);
                }
                case SKIP -> askFrom(index + 1);
                case ALL -> {
                    replaceFrom(index);
                    yield CompletableFuture.completedFuture(null);
                }
                case CANCEL -> CompletableFuture.completedFuture(null);
            };
        }

        @RequiredUIAccess
        private void replaceFrom(int start) {
            for (int index = start; index < myMatches.size(); index++) {
                if (isGone()) {
                    return;
                }
                replaceIfValid(myMatches.get(index));
            }
        }

        /**
         * Replaces the occurrence unless it became invalid meanwhile - the user may have edited while the prompt was open.
         */
        @RequiredUIAccess
        private void replaceIfValid(T match) {
            if (myRangeGetter.apply(match) == null) {
                return;
            }
            CommandProcessor.getInstance().newCommand()
                .project(myProject)
                .name(myCommandName)
                .groupId(myCommandGroup)
                .inWriteAction()
                .run(() -> myReplacer.accept(match));
        }

        @RequiredUIAccess
        private @Nullable RangeHighlighter showMatch(TextRange range) {
            List<RangeHighlighter> highlighters = new ArrayList<>();
            HighlightManager.getInstance(myProject).addRangeHighlight(
                myEditor,
                range.getStartOffset(),
                range.getEndOffset(),
                EditorColors.SEARCH_RESULT_ATTRIBUTES,
                true,
                highlighters
            );
            expandFoldRegions(range);
            LogicalPosition logicalPosition = myEditor.offsetToLogicalPosition(range.getStartOffset());
            myEditor.getScrollingModel().scrollTo(logicalPosition, ScrollType.MAKE_VISIBLE);
            return highlighters.isEmpty() ? null : highlighters.get(0);
        }

        @RequiredUIAccess
        private void expandFoldRegions(TextRange range) {
            FoldRegion[] foldRegions = CodeFoldingManager.getInstance(myProject).getFoldRegionsAtOffset(myEditor, range.getStartOffset());
            boolean anyCollapsed = false;
            for (FoldRegion foldRegion : foldRegions) {
                if (!foldRegion.isExpanded()) {
                    anyCollapsed = true;
                    break;
                }
            }
            if (!anyCollapsed) {
                return;
            }
            myEditor.getFoldingModel().runBatchFoldingOperation(() -> {
                for (FoldRegion foldRegion : foldRegions) {
                    if (!foldRegion.isExpanded()) {
                        foldRegion.setExpanded(true);
                    }
                }
            });
        }
    }
}
