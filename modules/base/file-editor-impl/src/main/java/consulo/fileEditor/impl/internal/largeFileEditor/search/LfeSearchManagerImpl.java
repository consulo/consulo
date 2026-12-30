// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.fileEditor.impl.internal.largeFileEditor.search;

import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.codeEditor.event.CaretEvent;
import consulo.fileEditor.EditorNotifications;
import consulo.fileEditor.LargeFileEditor;
import consulo.fileEditor.impl.internal.largeFileEditor.Utils;
import consulo.fileEditor.impl.internal.largeFileEditor.search.action.*;
import consulo.fileEditor.internal.SearchReplaceComponent;
import consulo.fileEditor.internal.largeFileEditor.*;
import consulo.fileEditor.localize.FileEditorLocalize;
import consulo.language.editor.hint.HintManager;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.HasFocus;
import consulo.ui.MessageBoxes;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.*;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.util.lang.StringUtil;


import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class LfeSearchManagerImpl implements LfeSearchManager, CloseSearchTask.Callback {
    private static final int CONTEXT_ONE_SIDE_LENGTH = 100;
    private static final long STATUS_TEXT_LIFE_TIME = 3000;

    private static final Logger LOG = Logger.getInstance(LfeSearchManagerImpl.class);
    private static final long PROGRESS_STATUS_UPDATE_PERIOD = 150;

    private final LargeFileEditor largeFileEditor;
    private final FileDataProviderForSearch fileDataProviderForSearch;
    private final RangeSearchCreator rangeSearchCreator;

    private CloseSearchTask lastExecutedCloseSearchTask;
    private boolean notFoundState;
    private long lastProgressStatusUpdateTime = System.currentTimeMillis();

    private SearchReplaceComponent mySearchReplaceComponent;
    private LargeFileFindAllAction myFindAllAction;
    private FindForwardBackwardAction myFindForwardAction;
    private FindForwardBackwardAction myFindBackwardAction;
    private LargeFilePrevNextOccurrenceAction myNextOccurrenceAction;
    private LargeFilePrevNextOccurrenceAction myPrevOccurrenceAction;
    private LargeFileToggleAction myToggleCaseSensitiveAction;
    private LargeFileToggleAction myToggleWholeWordsAction;
    private LargeFileToggleAction myToggleRegularExpression;
    private LargeFileStatusTextAction myStatusTextAction;

    private String myStatusText;
    private boolean myIsStatusTextHidden;
    private long myLastTimeStatusTextWasChanged;

    public LfeSearchManagerImpl(
        LargeFileEditor largeFileEditor,
        FileDataProviderForSearch fileDataProviderForSearch,
        RangeSearchCreator rangeSearchCreator
    ) {
        this.largeFileEditor = largeFileEditor;
        this.fileDataProviderForSearch = fileDataProviderForSearch;
        this.rangeSearchCreator = rangeSearchCreator;

        createActions();
        createSearchReplaceComponent();
        attachListenersToSearchReplaceComponent();

        lastExecutedCloseSearchTask = null;
        notFoundState = false;

        myStatusText = "";
        myIsStatusTextHidden = true;
        myLastTimeStatusTextWasChanged = System.currentTimeMillis();
    }

    @Override
    public SearchReplaceComponent getSearchReplaceComponent() {
        return mySearchReplaceComponent;
    }

    @Override
    public CloseSearchTask getLastExecutedCloseSearchTask() {
        return lastExecutedCloseSearchTask;
    }

    @Override
    public void onSearchActionHandlerExecuted() {
        largeFileEditor.getEditor().setHeaderComponent(mySearchReplaceComponent.getUIComponent());
        mySearchReplaceComponent.requestFocusInTheSearchFieldAndSelectContent(largeFileEditor.getProject());
        mySearchReplaceComponent.selectSearchAll();
    }

    @Override
    public LargeFileEditor getLargeFileEditor() {
        return largeFileEditor;
    }

    @Override
    @RequiredUIAccess
    public void launchNewRangeSearch(long fromPageNumber, long toPageNumber, boolean forwardDirection) {
        SearchTaskOptions options = new SearchTaskOptions()
            .setStringToFind(mySearchReplaceComponent.getSearchText())
            .setSearchDirectionForward(forwardDirection)
            .setSearchBounds(fromPageNumber, SearchTaskOptions.NO_LIMIT,
                toPageNumber, SearchTaskOptions.NO_LIMIT
            )
            .setCaseSensitive(myToggleCaseSensitiveAction.isSelected())
            .setWholeWords(myToggleWholeWordsAction.isSelected())
            .setRegularExpression(myToggleRegularExpression.isSelected())
            .setContextOneSideLength(CONTEXT_ONE_SIDE_LENGTH);

        launchNewRangeSearch(options);
    }

    @RequiredUIAccess
    private void launchNewRangeSearch(SearchTaskOptions searchTaskOptions) {
        showRegexSearchWarningIfNeed();

        RangeSearch rangeSearch = rangeSearchCreator.createContent(
            largeFileEditor.getProject(), largeFileEditor.getFile(),
            largeFileEditor.getFile().getName()
        );
        rangeSearch.runNewSearch(searchTaskOptions, fileDataProviderForSearch);
    }

    @Override
    @RequiredUIAccess
    public void gotoNextOccurrence(boolean directionForward) {
        SearchTaskOptions normalCloseSearchOptions = generateOptionsForNormalCloseSearch(directionForward);

        if (notFoundState) {
            notFoundState = false;
            if (launchLoopedCloseSearchTaskIfNeeded(normalCloseSearchOptions)) {
                return;
            }
        }

        launchCloseSearch(normalCloseSearchOptions);
    }

    @RequiredUIAccess
    private void launchCloseSearch(SearchTaskOptions options) {
        if (StringUtil.isEmpty(options.stringToFind)) {
            return;
        }

        stopSearchTaskIfItExists();

        showRegexSearchWarningIfNeed();

        lastExecutedCloseSearchTask = new CloseSearchTask(
            options, largeFileEditor.getProject(), fileDataProviderForSearch, this);
        Application.get().executeOnPooledThread(lastExecutedCloseSearchTask);
    }

    private void showRegexSearchWarningIfNeed() {
        EditorNotifications.getInstance(largeFileEditor.getProject()).updateNotifications(largeFileEditor.getFile());
    }

    @RequiredUIAccess
    private boolean launchLoopedCloseSearchTaskIfNeeded(SearchTaskOptions normalCloseSearchOptions) {
        if (lastExecutedCloseSearchTask == null || !lastExecutedCloseSearchTask.isFinished()) {
            return false;
        }

        SearchTaskOptions oldOptions = lastExecutedCloseSearchTask.getOptions();
        if (oldOptions.loopedPhase) {
            return false;
        }
        if (!normalCloseSearchOptions.stringToFind.equals(oldOptions.stringToFind)
            || normalCloseSearchOptions.wholeWords != oldOptions.wholeWords
            || normalCloseSearchOptions.caseSensitive != oldOptions.caseSensitive
            || normalCloseSearchOptions.regularExpression != oldOptions.regularExpression
            || normalCloseSearchOptions.searchForwardDirection != oldOptions.searchForwardDirection
            || normalCloseSearchOptions.leftBoundPageNumber != oldOptions.leftBoundPageNumber
            || normalCloseSearchOptions.leftBoundCaretPageOffset != oldOptions.leftBoundCaretPageOffset
            || normalCloseSearchOptions.rightBoundPageNumber != oldOptions.rightBoundPageNumber
            || normalCloseSearchOptions.rightBoundCaretPageOffset != oldOptions.rightBoundCaretPageOffset) {
            return false;
        }

        SearchTaskOptions loopedOptions;
        try {
            loopedOptions = normalCloseSearchOptions.clone();
        }
        catch (CloneNotSupportedException e) {
            LOG.warn(e);
            MessageBoxes.okWarning(FileEditorLocalize.largeFileEditorMessageErrorWhileSearching())
                .title(FileEditorLocalize.largeFileEditorTitleSearchError())
                .showAsync(largeFileEditor.getProject());
            return false;
        }
        loopedOptions.loopedPhase = true;
        if (loopedOptions.searchForwardDirection) {
            loopedOptions.setSearchBounds(
                0, SearchTaskOptions.NO_LIMIT,
                normalCloseSearchOptions.leftBoundPageNumber, normalCloseSearchOptions.leftBoundCaretPageOffset
            );
        }
        else {
            loopedOptions.setSearchBounds(
                normalCloseSearchOptions.rightBoundPageNumber, normalCloseSearchOptions.rightBoundCaretPageOffset,
                SearchTaskOptions.NO_LIMIT, SearchTaskOptions.NO_LIMIT
            );
        }

        launchCloseSearch(loopedOptions);

        return true;
    }

    private SearchTaskOptions generateOptionsForNormalCloseSearch(boolean directionForward) {
        SearchTaskOptions options = new SearchTaskOptions()
            .setSearchDirectionForward(directionForward)
            .setStringToFind(mySearchReplaceComponent.getSearchText())
            .setCaseSensitive(myToggleCaseSensitiveAction.isSelected())
            .setWholeWords(myToggleWholeWordsAction.isSelected())
            .setRegularExpression(myToggleRegularExpression.isSelected())
            .setContextOneSideLength(CONTEXT_ONE_SIDE_LENGTH);

        long caretPageNumber = largeFileEditor.getCaretPageNumber();
        int caretPageOffset = largeFileEditor.getCaretPageOffset();
        if (directionForward) {
            options.setSearchBounds(caretPageNumber, caretPageOffset, SearchTaskOptions.NO_LIMIT, SearchTaskOptions.NO_LIMIT);
        }
        else {
            options.setSearchBounds(SearchTaskOptions.NO_LIMIT, SearchTaskOptions.NO_LIMIT, caretPageNumber, caretPageOffset);
        }

        return options;
    }

    @Override
    public void tellSearchProgress(CloseSearchTask caller, long curPageNumber, long pagesAmount) {
        long time = System.currentTimeMillis();
        if (time - lastProgressStatusUpdateTime > PROGRESS_STATUS_UPDATE_PERIOD
            || curPageNumber == 0
            || curPageNumber == pagesAmount - 1) {
            lastProgressStatusUpdateTime = time;
            largeFileEditor.getProject().getUIAccess().give(() -> {
                if (!caller.isShouldStop()) {
                    setNewStatusText(FileEditorLocalize.largeFileEditorMessageSearchingAtSomePercentOfFile(Utils.calculatePagePositionPercent(
                        curPageNumber,
                        pagesAmount
                    )));
                }
            });
        }
    }

    @Override
    public void tellClosestResultFound(CloseSearchTask caller, List<? extends SearchResult> allMatchesAtFrame, int indexOfClosestResult) {
        largeFileEditor.getProject().getUIAccess().give(() -> {
            if (!caller.isShouldStop()) {
                setNewStatusText(LocalizeValue.empty());
                SearchResult closestResult = allMatchesAtFrame.get(indexOfClosestResult);
                largeFileEditor.getEditorModel().showSearchResult(closestResult);
                largeFileEditor.getEditorModel().setHighlightingCloseSearchResultsEnabled(true);
            }
        });
    }

    @Override
    public void tellSearchIsFinished(CloseSearchTask caller, long lastScannedPageNumber) {
        largeFileEditor.getProject().getUIAccess().give(() -> {
            SearchTaskOptions options = caller.getOptions();
            if (!caller.isShouldStop()) {
                if (options.loopedPhase) {
                    setNewStatusText(FileEditorLocalize.largeFileEditorMessageSearchIsCompletedAndNoMoreMatches());
                    mySearchReplaceComponent.setNotFoundBackground();
                    if (largeFileEditor.getEditor().getHeaderComponent() != mySearchReplaceComponent.getUIComponent()) {
                        LocalizeValue message = FileEditorLocalize.largeFileEditorMessageSomeStringNotFound(options.stringToFind);
                        showSimpleHintInEditor(message, largeFileEditor.getEditor());
                    }
                }
                else {
                    notFoundState = true;
                    AnAction action = ActionManager.getInstance().getAction(
                        options.searchForwardDirection ? IdeActions.ACTION_FIND_NEXT : IdeActions.ACTION_FIND_PREVIOUS);
                    String shortcutsText = KeymapUtil.getFirstKeyboardShortcutText(action);
                    LocalizeValue message;
                    setNewStatusText(LocalizeValue.empty());
                    message = !shortcutsText.isEmpty()
                        ? options.searchForwardDirection
                        ? FileEditorLocalize.largeFileEditorSomeStringNotFoundPressSomeShortcutToSearchFromTheStart(
                        options.stringToFind,
                        shortcutsText
                    )
                        : FileEditorLocalize.largeFileEditorSomeStringNotFoundPressSomeShortcutToSearchFromTheEnd(
                        options.stringToFind,
                        shortcutsText
                    )
                        : options.searchForwardDirection
                        ? FileEditorLocalize.largeFileEditorSomeStringNotFoundPerformSomeActionAgainToSearchFromStart(
                        options.stringToFind,
                        action.getTemplatePresentation().getText()
                    )
                        : FileEditorLocalize.largeFileEditorSomeStringNotFoundPerformSomeActionAgainToSearchFromEnd(
                        options.stringToFind,
                        action.getTemplatePresentation().getText()
                    );
                    showSimpleHintInEditor(message, largeFileEditor.getEditor());
                }
            }
        });
    }

    @RequiredUIAccess
    private static void showSimpleHintInEditor(LocalizeValue message, Editor editor) {
        HintManager.getInstance().showInformationHint(editor, message.get(), HintManager.UNDER);
    }

    @Override
    public void tellSearchWasStopped(CloseSearchTask caller, long curPageNumber) {
    }

    @Override
    public void tellSearchWasCatchedException(CloseSearchTask caller, IOException e) {
        largeFileEditor.getProject().getUIAccess().give(() -> {
            if (!caller.isShouldStop()) {
                setNewStatusText(FileEditorLocalize.largeFileEditorMessageSearchStoppedBecauseSomethingWentWrong());
            }
        });
    }

    @Override
    @RequiredUIAccess
    public void onEscapePressed() {
        if (lastExecutedCloseSearchTask != null
            && !lastExecutedCloseSearchTask.isShouldStop()
            && !lastExecutedCloseSearchTask.isFinished()) {
            stopSearchTaskIfItExists();
            if (lastExecutedCloseSearchTask != null) {
                setNewStatusText(FileEditorLocalize.largeFileEditorMessageStoppedByUser());
            }
        }
        else {
            stopSearchTaskIfItExists();
            if (largeFileEditor.getEditor().getContentUIComponent() instanceof HasFocus content) {
                content.focus();
            }
            largeFileEditor.getEditorModel().setHighlightingCloseSearchResultsEnabled(false);
            if (largeFileEditor.getEditor().getHeaderComponent() == mySearchReplaceComponent.getUIComponent()) {
                largeFileEditor.getEditor().setHeaderComponent(null);
            }
        }
    }

    @Override
    public String getStatusText() {
        return myStatusText;
    }

    @Override
    public void updateStatusText() {
        if (myIsStatusTextHidden) {
            return;
        }

        if (System.currentTimeMillis() - myLastTimeStatusTextWasChanged > STATUS_TEXT_LIFE_TIME) {
            myStatusText = "";
            myIsStatusTextHidden = true;
        }
    }

    @Override
    public void updateSearchReplaceComponentActions() {
        if (UIAccess.isUIThread()) {
            mySearchReplaceComponent.updateActions();
        }
        else {
            largeFileEditor.getProject().getUIAccess().give(() -> mySearchReplaceComponent.updateActions());
        }
    }

    @RequiredUIAccess
    @Override
    public void onSearchParametersChanged() {
        if (lastExecutedCloseSearchTask != null) {
            lastExecutedCloseSearchTask.shouldStop();
            setNewStatusText(LocalizeValue.empty());
        }
        mySearchReplaceComponent.setRegularBackground();
        largeFileEditor.getEditorModel().setHighlightingCloseSearchResultsEnabled(false);

        String stringToFind = mySearchReplaceComponent.getSearchText();
        boolean isMultiline = stringToFind.contains("\n");
        mySearchReplaceComponent.update(stringToFind, "", false, isMultiline);
    }

    @Override
    public void dispose() {
        stopSearchTaskIfItExists();
    }

    @Override
    @RequiredUIAccess
    public List<SearchResult> getSearchResultsInPage(Page page) {
        SearchTaskOptions options = new SearchTaskOptions()
            .setStringToFind(mySearchReplaceComponent.getSearchText())
            .setCaseSensitive(myToggleCaseSensitiveAction.isSelected())
            .setWholeWords(myToggleWholeWordsAction.isSelected())
            .setRegularExpression(myToggleRegularExpression.isSelected())
            .setSearchDirectionForward(true)
            .setSearchBounds(page.getPageNumber(), SearchTaskOptions.NO_LIMIT,
                page.getPageNumber(), SearchTaskOptions.NO_LIMIT
            )
            .setContextOneSideLength(0);

        if (StringUtil.isEmpty(options.stringToFind)) {
            return null;
        }

        List<SearchResult> results = new ArrayList<>();
        new RangeSearchTask(options, largeFileEditor.getProject(), fileDataProviderForSearch, new RangeSearchTask.Callback() {
            @Override
            public void tellSearchIsFinished(RangeSearchTask caller, long lastScannedPageNumber) {
            }

            @Override
            public void tellFrameSearchResultsFound(
                RangeSearchTask caller,
                long curPageNumber,
                List<? extends SearchResult> allMatchesAtFrame
            ) {
                results.addAll(allMatchesAtFrame);
            }

            @Override
            public void tellSearchIsStopped(long curPageNumber) {
            }

            @Override
            public void tellSearchCatchedException(RangeSearchTask caller, IOException e) {
                LOG.warn(e);
            }
        }).run();
        return results;
    }

    @Override
    public boolean isSearchWorkingNow() {
        return lastExecutedCloseSearchTask != null && !lastExecutedCloseSearchTask.isFinished();
    }

    @Override
    public boolean canShowRegexSearchWarning() {
        if (!myToggleRegularExpression.isSelected()) {
            return false;
        }

        String stringToFind = mySearchReplaceComponent.getSearchText();

        // "pageSize / 10", because it's strictly shorter then even full page consisted of only 4-byte symbols and much longer then simple stringsToFind
        return stringToFind.length() > largeFileEditor.getPageSize() / 10 ||
            stringToFind.contains("*") ||
            stringToFind.contains("+") ||
            stringToFind.contains("{");
    }

    private void createActions() {
        myNextOccurrenceAction = new LargeFilePrevNextOccurrenceAction(this, true);
        myPrevOccurrenceAction = new LargeFilePrevNextOccurrenceAction(this, false);
        myFindAllAction = new LargeFileFindAllAction(this);
        myFindForwardAction = new FindForwardBackwardAction(true, this);
        myFindBackwardAction = new FindForwardBackwardAction(false, this);
        myToggleCaseSensitiveAction = new LargeFileToggleAction(this, FileEditorLocalize.largeFileEditorMatchCaseActionMnemonicText());
        myToggleWholeWordsAction = new LargeFileToggleAction(this, FileEditorLocalize.largeFileEditorWordsActionMnemonicText()) {
            @Override
            public void update(AnActionEvent e) {
                boolean enabled = myToggleRegularExpression != null && !myToggleRegularExpression.isSelected(e);
                boolean visible = mySearchReplaceComponent == null || !mySearchReplaceComponent.isMultiline();
                e.getPresentation().setEnabled(enabled);
                e.getPresentation().setVisible(visible);
                setSelected(e, isSelected(e) && enabled && visible);
                super.update(e);
            }
        };
        myToggleRegularExpression = new LargeFileToggleAction(this, FileEditorLocalize.largeFileEditorRegexActionMnemonicText()) {
            @Override
            public void setSelected(boolean state) {
                super.setSelected(state);
                if (state && myToggleWholeWordsAction != null) {
                    myToggleWholeWordsAction.setSelected(false);
                }
            }
        };
        myStatusTextAction = new LargeFileStatusTextAction(this);
    }

    private void createSearchReplaceComponent() {
        mySearchReplaceComponent = SearchReplaceComponent
            .buildFor(
                largeFileEditor.getProject(),
                largeFileEditor.getEditor().getContentUIComponent()
            )
            .addPrimarySearchActions(
                myPrevOccurrenceAction,
                myNextOccurrenceAction,
                new AnSeparator(),
                myFindAllAction,
                myFindBackwardAction,
                myFindForwardAction
            )
            .addExtraSearchActions(
                myToggleCaseSensitiveAction,
                myToggleWholeWordsAction,
                myToggleRegularExpression,
                new RegexHelpAction(),
                myStatusTextAction
            )
            //.addSearchFieldActions(new RestorePreviousSettingsAction())
            .withCloseAction(this::onEscapePressed)
            .build();
    }

    private void attachListenersToSearchReplaceComponent() {
        mySearchReplaceComponent.addListener(new SearchReplaceComponent.Listener() {
            @Override
            @RequiredUIAccess
            public void searchFieldDocumentChanged() {
                onSearchParametersChanged();
            }
        });
    }

    private void stopSearchTaskIfItExists() {
        if (lastExecutedCloseSearchTask != null) {
            lastExecutedCloseSearchTask.shouldStop();
        }
    }

    private void setNewStatusText(LocalizeValue newStatusText) {
        myStatusText = newStatusText.get();
        myLastTimeStatusTextWasChanged = System.currentTimeMillis();

        myIsStatusTextHidden = StringUtil.isEmpty(newStatusText.get());

        updateSearchReplaceComponentActions();
    }
}
