// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.application.progress.ProgressIndicator;
import consulo.application.util.ListSelection;
import consulo.component.ProcessCanceledException;
import consulo.diff.PrevNextDifferenceIterable;
import consulo.diff.chain.DiffRequestProducer;
import consulo.diff.content.DiffContent;
import consulo.diff.content.FileContent;
import consulo.diff.impl.internal.util.UnifiedDiffUtil;
import consulo.diff.internal.DiffUserDataKeysEx.ScrollToPolicy;
import consulo.diff.localize.DiffLocalize;
import consulo.diff.request.ContentDiffRequest;
import consulo.diff.request.DiffRequest;
import consulo.diff.request.ErrorDiffRequest;
import consulo.diff.request.LoadingDiffRequest;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.util.dataholder.UserDataHolder;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.ChangeListChange;
import consulo.versionControlSystem.change.ChangesUtil;
import consulo.versionControlSystem.change.PresentableChange;
import consulo.versionControlSystem.change.diff.ChangeDiffRequestProducer;
import consulo.versionControlSystem.impl.internal.change.ui.ChangesTreeGroupKind;
import consulo.versionControlSystem.impl.internal.diff.MutableDiffRequestProcessorNavigator;
import consulo.versionControlSystem.impl.internal.diff.PresentableGoToChangePopupAction;
import consulo.versionControlSystem.impl.internal.diff.UnversionedDiffRequestProducer;
import consulo.virtualFileSystem.status.FileStatus;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

public abstract class ChangeViewDiffRequestProcessor extends UpdatableMultipleChangesDiffRequestProcessor {
    private volatile @Nullable Wrapper myCurrentChange;

    @RequiredUIAccess
    public ChangeViewDiffRequestProcessor(Project project, String place) {
        super(project, place);
    }

    //
    // Abstract
    //

    protected Iterable<? extends Wrapper> iterateSelectedChanges() {
        throw new UnsupportedOperationException();
    }

    protected Iterable<? extends Wrapper> iterateAllChanges() {
        throw new UnsupportedOperationException();
    }

    protected Iterable<? extends Wrapper> iterateChangesInSameGroup(Wrapper change) {
        return iterateAllChanges();
    }

    /**
     * Select change in view (ex: in corresponding tree).
     * NB: might do nothing if existing multiple selection contains passed change.
     */
    @RequiredUIAccess
    protected abstract void selectChange(Wrapper change);

    protected boolean showAllChangesForEmptySelection() {
        return true;
    }

    /**
     * Prevent sudden file switch when all the changes in a file were reverted using an editor in diff viewer,
     * in an assumption that the user intended to change something else nearby next.
     * <p>
     * This mode is handy for 'Local Changes' tree previews, when the file that is currently being edited
     * may disappear from the changes tree, which is used as the source for the diff preview.
     */
    public boolean forceKeepCurrentFileWhileFocused() {
        return false;
    }

    //
    // Update
    //

    @Override
    protected @Nullable DiffRequestProducer getCurrentRequestProvider() {
        Wrapper currentChange = myCurrentChange;
        return currentChange != null ? currentChange.createProducer(getProject()) : null;
    }

    @Override
    protected @Nullable DiffRequest loadRequestFast(DiffRequestProducer provider) {
        DiffRequest request = super.loadRequestFast(provider);
        return isRequestValid(request) ? request : null;
    }

    static boolean isRequestValid(@Nullable DiffRequest request) {
        if (request instanceof ContentDiffRequest contentDiffRequest) {
            for (DiffContent content : contentDiffRequest.getContents()) {
                // We compare CurrentContentRevision by their FilePath in cache map
                // If file was removed and then created again - we should not reuse request with old invalidated VirtualFile
                if (content instanceof FileContent fileContent && !fileContent.getFile().isValid()) {
                    return false;
                }
            }
        }
        return true;
    }

