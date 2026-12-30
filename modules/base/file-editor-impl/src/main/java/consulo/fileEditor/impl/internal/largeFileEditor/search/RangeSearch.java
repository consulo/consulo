// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.fileEditor.impl.internal.largeFileEditor.search;

import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.progress.Task;
import consulo.fileEditor.impl.internal.largeFileEditor.Utils;
import consulo.fileEditor.internal.largeFileEditor.FileDataProviderForSearch;
import consulo.fileEditor.internal.largeFileEditor.SearchResult;
import consulo.fileEditor.localize.FileEditorLocalize;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.MessageBoxes;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.content.Content;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The search over a range of pages with its results. What it looks like is in {@link RangeSearchPanel}.
 */
public final class RangeSearch implements RangeSearchTask.Callback {
    public interface Listener {
        @RequiredUIAccess
        void resultsAdded(int index, List<? extends SearchResult> results);

        /**
         * The status, or whether the search can go on in one of the directions, is another one.
         */
        @RequiredUIAccess
        void stateChanged();
    }

    private static final Logger logger = Logger.getInstance(RangeSearch.class);
    private static final long UNDEFINED = -1;
    private static final int SCHEDULED_UPDATE_DELAY = 150;

    private final Project myProject;
    private final VirtualFile myVirtualFile;
    private final RangeSearchCallback myRangeSearchCallback;

    private final AtomicBoolean isScheduledUpdateCalled = new AtomicBoolean(false);

    private Content myContent = null;
    private long myLeftBorderPageNumber = UNDEFINED;
    private long myRightBorderPageNumber = UNDEFINED;
    private final List<SearchResult> myResults = new ArrayList<>();
    private LocalizeValue myAdditionalStatusText = LocalizeValue.empty();
    private boolean myCanSearchBackward;
    private boolean myCanSearchForward;

    private @Nullable Listener myListener;

    private RangeSearchTask lastExecutedRangeSearchTask;

    public boolean isButtonFindFurtherEnabled(boolean directionForward) {
        return directionForward ? myCanSearchForward : myCanSearchBackward;
    }

    @RequiredUIAccess
    public void onClickSearchFurther(boolean directionForward) {
        launchSearchingFurther(directionForward);
    }

    public RangeSearch(VirtualFile virtualFile, Project project, RangeSearchCallback rangeSearchCallback) {
        myVirtualFile = virtualFile;
        myProject = project;
        myRangeSearchCallback = rangeSearchCallback;
    }

    public void setListener(Listener listener) {
        myListener = listener;
    }

    public void setContent(Content content) {
        this.myContent = content;
    }

    public VirtualFile getVirtualFile() {
        return myVirtualFile;
    }

    public Project getProject() {
        return myProject;
    }

    public int getAmountOfStoredSearchResults() {
        return myResults.size();
    }

    public void setLeftBorderPageNumber(long leftBorderPageNumber) {
        myLeftBorderPageNumber = leftBorderPageNumber;
        callScheduledUpdate();
    }

    public void setRightBorderPageNumber(long rightBorderPageNumber) {
        myRightBorderPageNumber = rightBorderPageNumber;
        callScheduledUpdate();
    }

    public void setAdditionalStatusText(LocalizeValue statusText) {
        myAdditionalStatusText = statusText;
        callScheduledUpdate();
    }

    public LocalizeValue getAdditionalStatusText() {
        return myAdditionalStatusText;
    }

    public boolean isSearching() {
        RangeSearchTask task = lastExecutedRangeSearchTask;
        return task != null && !task.isFinished() && !task.isShouldStop();
    }

    @RequiredUIAccess
    public void showResult(SearchResult result) {
        myRangeSearchCallback.showResultInEditor(result, myProject, myVirtualFile);
    }

    @RequiredUIAccess
    private void addSearchResults(int index, List<? extends SearchResult> searchResults) {
        if (searchResults.isEmpty()) {
            return;
        }

        myResults.addAll(index, searchResults);

        Listener listener = myListener;
        if (listener != null) {
            listener.resultsAdded(index, searchResults);
        }
    }

    public void updateTabName() {
        if (myContent != null && lastExecutedRangeSearchTask != null) {
            String name = FileEditorLocalize.largeFileEditorTabNameSomeStringInSomeFile(lastExecutedRangeSearchTask.getOptions().stringToFind, myVirtualFile.getName()).get();
            myContent.setDisplayName(name);
            myContent.setDescription(name);
        }
    }

    public void callScheduledUpdate() {
        if (isScheduledUpdateCalled.compareAndSet(false, true)) {
            myProject.getUIAccess().getScheduler().schedule(() -> {
                isScheduledUpdateCalled.set(false);
                updateState();
            }, SCHEDULED_UPDATE_DELAY, TimeUnit.MILLISECONDS);
        }
    }