    @RequiredUIAccess
    public void updatePreview(boolean state, boolean fromModelRefresh) {
        if (state) {
            refresh(fromModelRefresh);
        }
        else {
            clear();
        }
    }

    //
    // Impl
    //

    @Override
    public Project getProject() {
        return Objects.requireNonNull(super.getProject());
    }

    @Override
    @RequiredUIAccess
    public boolean isWindowFocused() {
        return UnifiedDiffUtil.isFocusedComponent(getComponent());
    }

    //
    // Navigation
    //

    /*
     * Multiple selection:
     * - iterate inside selection
     *
     * Single selection:
     * - iterate all changes
     * - update selection after movement
     *
     * current element should always be among allChanges and selection (if they are not empty)
     */

    @Override
    @RequiredUIAccess
    public void clear() {
        if (myCurrentChange != null) {
            myCurrentChange = null;
            updateRequest();
        }
        dropCaches();
    }

    @Override
    @RequiredUIAccess
    public void refresh(boolean fromModelRefresh) {
        if (isDisposed()) {
            return;
        }

        List<? extends Wrapper> selectedChanges = toList(iterateSelectedChanges());
        if (selectedChanges.isEmpty() && showAllChangesForEmptySelection()) {
            selectedChanges = toList(iterateAllChanges());
        }

        Wrapper currentChange = myCurrentChange;
        Wrapper selectedChange = currentChange != null ? find(selectedChanges, currentChange) : null;
        if (keepsCurrentChange(fromModelRefresh, currentChange, selectedChange,
            () -> forceKeepCurrentFileWhileFocused() && getContext().isWindowFocused() && getContext().isFocused())) {
            // Do not automatically switch focused viewer
            if (selectedChanges.size() == 1 && find(toList(iterateAllChanges()), currentChange) != null) {
                selectChange(currentChange); // Restore selection if necessary
            }
            return;
        }

        if (selectedChanges.isEmpty()) {
            setCurrentChange(null);
            return;
        }

        if (selectedChange == null) {
            setCurrentChange(selectedChanges.get(0));
            return;
        }

        setCurrentChange(selectedChange);
    }

    /**
     * A model refresh keeps the current change of a focused viewer when the selection lost it,
     * unless that change is a {@link #isPlaceholder placeholder} waiting for the real one.
     *
     * @param keepFocusedFile evaluated only when the other conditions hold
     */
    static boolean keepsCurrentChange(boolean fromModelRefresh,
                                      @Nullable Wrapper currentChange,
                                      @Nullable Wrapper selectedChange,
                                      BooleanSupplier keepFocusedFile) {
        return fromModelRefresh
            && selectedChange == null
            && currentChange != null
            && !(currentChange.getUserObject() instanceof Change change && isPlaceholder(change))
            && keepFocusedFile.getAsBoolean();
    }

    /**
     * A change restored from the saved changelists before the first {@link consulo.versionControlSystem.change.ChangeListManager} refresh.
     */
    static boolean isPlaceholder(Change change) {
        return change.getBeforeRevision() instanceof FakeRevision || change.getAfterRevision() instanceof FakeRevision;
    }

    @Override
    public @Nullable String getCurrentChangeName() {
        Wrapper currentChange = myCurrentChange;
        if (currentChange == null) {
            return null;
        }
        return currentChange.getPresentableName();
    }

    @RequiredUIAccess
    public void setCurrentChange(@Nullable Wrapper change) {
        myCurrentChange = change;
        updateRequest();
    }

    public @Nullable Wrapper getCurrentChange() {
        return myCurrentChange;
    }

    /**
     * 0-based position of {@link #getCurrentChange()} among all changes, or {@code -1} if it cannot be determined:
     * there is no current change, it is not among all changes, or there are too many changes to count.
     */
    @Override
    @RequiredUIAccess
    public int getCurrentChangeIndex() {
        Wrapper currentChange = myCurrentChange;
        if (currentChange == null) {
            return -1;
        }
        List<? extends Wrapper> allChanges = toListIfNotMany(iterateAllChanges(), true);
        return allChanges != null ? allChanges.indexOf(currentChange) : -1;
    }

    @Override
    @RequiredUIAccess
    public List<FilePath> getAllChangePaths() {
        List<FilePath> result = new ArrayList<>();
        for (Wrapper change : iterateAllChanges()) {
            result.add(change.getFilePath());
        }
        return result;
    }

    @Override
    @RequiredUIAccess
    public boolean showChange(FilePath path) {
        Wrapper change = null;
        for (Wrapper it : iterateAllChanges()) {
            if (path.equals(it.getFilePath())) {
                change = it;
                break;
            }
        }
        if (change == null) {
            return false;
        }
        setCurrentChange(change);
        selectChange(change);
        return true;
    }

    @Override
    protected List<AnAction> getNavigationActions() {
        List<AnAction> actions = new ArrayList<>(super.getNavigationActions());
        actions.add(createGoToChangeAction());
        return actions;
    }

    protected AnAction createGoToChangeAction() {
        return new PresentableGoToChangePopupAction<>(new MyGoToChangePopupController());
    }

    private ListSelection<Wrapper> getGroupOrMultiSelectionListSelection() {
        Wrapper currentChange = getCurrentChange();
        if (currentChange == null) {
            return ListSelection.empty();
        }
        // If there is an explicit multiple selection (2+ items), scope the navigation to it.
        List<Wrapper> selectedChanges = toList(iterateSelectedChanges());
        if (selectedChanges.size() > 1) {
            return ListSelection.create(selectedChanges, currentChange);
        }
        List<Wrapper> groupChanges = toListIfNotMany(iterateChangesInSameGroup(currentChange), true);
        if (groupChanges == null) {
            return ListSelection.empty();
        }
        return ListSelection.create(groupChanges, currentChange);
    }

    private class MyGoToChangePopupController implements MutableDiffRequestProcessorNavigator<Wrapper> {
        @Override
        public ListSelection<Wrapper> getCurrentList() {
            return getGroupOrMultiSelectionListSelection();
        }

        @Override
        public void selectNext(boolean fromDifferences) {
        }

        @Override
        public void selectPrev(boolean fromDifferences) {
        }

        @Override
        @RequiredUIAccess
        public void select(Wrapper change) {
            setCurrentChange(change);
            selectChange(change);
        }

        @Override
        public @Nullable PresentableChange getChangePresentation(Wrapper change) {
            return change;
        }
    }

    @Override
    protected boolean hasNextChange() {
        PrevNextDifferenceIterable strategy = getSelectionStrategy(true);
        return strategy != null && strategy.canGoNext();
    }

    @Override
    protected boolean hasPrevChange() {
        PrevNextDifferenceIterable strategy = getSelectionStrategy(true);
        return strategy != null && strategy.canGoPrev();
    }

    @Override
    @RequiredUIAccess
    protected void goToNextChange(boolean fromDifferences) {
        goToNextChangeImpl(fromDifferences, () -> {
            Objects.requireNonNull(getSelectionStrategy(false)).goNext();
        });
    }

    @Override
    @RequiredUIAccess
    protected void goToPrevChange(boolean fromDifferences) {
        goToPrevChangeImpl(fromDifferences, () -> {
            Objects.requireNonNull(getSelectionStrategy(false)).goPrev();
        });
    }

    @RequiredUIAccess
    private void goToNextChangeImpl(boolean fromDifferences, Runnable navigationTask) {
        navigationTask.run();
        updateRequest(false, fromDifferences ? ScrollToPolicy.FIRST_CHANGE : null);
    }

    @RequiredUIAccess
    private void goToPrevChangeImpl(boolean fromDifferences, Runnable navigationTask) {
        navigationTask.run();
        updateRequest(false, fromDifferences ? ScrollToPolicy.LAST_CHANGE : null);
    }