    @RequiredUIAccess
    private void updateState() {
        try {
            FileDataProviderForSearch fileDataProviderForSearch
                = myRangeSearchCallback.getFileDataProviderForSearch(myProject, myVirtualFile);

            myCanSearchBackward = fileDataProviderForSearch != null && canFindFurtherBackward();
            myCanSearchForward = fileDataProviderForSearch != null && canFindFurtherForward(fileDataProviderForSearch);
        }
        catch (IOException e) {
            logger.info(e);
            showWarning(FileEditorLocalize.largeFileEditorMessageWorkingWithFileError());
        }

        updateTabName();

        Listener listener = myListener;
        if (listener != null) {
            listener.stateChanged();
        }
    }

    @RequiredUIAccess
    private void showWarning(LocalizeValue text) {
        MessageBoxes.okWarning(text).title(CommonLocalize.titleError()).showAsync(myProject);
    }

    private boolean canFindFurtherBackward() {
        return myLeftBorderPageNumber != UNDEFINED && myLeftBorderPageNumber > 0;
    }

    private boolean canFindFurtherForward(FileDataProviderForSearch fileDataProviderForSearch) throws IOException {
        long pagesAmount = fileDataProviderForSearch.getPagesAmount();
        return myRightBorderPageNumber != UNDEFINED && myRightBorderPageNumber < pagesAmount - 1;
    }

    @RequiredUIAccess
    private void launchSearchingFurther(boolean directionForward) {
        UIAccess uiAccess = UIAccess.current();
        myRangeSearchCallback.openFileDataProviderForSearch(myProject, myVirtualFile).whenCompleteAsync((provider, error) -> {
            if (myProject.isDisposed()) {
                return;
            }
            launchSearchingFurther(directionForward, error == null ? provider : null);
        }, uiAccess);
    }

    @RequiredUIAccess
    private void launchSearchingFurther(boolean directionForward, @Nullable FileDataProviderForSearch fileDataProviderForSearch) {
        if (fileDataProviderForSearch == null) {
            logger.warn("Can't open Large File Editor for target file.");
            showWarning(FileEditorLocalize.largeFileEditorMessageCantOpenLargeFileEditorForTargetFile());
            return;
        }

        SearchTaskOptions newOptions;
        try {
            newOptions = lastExecutedRangeSearchTask.getOptions().clone();
        }
        catch (CloneNotSupportedException e) {
            logger.warn(e);
            showWarning(FileEditorLocalize.largeFileEditorCantLaunchSearchingBecauseOfUnexpectedError());
            return;
        }

        newOptions.setCriticalAmountOfSearchResults(
            myResults.size() + SearchTaskOptions.DEFAULT_CRITICAL_AMOUNT_OF_SEARCH_RESULTS
        );

        if (directionForward) {
            newOptions
                .setSearchDirectionForward(true)
                .setSearchBounds(
                    myRightBorderPageNumber + 1,
                    SearchTaskOptions.NO_LIMIT,
                    SearchTaskOptions.NO_LIMIT,
                    SearchTaskOptions.NO_LIMIT
                );
        }
        else {
            newOptions
                .setSearchDirectionForward(false)
                .setSearchBounds(
                    SearchTaskOptions.NO_LIMIT,
                    SearchTaskOptions.NO_LIMIT,
                    myLeftBorderPageNumber - 1,
                    SearchTaskOptions.NO_LIMIT
                );
        }

        runSearchTask(newOptions, fileDataProviderForSearch);
    }

    public LocalizeValue getStatusText() {
        long pagesAmount = -1;
        FileDataProviderForSearch fileDataProviderForSearch =
            myRangeSearchCallback.getFileDataProviderForSearch(myProject, myVirtualFile);
        if (fileDataProviderForSearch != null) {
            try {
                pagesAmount = fileDataProviderForSearch.getPagesAmount();
            }
            catch (IOException e) {
                logger.warn(e);
            }
        }

        if (pagesAmount == -1 || myRightBorderPageNumber == UNDEFINED || myLeftBorderPageNumber == UNDEFINED) {
            return FileEditorLocalize.largeFileEditorMessageFoundSomeMatches(getAmountOfStoredSearchResults());
        }
        else {
            if (myLeftBorderPageNumber == 0 && myRightBorderPageNumber == pagesAmount - 1) {
                return FileEditorLocalize.largeFileEditorMessageFoundSomeMatchesInTheWholeFile(getAmountOfStoredSearchResults());
            }
            else {
                return FileEditorLocalize.largeFileEditorMessageFoundSomeMatchesInSomeBoundsOfFile(getAmountOfStoredSearchResults(), Utils.calculatePagePositionPercent(myLeftBorderPageNumber, pagesAmount), Utils.calculatePagePositionPercent(myRightBorderPageNumber, pagesAmount));
            }
        }
    }