    @Override
    protected boolean isNavigationEnabled() {
        return true;
    }

    private @Nullable PrevNextDifferenceIterable getSelectionStrategy(boolean fromUpdate) {
        if (myCurrentChange == null) {
            return null;
        }

        List<? extends Wrapper> selectedChanges = toListIfNotMany(iterateSelectedChanges(), fromUpdate);
        if (selectedChanges == null) {
            return DumbPrevNextDifferenceIterable.INSTANCE;
        }
        if (selectedChanges.size() > 1) {
            return new ChangesNavigatable(selectedChanges, selectedChanges.get(0), false);
        }
        if (selectedChanges.isEmpty() && !showAllChangesForEmptySelection()) {
            return null;
        }

        List<? extends Wrapper> allChanges = toListIfNotMany(iterateAllChanges(), fromUpdate);
        if (allChanges == null) {
            return DumbPrevNextDifferenceIterable.INSTANCE;
        }
        if (allChanges.isEmpty()) {
            return null;
        }

        Wrapper selection = selectedChanges.isEmpty() ? allChanges.get(0) : selectedChanges.get(0);
        return new ChangesNavigatable(allChanges, selection, true);
    }

    private class ChangesNavigatable implements PrevNextDifferenceIterable {
        private final List<? extends Wrapper> myChanges;
        private final Wrapper myFallback;
        private final boolean myUpdateSelection;

        ChangesNavigatable(List<? extends Wrapper> allChanges, Wrapper fallback, boolean updateSelection) {
            myChanges = allChanges;
            myFallback = fallback;
            myUpdateSelection = updateSelection;
        }

        @Override
        public boolean canGoNext() {
            if (myCurrentChange == null) {
                return false;
            }

            int index = myChanges.indexOf(myCurrentChange);
            return index == -1 || index < myChanges.size() - 1;
        }

        @Override
        public boolean canGoPrev() {
            if (myCurrentChange == null) {
                return false;
            }

            int index = myChanges.indexOf(myCurrentChange);
            return index == -1 || index > 0;
        }

        @Override
        @RequiredUIAccess
        public void goNext() {
            int index = myChanges.indexOf(myCurrentChange);
            if (index != -1) {
                select(myChanges.get(index + 1));
            }
            else {
                select(myFallback);
            }
        }

        @Override
        @RequiredUIAccess
        public void goPrev() {
            int index = myChanges.indexOf(myCurrentChange);
            if (index != -1) {
                select(myChanges.get(index - 1));
            }
            else {
                select(myFallback);
            }
        }

        @RequiredUIAccess
        private void select(Wrapper change) {
            myCurrentChange = change;
            if (myUpdateSelection) {
                selectChange(change);
            }
        }
    }

    public static <T> @Nullable List<T> toListIfNotMany(Iterable<? extends T> iterable, boolean fromUpdate) {
        if (!fromUpdate) {
            return toList(iterable);
        }

        List<T> result = new ArrayList<>();
        for (T item : iterable) {
            result.add(item);
            if (result.size() > ChangesUtil.MANY_CHANGES_THRESHOLD) {
                return null;
            }
        }
        return result;
    }

    private static <T> List<T> toList(Iterable<? extends T> iterable) {
        List<T> result = new ArrayList<>();
        for (T item : iterable) {
            result.add(item);
        }
        return result;
    }

    private static @Nullable Wrapper find(List<? extends Wrapper> changes, Wrapper change) {
        for (Wrapper it : changes) {
            if (change.equals(it)) {
                return it;
            }
        }
        return null;
    }

    private static class DumbPrevNextDifferenceIterable implements PrevNextDifferenceIterable {
        public static final DumbPrevNextDifferenceIterable INSTANCE = new DumbPrevNextDifferenceIterable();

        @Override
        public boolean canGoPrev() {
            return true;
        }