    @RequiredUIAccess
    public void runNewSearch(SearchTaskOptions options, FileDataProviderForSearch fileDataProviderForSearch) {
        long pagesAmount;
        try {
            pagesAmount = fileDataProviderForSearch.getPagesAmount();
        }
        catch (IOException e) {
            logger.warn(e);
            showWarning(FileEditorLocalize.largeFileEditorMessageWorkingWithFileError());
            return;
        }

        long initialBorderPageNumber;
        if (options.searchForwardDirection) {
            initialBorderPageNumber = options.leftBoundPageNumber == SearchTaskOptions.NO_LIMIT ?
                0 : options.leftBoundPageNumber;
        }
        else {
            initialBorderPageNumber = options.rightBoundPageNumber == SearchTaskOptions.NO_LIMIT ?
                pagesAmount - 1 : options.rightBoundPageNumber;
        }

        setLeftBorderPageNumber(initialBorderPageNumber);
        setRightBorderPageNumber(initialBorderPageNumber);

        runSearchTask(options, fileDataProviderForSearch);
    }

    private void runSearchTask(SearchTaskOptions searchTaskOptions, FileDataProviderForSearch fileDataProviderForSearch) {
        final RangeSearchTask newRangeSearchTask = new RangeSearchTask(
            searchTaskOptions, myProject, fileDataProviderForSearch, this);
        lastExecutedRangeSearchTask = newRangeSearchTask;
        Task.Backgroundable task = new Task.Backgroundable(myProject, newRangeSearchTask.getTitleForBackgroundableTask(), true) {
            @Override
            public void run(ProgressIndicator indicator) {
                newRangeSearchTask.setProgressIndicator(indicator);
                newRangeSearchTask.run();
            }
        };
        ProgressManager.getInstance().run(task);
        setAdditionalStatusText(LocalizeValue.empty());
    }

    @Override
    public void tellSearchIsFinished(RangeSearchTask caller, long lastScannedPageNumber) {
        myProject.getUIAccess().give(() -> onSearchIsFinished(caller, lastScannedPageNumber));
    }

    private void onSearchIsFinished(RangeSearchTask caller, long lastScannedPageNumber) {
        SearchTaskOptions options = caller.getOptions();
        if (!caller.isShouldStop()) {
            if (options.searchForwardDirection) {
                setRightBorderPageNumber(lastScannedPageNumber);
            }
            else {
                setLeftBorderPageNumber(lastScannedPageNumber);
            }
            setAdditionalStatusText(FileEditorLocalize.largeFileEditorMessageSearchComplete());
        }
        callScheduledUpdate();
    }

    @Override
    public void tellFrameSearchResultsFound(RangeSearchTask caller,
                                            long curPageNumber,
                                            List<? extends SearchResult> allMatchesAtFrame) {
        myProject.getUIAccess().give(() -> onFrameSearchResultsFound(caller, curPageNumber, allMatchesAtFrame));
    }

    @RequiredUIAccess
    private void onFrameSearchResultsFound(RangeSearchTask caller, long curPageNumber, List<? extends SearchResult> allMatchesAtFrame) {
        if (caller != lastExecutedRangeSearchTask  // means new search task has been already launched
            || caller.isShouldStop()) {
            return;
        }

        SearchTaskOptions options = caller.getOptions();

        if (options.searchForwardDirection) {
            addSearchResults(myResults.size(), allMatchesAtFrame);
            setRightBorderPageNumber(curPageNumber);
        }
        else {
            addSearchResults(0, allMatchesAtFrame);
            setLeftBorderPageNumber(curPageNumber);
        }

        if (getAmountOfStoredSearchResults() > options.criticalAmountOfSearchResults) {
            stopSearchTaskIfItExists();
            setAdditionalStatusText(FileEditorLocalize.largeFileEditorMessageSearchStoppedBecauseTooManyResultsWereFound());
            callScheduledUpdate();
        }
    }

    @Override
    public void tellSearchIsStopped(long curPageNumber) {
        callScheduledUpdate();
    }

    @Override
    public void tellSearchCatchedException(RangeSearchTask caller, IOException e) {
        myProject.getUIAccess().give(() -> onSearchCatchedException(caller, e));
    }

    private void onSearchCatchedException(RangeSearchTask caller, IOException e) {
        if (!caller.isShouldStop()) {
            setAdditionalStatusText(FileEditorLocalize.largeFileEditorMessageSearchStoppedBecauseSomethingWentWrong());
            logger.warn(e);
        }
    }

    private void stopSearchTaskIfItExists() {
        if (lastExecutedRangeSearchTask != null) {
            lastExecutedRangeSearchTask.shouldStop();
        }
    }

    public RangeSearchTask getLastExecutedRangeSearchTask() {
        return lastExecutedRangeSearchTask;
    }

    public void dispose() {
        if (lastExecutedRangeSearchTask != null) {
            lastExecutedRangeSearchTask.shouldStop();
        }
    }
}