        @Override
        public boolean canGoNext() {
            return true;
        }

        @Override
        public void goPrev() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void goNext() {
            throw new UnsupportedOperationException();
        }
    }

    public abstract static class Wrapper implements PresentableChange {
        public abstract Object getUserObject();

        public abstract @Nullable String getPresentableName();

        public abstract @Nullable DiffRequestProducer createProducer(@Nullable Project project);

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (o == null) {
                return false;
            }
            if (getClass() != o.getClass()) {
                return false;
            }

            Wrapper wrapper = (Wrapper) o;
            return Objects.equals(getUserObject(), wrapper.getUserObject());
        }

        @Override
        public int hashCode() {
            return getUserObject().hashCode();
        }
    }

    public static class ChangeWrapper extends Wrapper {
        protected final Change change;
        protected final @Nullable Object nodeTag;

        public ChangeWrapper(Change change) {
            this(change, null);
        }

        public ChangeWrapper(Change change, @Nullable Object nodeTag) {
            this.change = change;
            this.nodeTag = nodeTag;
        }

        @Override
        public Object getUserObject() {
            return change;
        }

        @Override
        public FilePath getFilePath() {
            return ChangesUtil.getFilePath(change);
        }

        @Override
        public FileStatus getFileStatus() {
            return change.getFileStatus();
        }

        @Override
        public @Nullable String getPresentableName() {
            return getFilePath().getName();
        }

        @Override
        public @Nullable Object getTag() {
            return nodeTag;
        }

        @Override
        public @Nullable DiffRequestProducer createProducer(@Nullable Project project) {
            if (isPlaceholder(change)) {
                LoadingDiffRequest request = new LoadingDiffRequest(ChangeDiffRequestProducer.getRequestTitle(change));
                return new ErrorChangeRequestProducer(change, request);
            }

            ChangeDiffRequestProducer producer = ChangeDiffRequestProducer.create(project, change);

            if (producer == null) {
                ErrorDiffRequest request = new ErrorDiffRequest(DiffLocalize.errorCantShowDiffMessage().get());
                return new ErrorChangeRequestProducer(change, request);
            }

            return producer;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (o == null) {
                return false;
            }
            if (getClass() != o.getClass()) {
                return false;
            }

            ChangeWrapper wrapper = (ChangeWrapper) o;
            return ChangeListChange.HASHING_STRATEGY.equals(wrapper.change, change) && Objects.equals(wrapper.nodeTag, nodeTag);
        }

        @Override
        public int hashCode() {
            return Objects.hash(change, nodeTag);
        }
    }

    protected static class UnversionedFileWrapper extends Wrapper {
        protected final FilePath path;

        public UnversionedFileWrapper(FilePath path) {
            this.path = path;
        }

        @Override
        public FilePath getFilePath() {
            return path;
        }

        @Override
        public FileStatus getFileStatus() {
            return FileStatus.UNKNOWN;
        }

        @Override
        public @Nullable Object getTag() {
            return ChangesTreeGroupKind.UNVERSIONED;
        }

        @Override
        public Object getUserObject() {
            return path;
        }

        @Override
        public @Nullable String getPresentableName() {
            return path.getName();
        }

        @Override
        public @Nullable DiffRequestProducer createProducer(@Nullable Project project) {
            return UnversionedDiffRequestProducer.create(project, path);
        }
    }

    private static class ErrorChangeRequestProducer implements DiffRequestProducer {
        private final Change myChange;
        private final DiffRequest myRequest;

        ErrorChangeRequestProducer(Change change, DiffRequest request) {
            myChange = change;
            myRequest = request;
        }

        @Override
        public String getName() {
            return ChangeDiffRequestProducer.getRequestTitle(myChange);
        }

        @Override
        public DiffRequest process(UserDataHolder context, ProgressIndicator indicator) throws ProcessCanceledException {
            return myRequest;
        }
    }
}
