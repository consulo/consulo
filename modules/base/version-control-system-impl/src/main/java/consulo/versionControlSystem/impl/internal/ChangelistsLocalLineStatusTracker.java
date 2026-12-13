// Copyright 2000-2022 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal;

import consulo.application.util.registry.Registry;
import consulo.codeEditor.Editor;
import consulo.codeEditor.markup.LineMarkerPresentation;
import consulo.codeEditor.markup.LineMarkerPresentationContext;
import consulo.diff.internal.DiffImplUtil;
import consulo.diff.util.Range;
import consulo.diff.util.Side;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.DocumentReference;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.proxy.EventDispatcher;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.InputDetails;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnSeparator;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.ex.action.DumbAwareToggleAction;
import consulo.ui.ex.action.KeepPopupOnPerform;
import consulo.ui.layout.DockLayout;
import consulo.undoRedo.BasicUndoableAction;
import consulo.undoRedo.CommandProcessor;
import consulo.undoRedo.ProjectUndoManager;
import consulo.undoRedo.UndoManager;
import consulo.undoRedo.event.CommandEvent;
import consulo.undoRedo.event.CommandListener;
import consulo.util.collection.WeakList;
import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.change.ChangeListManager;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.ChangeListManagerImpl;
import consulo.versionControlSystem.impl.internal.change.ChangeListWorker;
import consulo.versionControlSystem.impl.internal.commit.CommitChunkService;
import consulo.versionControlSystem.lineStatus.ExclusionState;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerListener;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerManagerI;
import consulo.versionControlSystem.lineStatus.LocalRange;
import consulo.versionControlSystem.lineStatus.PartialCommitContent;
import consulo.versionControlSystem.lineStatus.PartialCommitHelper;
import consulo.versionControlSystem.lineStatus.PartialLocalLineStatusTracker;
import consulo.versionControlSystem.lineStatus.RangeExclusionState;
import consulo.versionControlSystem.lineStatus.VcsRange;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.util.VcsUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

public class ChangelistsLocalLineStatusTracker extends LocalLineStatusTrackerImpl
    implements PartialLocalLineStatusTracker, ChangeListWorker.PartialChangeTracker {
    private static final Logger LOG = Logger.getInstance(ChangelistsLocalLineStatusTracker.class);

    private final ChangeListManagerImpl myChangeListManager;
    private final LineStatusTrackerManager myLstManager;
    private final ActiveChangeListTracker myActiveChangeListTracker;
    private final UndoManager myUndoManager;

    private final boolean myUndoStateRecordingEnabled = Registry.is("vcs.enable.partial.changelists.undo", true);
    private final boolean myRedoStateRecordingEnabled = Registry.is("vcs.enable.partial.changelists.redo", false);

    private ChangeListMarker myDefaultMarker;

    // Initial state from ChangeListWorker or DefaultChangelist if initialized by typing
    private @Nullable String myInitialChangeListId = null;
    // Track changelist for a file without changed lines. Ex: executable bit change.
    private @Nullable String myLastKnownTrackerChangeListId = null;
    private final Set<String> myAffectedChangeLists = new HashSet<>();

    private boolean myHasUndoInCommand = false;

    private final Map<ChangeListMarker, Boolean> myInitialExcludeState = new LinkedHashMap<>();

    private final WeakList<MyUndoableAction> myUndoableActions = new WeakList<>();

    private final EventDispatcher<PartialLocalLineStatusTracker.Listener> myEventDispatcher =
        EventDispatcher.create(PartialLocalLineStatusTracker.Listener.class);

    ChangelistsLocalLineStatusTracker(Project project, Document document, VirtualFile virtualFile) {
        super(project, document, virtualFile);
        myChangeListManager = ChangeListManagerImpl.getInstanceImpl(project);
        myLstManager = LineStatusTrackerManager.getInstanceImpl(project);
        myActiveChangeListTracker = ActiveChangeListTracker.getInstance(project);
        myUndoManager = ProjectUndoManager.getInstance(project);

        myDefaultMarker = new ChangeListMarker(myChangeListManager.getDefaultChangeList());
        myAffectedChangeLists.add(myDefaultMarker.changelistId());

        if (myUndoStateRecordingEnabled) {
            document.addDocumentListener(new MyUndoDocumentListener(), myDisposable);
            project.getMessageBus().connect(myDisposable).subscribe(CommandListener.class, new MyUndoCommandListener());
            Disposer.register(myDisposable, this::dropExistingUndoActions);
        }

        Disposer.register(myDisposable, () -> myEventDispatcher.getListeners().clear());

        myDocumentTracker.addHandler(new PartialDocumentTrackerHandler());
        assert getBlocks().isEmpty();
    }

    @Override
    protected LocalRange toRange(DocumentTracker.Block block) {
        return new LocalRange(block.getStart(), block.getEnd(), block.getVcsStart(), block.getVcsEnd(),
            getOurData(block).getInnerRanges(),
            getMarker(block).changelistId(), getExcludedFromCommit(block));
    }

    private List<LocalRange> toIncludedRanges(DocumentTracker.Block block, RangeExclusionState.Partial exclusionState) {
        List<LocalRange> result = new ArrayList<>();
        String changelistId = getMarker(block).changelistId();

        exclusionState.iterateIncludedDeletionRanges(block.getRange(), deletedRange ->
            result.add(new LocalRange(deletedRange.start1(), deletedRange.end1(), deletedRange.start2(), deletedRange.end2(), null,
                changelistId, RangeExclusionState.Included.INSTANCE)));
        exclusionState.iterateIncludedAdditionRanges(block.getRange(), addedRange ->
            result.add(new LocalRange(addedRange.start1(), addedRange.end1(), addedRange.start2(), addedRange.end2(), null,
                changelistId, RangeExclusionState.Included.INSTANCE)));

        return result;
    }

    @Override
    public List<String> getAffectedChangeListsIds() {
        return myDocumentTracker.readLock(() -> {
            assert !myAffectedChangeLists.isEmpty();
            return new ArrayList<>(myAffectedChangeLists);
        });
    }

    private void updateAffectedChangeLists() {
        updateAffectedChangeLists(true);
    }

    private void updateAffectedChangeLists(boolean notifyChangeListManager) {
        Set<String> oldIds = new HashSet<>();
        Set<String> newIds = new HashSet<>();

        for (DocumentTracker.Block block : getBlocks()) {
            newIds.add(getMarker(block).changelistId());
        }

        if (!isInitialized() && myInitialChangeListId != null) {
            newIds.add(myInitialChangeListId);
        }

        if (newIds.isEmpty()) {
            String listId = myLastKnownTrackerChangeListId != null ? myLastKnownTrackerChangeListId : myDefaultMarker.changelistId();
            newIds.add(listId);
        }

        if (newIds.size() == 1) {
            myLastKnownTrackerChangeListId = newIds.iterator().next();
        }

        oldIds.addAll(myAffectedChangeLists);

        myAffectedChangeLists.clear();
        myAffectedChangeLists.addAll(newIds);

        if (!oldIds.equals(newIds)) {
            if (notifyChangeListManager) {
                // It's OK to call this under documentTracker.writeLock, as this method will not grab CLM lock.
                myChangeListManager.notifyChangelistsChanged(VcsUtil.getFilePath(getVirtualFile()),
                    new ArrayList<>(oldIds), new ArrayList<>(newIds));
            }

            myEventDispatcher.getMulticaster().onChangeListsChange(this);
        }

        myEventDispatcher.getMulticaster().onChangeListMarkerChange(this);
    }

    @Override
    @RequiredUIAccess
    public void setBaseRevision(CharSequence vcsContent) {
        String changelistId = !isInitialized() ? myInitialChangeListId : null;
        myInitialChangeListId = null;

        setBaseRevisionContent(vcsContent, () -> {
            if (changelistId != null) {
                myActiveChangeListTracker.runUnderChangeList(changelistId, () ->
                    myDocumentTracker.writeLock(myDocumentTracker::updateFrozenContentIfNeeded));
            }
        });

        myDocumentTracker.writeLock(() -> updateAffectedChangeLists());

        dropExistingUndoActions();
        if (isValid()) {
            myEventDispatcher.getMulticaster().onBecomingValid(this);
        }
    }

    @RequiredUIAccess
    public void replayChangesFromDocumentEvents(List<DocumentEvent> events) {
        if (events.isEmpty() || !getBlocks().isEmpty()) {
            return;
        }
        updateDocument(Side.LEFT, vcsDocument -> {
            for (int i = events.size() - 1; i >= 0; i--) {
                DocumentEvent event = events.get(i);
                vcsDocument.replaceString(event.getOffset(), event.getOffset() + event.getNewLength(), event.getOldFragment());
            }
        });
    }


    @Override
    public void initChangeTracking(String defaultId, List<String> changelistsIds, @Nullable String fileChangelistId) {
        myDocumentTracker.writeLock(() -> {
            myDefaultMarker = new ChangeListMarker(defaultId);

            if (!isInitialized()) {
                myInitialChangeListId = fileChangelistId;
            }

            myLastKnownTrackerChangeListId = fileChangelistId;

            Set<String> idsSet = new HashSet<>(changelistsIds);
            moveMarkers(block -> !idsSet.contains(getMarker(block).changelistId()), myDefaultMarker);

            // no need to notify CLM, as we're inside it's action
            updateAffectedChangeLists(false);
        });
    }

    @Override
    public void defaultListChanged(String oldListId, String newListId) {
        myDocumentTracker.writeLock(() -> {
            myDefaultMarker = new ChangeListMarker(newListId);
        });
    }

    @Override
    public void changeListRemoved(String listId) {
        myDocumentTracker.writeLock(() -> {
            if (!myAffectedChangeLists.contains(listId)) {
                return;
            }

            if (!isInitialized() && Objects.equals(myInitialChangeListId, listId)) {
                myInitialChangeListId = null;
            }

            if (Objects.equals(myLastKnownTrackerChangeListId, listId)) {
                myLastKnownTrackerChangeListId = null;
            }

            moveMarkers(block -> getMarker(block).changelistId().equals(listId), myDefaultMarker);

            updateAffectedChangeLists(false);
        });
    }

    @Override
    public void moveChanges(String fromListId, String toListId) {
        myDocumentTracker.writeLock(() -> {
            if (!myAffectedChangeLists.contains(fromListId)) {
                return;
            }

            if (!isInitialized() && Objects.equals(myInitialChangeListId, fromListId)) {
                myInitialChangeListId = toListId;
            }

            if (Objects.equals(myLastKnownTrackerChangeListId, fromListId)) {
                myLastKnownTrackerChangeListId = toListId;
            }

            moveMarkers(block -> getMarker(block).changelistId().equals(fromListId), new ChangeListMarker(toListId));

            updateAffectedChangeLists(false);
        });
    }

    @Override
    public void moveChangesTo(String toListId) {
        myDocumentTracker.writeLock(() -> {
            if (!isInitialized()) {
                myInitialChangeListId = toListId;
            }

            myLastKnownTrackerChangeListId = toListId;

            moveMarkers(block -> true, new ChangeListMarker(toListId));

            updateAffectedChangeLists(false);
        });
    }

    private void moveMarkers(Predicate<DocumentTracker.Block> condition, ChangeListMarker toMarker) {
        List<DocumentTracker.Block> affectedBlocks = new ArrayList<>();

        for (DocumentTracker.Block block : getBlocks()) {
            if (!getMarker(block).equals(toMarker) &&
                condition.test(block)) {
                setMarker(block, toMarker);
                affectedBlocks.add(block);
            }
        }

        if (!affectedBlocks.isEmpty()) {
            dropExistingUndoActions();

            updateHighlighters();
        }
    }


    private class MyUndoDocumentListener implements DocumentListener {
        @Override
        public void beforeDocumentChange(DocumentEvent event) {
            if (getProject().isDisposed()) {
                return;
            }
            if (myHasUndoInCommand) {
                return;
            }
            if (myUndoManager.isUndoOrRedoInProgress()) {
                return;
            }
            if (!CommandProcessor.getInstance().hasCurrentCommand()) {
                return;
            }
            myHasUndoInCommand = true;

            registerUndoAction(true);
        }
    }

    private class MyUndoCommandListener implements CommandListener {
        @Override
        public void commandStarted(CommandEvent event) {
            if (!CommandProcessor.getInstance().isUndoTransparentActionInProgress()) {
                myHasUndoInCommand = false;
            }
        }

        @Override
        public void commandFinished(CommandEvent event) {
            if (!CommandProcessor.getInstance().isUndoTransparentActionInProgress()) {
                myHasUndoInCommand = false;
            }
        }

        @Override
        public void undoTransparentActionStarted() {
            if (!CommandProcessor.getInstance().hasCurrentCommand()) {
                myHasUndoInCommand = false;
            }
        }

        @Override
        public void undoTransparentActionFinished() {
            if (!CommandProcessor.getInstance().hasCurrentCommand()) {
                myHasUndoInCommand = false;
            }
        }


        @Override
        public void beforeCommandFinished(CommandEvent event) {
            registerRedoAction();
        }

        @Override
        public void beforeUndoTransparentActionFinished() {
            registerRedoAction();
        }

        private void registerRedoAction() {
            if (myHasUndoInCommand && myRedoStateRecordingEnabled) {
                registerUndoAction(false);
            }
        }
    }

    private void dropExistingUndoActions() {
        List<MyUndoableAction> actions = myUndoableActions.copyAndClear();
        for (MyUndoableAction action : actions) {
            action.drop();
        }
    }

    @RequiredUIAccess
    private void registerUndoAction(boolean undo) {
        List<RangeState> undoState = collectRangeStates();
        MyUndoableAction action = new MyUndoableAction(getProject(), getDocument(), undoState, undo);
        myUndoManager.undoableActionPerformed(action);
        myUndoableActions.add(action);
    }

    private class PartialDocumentTrackerHandler implements DocumentTracker.Handler {
        @Override
        public void onRangeRefreshed(DocumentTracker.Block before, List<DocumentTracker.Block> after) {
            // TODO: try to keep partial on minor typing
            RangeExclusionState beforeState = getExcludedFromCommit(before);
            RangeExclusionState excludedFromCommit = beforeState instanceof RangeExclusionState.Partial
                ? RangeExclusionState.Excluded.INSTANCE
                : beforeState;
            ChangeListMarker marker = getMarker(before);
            for (DocumentTracker.Block block : after) {
                setExcludedFromCommit(block, excludedFromCommit);
                setMarker(block, marker);
            }
        }

        @Override
        public void onRangesChanged(List<DocumentTracker.Block> before, DocumentTracker.Block after) {
            String activeChangeListId = myActiveChangeListTracker.getActiveChangeListId();
            ChangeListMarker activeMarker = activeChangeListId != null ? new ChangeListMarker(activeChangeListId) : myDefaultMarker;

            // TODO: try to keep partial on minor typing
            boolean shouldExclude;
            if (before.isEmpty()) {
                List<DocumentTracker.Block> changeListBlocks = new ArrayList<>();
                for (DocumentTracker.Block block : getBlocks()) {
                    if (getMarker(block).equals(activeMarker)) {
                        changeListBlocks.add(block);
                    }
                }
                // default value for new blocks: include only if all changed blocks from this changelist are included
                shouldExclude = changeListBlocks.isEmpty() ||
                    changeListBlocks.stream().anyMatch(it -> getExcludedFromCommit(it) != RangeExclusionState.Included.INSTANCE);
            }
            else {
                shouldExclude = before.stream().allMatch(it -> getExcludedFromCommit(it) == RangeExclusionState.Excluded.INSTANCE);
            }
            setExcludedFromCommit(after, shouldExclude ? RangeExclusionState.Excluded.INSTANCE : RangeExclusionState.Included.INSTANCE);

            List<ChangeListMarker> affectedMarkers = before.stream().map(ChangelistsLocalLineStatusTracker.this::getMarker).distinct().toList();
            if (affectedMarkers.isEmpty()) {
                // put new blocks into original changelist when initializing base revision
                // put new blocks into default changelist otherwise
                setMarker(after, activeMarker);
            }
            else if (affectedMarkers.size() == 1) {
                // put block into same changelist on consensus
                setMarker(after, affectedMarkers.get(0));
            }
            else {
                // conflict - put block into default changelist, notify user
                setMarker(after, myDefaultMarker);
                myLstManager.notifyInactiveRangesDamaged(getVirtualFile());
            }
        }

        @Override
        public void onRangeShifted(DocumentTracker.Block before, DocumentTracker.Block after) {
            setExcludedFromCommit(after, getExcludedFromCommit(before));
            setMarker(after, getMarker(before));
        }

        @Override
        public boolean mergeRanges(DocumentTracker.Block block1, DocumentTracker.Block block2, DocumentTracker.Block merged) {
            if (getMarker(block1).equals(getMarker(block2)) &&
                getExcludedFromCommit(block1).equals(getExcludedFromCommit(block2))) {
                setMarker(merged, getMarker(block1));
                setExcludedFromCommit(merged, getExcludedFromCommit(block1));
                return true;
            }

            if (block1.getRange().isEmpty()) {
                setMarker(merged, getMarker(block2));
                setExcludedFromCommit(merged, getExcludedFromCommit(block2));
                return true;
            }
            if (block2.getRange().isEmpty()) {
                setMarker(merged, getMarker(block1));
                setExcludedFromCommit(merged, getExcludedFromCommit(block1));
                return true;
            }

            return false;
        }

        @Override
        public void afterBulkRangeChange(boolean isDirty) {
            updateAffectedChangeLists();
            fireExcludedFromCommitChanged();
        }

        @Override
        public void onUnfreeze() {
            if (!myInitialExcludeState.isEmpty()) {
                for (DocumentTracker.Block block : getBlocks()) {
                    Boolean initWithExclusion = myInitialExcludeState.get(getMarker(block));
                    if (initWithExclusion == null) {
                        continue;
                    }
                    setExcludedFromCommit(block, initWithExclusion ? RangeExclusionState.Excluded.INSTANCE : RangeExclusionState.Included.INSTANCE);
                }
                myInitialExcludeState.clear();
            }

            if (isValid()) {
                myEventDispatcher.getMulticaster().onBecomingValid(ChangelistsLocalLineStatusTracker.this);
            }
        }
    }


    boolean hasPartialState() {
        return myDocumentTracker.readLock(() -> {
            if (myAffectedChangeLists.size() > 1) {
                return true;
            }

            boolean hasIncluded = false;
            boolean hasExcluded = false;
            for (DocumentTracker.Block block : getBlocks()) {
                RangeExclusionState exclusionState = getExcludedFromCommit(block);
                if (exclusionState.hasIncluded()) {
                    hasIncluded = true;
                }
                if (exclusionState.hasExcluded()) {
                    hasExcluded = true;
                }
            }
            return hasIncluded && hasExcluded;
        });
    }

    boolean hasPendingPartialState() {
        return myDocumentTracker.readLock(() ->
            !myInitialExcludeState.isEmpty() ||
                myInitialChangeListId != null && !myAffectedChangeLists.contains(myInitialChangeListId));
    }

    @Override
    public boolean hasPartialChangesToCommit() {
        return myDocumentTracker.readLock(() ->
            myAffectedChangeLists.size() > 1 || getBlocks().stream().anyMatch(it -> getExcludedFromCommit(it).hasExcluded()));
    }

    @Override
    @RequiredUIAccess
    public PartialCommitHelper handlePartialCommit(Side side, List<String> changelistIds, boolean honorExcludedFromCommit) {
        ToCommitCondition toCommitCondition = new ToCommitCondition(changelistIds, honorExcludedFromCommit);

        String contentToCommit = myDocumentTracker.writeLock(() -> {
            myDocumentTracker.updateFrozenContentIfNeeded();
            String content = myDocumentTracker.getContentWithPartiallyAppliedBlocks(side, toCommitCondition);
            if (content == null) {
                LOG.warn("handlePartialCommit - frozen tracker: " + this);
                return myDocumentTracker.getContent(side).toString();
            }
            return content;
        });

        return new PartialCommitHelper(contentToCommit) {
            @Override
            @RequiredUIAccess
            public void applyChanges() {
                applyPartialCommitChanges(side, toCommitCondition, contentToCommit);
            }
        };
    }

    @RequiredUIAccess
    private void applyPartialCommitChanges(Side side, ToCommitCondition toCommitCondition, String contentToCommit) {
        if (isReleased()) {
            return;
        }

        boolean success = updateDocument(side, doc -> myDocumentTracker.doFrozen(side, () -> {
            myDocumentTracker.partiallyApplyBlocks(side, toCommitCondition);

            doc.setText(contentToCommit);
        }));

        if (!success) {
            LOG.warn("Can't update document state on partial commit: " + getVirtualFile());
        }
    }

    @Override
    @RequiredUIAccess
    public void rollbackChanges(List<String> changelistsIds, boolean honorExcludedFromCommit) {
        ToCommitCondition toCommitCondition = new ToCommitCondition(changelistsIds, honorExcludedFromCommit);
        runBulkRollback(toCommitCondition);
    }

    @Override
    public @Nullable String getChangesToBeCommitted(Side side, List<String> changelistIds, boolean honorExcludedFromCommit) {
        return myDocumentTracker.readLock(() -> {
            if (!isValid() || myDocumentTracker.isFrozen()) {
                return null;
            }
            ToCommitCondition toCommitCondition = new ToCommitCondition(changelistIds, honorExcludedFromCommit);
            String content = myDocumentTracker.getContentWithPartiallyAppliedBlocks(side, toCommitCondition);
            if (content == null) {
                LOG.warn("getChangesToBeCommitted - frozen tracker: " + this);
                return myDocumentTracker.getContent(side).toString();
            }
            return content;
        });
    }

    @Override
    public @Nullable PartialCommitContent getPartialCommitContent(List<String> changelistIds, boolean honorExcludedFromCommit) {
        return myDocumentTracker.readLock(() -> {
            if (!isValid()) {
                return null;
            }

            ToCommitCondition toCommitCondition = new ToCommitCondition(changelistIds, honorExcludedFromCommit);
            CharSequence vcsContent = myDocumentTracker.getContent(Side.LEFT);
            CharSequence currentContent = myDocumentTracker.getContent(Side.RIGHT);
            List<LocalRange> ranges = new ArrayList<>();
            for (DocumentTracker.Block block : getBlocks()) {
                if (block.getRange().isEmpty()) {
                    continue;
                }
                RangeExclusionState exclusionState = toCommitCondition.apply(block);
                if (exclusionState == RangeExclusionState.Included.INSTANCE) {
                    ranges.add(toRange(block));
                }
                else if (exclusionState instanceof RangeExclusionState.Partial partial) {
                    ranges.addAll(toIncludedRanges(block, partial));
                }
            }

            return new PartialCommitContent(vcsContent, currentContent, ranges);
        });
    }

    private class ToCommitCondition implements Function<DocumentTracker.Block, RangeExclusionState> {
        private final Set<String> myIdsSet;
        private final boolean myHonorExcludedFromCommit;

        private ToCommitCondition(List<String> changelistsIds, boolean honorExcludedFromCommit) {
            myIdsSet = new HashSet<>(changelistsIds);
            myHonorExcludedFromCommit = honorExcludedFromCommit;
        }

        @Override
        public RangeExclusionState apply(DocumentTracker.Block block) {
            if (!myIdsSet.contains(getMarker(block).changelistId())) {
                return RangeExclusionState.Excluded.INSTANCE;
            }
            if (myHonorExcludedFromCommit) {
                return getExcludedFromCommit(block);
            }
            else {
                return RangeExclusionState.Included.INSTANCE;
            }
        }
    }


    public String getDefaultChangelistId() {
        return myDefaultMarker.changelistId();
    }

    @Override
    protected LineStatusGutterMarkerRenderer createRenderer() {
        return new MyLineStatusMarkerRenderer(this);
    }

    private static class MyLineStatusMarkerRenderer extends LineStatusGutterMarkerRenderer {
        MyLineStatusMarkerRenderer(ChangelistsLocalLineStatusTracker tracker) {
            super(tracker);
        }

        @Override
        protected ChangelistsLocalLineStatusTracker getTracker() {
            return (ChangelistsLocalLineStatusTracker) super.getTracker();
        }

        @Override
        protected List<? extends LineMarkerPresentation> paintGutterMarkers(List<VcsRange> ranges, LineMarkerPresentationContext context) {
            MyFlagsProvider flagsProvider = new MyFlagsProvider(getTracker().getDefaultChangelistId());
            return VcsLineMarkerBuilder.buildPresentations(ranges, flagsProvider, context);
        }

        static class MyFlagsProvider extends DefaultFlagsProvider {
            private final String myDefaultChangelistId;

            MyFlagsProvider(String defaultChangelistId) {
                myDefaultChangelistId = defaultChangelistId;
            }

            @Override
            public DefaultLineFlags getFlags(VcsRange range) {
                boolean ignored = range instanceof LocalRange localRange && !localRange.getChangelistId().equals(myDefaultChangelistId);
                return ignored ? DefaultLineFlags.IGNORED : DefaultLineFlags.DEFAULT;
            }
        }

        @Override
        @RequiredUIAccess
        public @Nullable Component createAdditionalInfoPanel(Editor editor,
                                                             VcsRange range,
                                                             @Nullable InputDetails details,
                                                             Disposable disposable) {
            Component superPanel = super.createAdditionalInfoPanel(editor, range, details, disposable);
            Component commitPanel = createCommitPanel(editor, range, details, disposable);

            if (superPanel == null || commitPanel == null) {
                return superPanel != null ? superPanel : commitPanel;
            }

            DockLayout panel = DockLayout.create(Space.NONE);
            panel.center(commitPanel);
            panel.right(superPanel);
            return panel;
        }

        @RequiredUIAccess
        private @Nullable Component createCommitPanel(Editor editor, VcsRange range, @Nullable InputDetails details, Disposable disposable) {
            if (!(range instanceof LocalRange localRange)) {
                return null;
            }
            return CommitChunkService.getInstance(getTracker().getProject())
                .getComponent(getTracker(), localRange, editor, disposable)
                .getCommitInput();
        }

        @Override
        @RequiredUIAccess
        public List<AnAction> createAdditionalToolbarActions(Editor editor,
                                                             VcsRange range,
                                                             @Nullable InputDetails details,
                                                             Disposable popupDisposable) {
            return createChangeListActions(editor, range, details);
        }

        private List<AnAction> createChangeListActions(Editor editor, VcsRange range, @Nullable InputDetails details) {
            if (!(range instanceof LocalRange localRange)) {
                return List.of();
            }

            List<LocalChangeList> changeLists = ChangeListManager.getInstance(getTracker().getProject()).getChangeLists();
            if (changeLists.stream().noneMatch(it -> it.getId().equals(localRange.getChangelistId()))) {
                return List.of();
            }

            DefaultActionGroup group =
                new DefaultActionGroup(VcsLocalize.exChangelists(), LocalizeValue.empty(), PlatformIconGroup.vcsChangelist());
            group.setPopup(true);
            if (changeLists.size() > 1) {
                group.add(AnSeparator.create(VcsLocalize.exChangelists()));
                for (LocalChangeList changeList : changeLists) {
                    group.add(new MoveToChangeListToggleAction(editor, range, details, changeList));
                }
                group.add(AnSeparator.getInstance());
            }
            group.add(new MoveToAnotherChangeListAction(editor, range, details));

            return List.of(group);
        }

        private class MoveToAnotherChangeListAction extends LineStatusMarkerPopupActions.RangeMarkerAction {
            private final @Nullable InputDetails myDetails;

            MoveToAnotherChangeListAction(Editor editor, VcsRange range, @Nullable InputDetails details) {
                super(editor, MyLineStatusMarkerRenderer.this.getTracker(), range, null);
                myDetails = details;
                getTemplatePresentation().setText(VcsLocalize.exNewChangelist());
            }

            @Override
            protected boolean isEnabled(Editor editor, VcsRange range) {
                return range instanceof LocalRange;
            }

            @Override
            @RequiredUIAccess
            protected void actionPerformed(Editor editor, VcsRange range) {
                MoveChangesLineStatusAction.moveToAnotherChangelist(getTracker(), (LocalRange) range)
                    .whenCompleteAsync((result, throwable) -> reopenRange(editor, range, myDetails), UIAccess.current());
            }
        }

        private class MoveToChangeListToggleAction extends DumbAwareToggleAction {
            private final Editor myEditor;
            private final VcsRange myRange;
            private final @Nullable InputDetails myDetails;
            private final LocalChangeList myChangelist;

            MoveToChangeListToggleAction(Editor editor, VcsRange range, @Nullable InputDetails details, LocalChangeList changelist) {
                super(LocalizeValue.of(StringUtil.trimMiddle(changelist.getName(), 60)));
                myEditor = editor;
                myRange = range;
                myDetails = details;
                myChangelist = changelist;
                getTemplatePresentation().setDisabledMnemonic(true);
                getTemplatePresentation().setKeepPopupOnPerform(KeepPopupOnPerform.NEVER);
            }

            @Override
            public void update(AnActionEvent e) {
                super.update(e);
                VcsRange newRange = findRange(myRange);
                e.getPresentation().setEnabled(newRange != null && !myEditor.isDisposed() && newRange instanceof LocalRange);
            }

            @Override
            public boolean isSelected(AnActionEvent e) {
                VcsRange newRange = findRange(myRange);
                if (newRange == null) {
                    return false;
                }
                if (!(newRange instanceof LocalRange localRange)) {
                    return false;
                }
                return localRange.getChangelistId().equals(myChangelist.getId());
            }

            @Override
            @RequiredUIAccess
            public void setSelected(AnActionEvent e, boolean state) {
                VcsRange newRange = findRange(myRange);
                if (newRange == null) {
                    return;
                }
                moveToChangeList(newRange, myChangelist, myEditor, myDetails);
            }
        }

        private @Nullable VcsRange findRange(VcsRange range) {
            return getTracker().findRange(range);
        }

        @RequiredUIAccess
        private void moveToChangeList(VcsRange range, LocalChangeList changeList, Editor editor, @Nullable InputDetails details) {
            getTracker().moveToChangelist(range, changeList);
            reopenRange(editor, range, details);
        }

        @Override
        public String toString() {
            return "MyLineStatusMarkerRenderer(tracker=" + getTracker() + ")";
        }
    }

    @Override
    @RequiredUIAccess
    public void moveToChangelist(VcsRange range, LocalChangeList changelist) {
        DocumentTracker.Block newRange = blockOperations.findBlock(range);
        if (newRange != null) {
            moveToChangelist(block -> block == newRange, changelist);
        }
    }

    @Override
    @RequiredUIAccess
    public void moveToChangelist(BitSet lines, LocalChangeList changelist) {
        moveToChangelist(block -> LineStatusTrackerBlockOperations.isSelectedByLine(block, lines), changelist);
    }

    @RequiredUIAccess
    public void recreateBlocks(Map<VcsRange, LocalChangeList> map) {
        myChangeListManager.executeUnderReadActionDataLock(() -> {
            Map<Range, DocumentTracker.BlockData> rangesToBlockData = new LinkedHashMap<>();
            for (Map.Entry<VcsRange, LocalChangeList> entry : map.entrySet()) {
                VcsRange range = entry.getKey();
                LocalChangeList changelist = entry.getValue();
                if (myChangeListManager.getChangeList(changelist.getId()) == null) {
                    return;
                }
                ChangeListMarker newMarker = new ChangeListMarker(changelist);
                ChangeListBlockData data = new ChangeListBlockData();
                data.marker = newMarker;
                rangesToBlockData.put(new Range(range.getVcsLine1(), range.getVcsLine2(), range.getLine1(), range.getLine2()), data);
            }

            myDocumentTracker.writeLock(() -> {
                myDocumentTracker.recreateBlocks(rangesToBlockData);
                dropExistingUndoActions();
                updateHighlighters();
                updateAffectedChangeLists();
            });
        });
    }

    @RequiredUIAccess
    private void moveToChangelist(Predicate<DocumentTracker.Block> condition, LocalChangeList changelist) {
        myChangeListManager.executeUnderReadActionDataLock(() -> {
            if (myChangeListManager.getChangeList(changelist.getId()) == null) {
                return;
            }
            ChangeListMarker newMarker = new ChangeListMarker(changelist);

            myDocumentTracker.writeLock(() -> {
                moveMarkers(condition, newMarker);
                updateAffectedChangeLists();
            });
        });
    }


    @Override
    public ExclusionState getExcludedFromCommitState(String changelistId) {
        ChangeListMarker marker = new ChangeListMarker(changelistId);
        boolean[] state = new boolean[2]; // hasIncluded, hasExcluded
        myDocumentTracker.readLock(() -> {
            for (DocumentTracker.Block block : getBlocks()) {
                if (getMarker(block).equals(marker)) {
                    RangeExclusionState exclusionState = getExcludedFromCommit(block);
                    if (exclusionState.hasIncluded()) {
                        state[0] = true;
                    }
                    if (exclusionState.hasExcluded()) {
                        state[1] = true;
                    }
                }
            }
            return null;
        });
        boolean hasIncluded = state[0];
        boolean hasExcluded = state[1];

        if (!hasExcluded && !hasIncluded) {
            return ExclusionState.NO_CHANGES;
        }
        if (hasExcluded && hasIncluded) {
            return ExclusionState.PARTIALLY;
        }
        if (hasExcluded) {
            return ExclusionState.ALL_EXCLUDED;
        }
        return ExclusionState.ALL_INCLUDED; // no changes - all included
    }

    @Override
    @RequiredUIAccess
    public void setExcludedFromCommit(boolean isExcluded) {
        setExcludedFromCommit(block -> true, isExcluded);

        if (!isOperational()) {
            for (String changelistId : myAffectedChangeLists) {
                myInitialExcludeState.put(new ChangeListMarker(changelistId), isExcluded);
            }
        }
    }

    @Override
    public void setExcludedFromCommit(String changelistId, boolean isExcluded) {
        ChangeListMarker marker = new ChangeListMarker(changelistId);
        setExcludedFromCommit(block -> getMarker(block).equals(marker), isExcluded);

        if (!isOperational()) {
            myInitialExcludeState.put(marker, isExcluded);
        }
    }

    @Override
    public void setExcludedFromCommit(VcsRange range, boolean isExcluded) {
        DocumentTracker.Block newRange = blockOperations.findBlock(range);
        setExcludedFromCommit(block -> block == newRange, isExcluded);
    }

    @Override
    public void setExcludedFromCommit(BitSet lines, boolean isExcluded) {
        setExcludedFromCommit(block -> LineStatusTrackerBlockOperations.isSelectedByLine(block, lines), isExcluded);
    }

    private void setExcludedFromCommit(Predicate<DocumentTracker.Block> condition, boolean isExcluded) {
        myDocumentTracker.writeLock(() -> {
            for (DocumentTracker.Block block : getBlocks()) {
                if (condition.test(block)) {
                    setExcludedFromCommit(block, isExcluded ? RangeExclusionState.Excluded.INSTANCE : RangeExclusionState.Included.INSTANCE);
                }
            }
        });
        fireExcludedFromCommitChanged();
    }

    @Override
    public void setPartiallyExcludedFromCommit(BitSet lines, Side side, boolean isExcluded) {
        myDocumentTracker.writeLock(() -> {
            for (DocumentTracker.Block block : getBlocks()) {
                setPartiallyExcludedFromCommit(block, lines, side, isExcluded);
            }
        });
        fireExcludedFromCommitChanged();
    }

    private void setPartiallyExcludedFromCommit(DocumentTracker.Block block, BitSet lines, Side side, boolean isExcluded) {
        int blockStart = side.select(block.getVcsStart(), block.getStart());
        int blockEnd = side.select(block.getVcsEnd(), block.getEnd());
        if (!DiffImplUtil.isSelectedByLine(lines, blockStart, blockEnd)) {
            return;
        }

        int linesStart = lines.nextSetBit(0);
        int linesEnd = lines.length();
        if (blockEnd <= linesStart || blockStart >= linesEnd) {
            return;
        }

        int deletionsCount = block.getVcsEnd() - block.getVcsStart();
        int additionsCount = block.getEnd() - block.getStart();
        BitSet includedAdditions = new BitSet();
        BitSet includedDeletions = new BitSet();

        BitSet updatedSet = side.selectNotNull(includedDeletions, includedAdditions);

        RangeExclusionState previousState = getExcludedFromCommit(block);
        if (previousState instanceof RangeExclusionState.Partial partial) {
            partial.validate(deletionsCount, additionsCount);
            partial.copyIncludedInto(includedDeletions, includedAdditions);
        }
        if (previousState == RangeExclusionState.Included.INSTANCE && isExcluded) {
            updatedSet.set(0, side.select(deletionsCount, additionsCount));
        }

        iterateIncludedRangesBetween(lines, blockStart, blockEnd, (start, end) ->
            updatedSet.set(start - blockStart, end - blockStart, !isExcluded));

        setExcludedFromCommit(block, new RangeExclusionState.Partial(deletionsCount, additionsCount,
            includedDeletions, includedAdditions));
    }

    @FunctionalInterface
    private interface RangeConsumer {
        void consume(int start, int end);
    }

    private static void iterateIncludedRangesBetween(BitSet set, int start, int end, RangeConsumer consumer) {
        int index = start;
        while (true) {
            int nextStart = set.nextSetBit(index);
            if (nextStart == -1 || nextStart >= end) {
                break;
            }
            int nextEnd = Math.min(set.nextClearBit(nextStart), end);
            consumer.consume(nextStart, nextEnd);

            index = nextEnd;
            if (nextEnd == end) {
                break;
            }
        }
    }

    private void fireExcludedFromCommitChanged() {
        myEventDispatcher.getMulticaster().onExcludedFromCommitChange(this);
    }

    @RequiredUIAccess
    void resetExcludedFromCommitMarkers() {
        setExcludedFromCommit(false);
        dropExistingUndoActions();
    }

    FullState storeTrackerState() {
        return myDocumentTracker.readLock(() -> {
            CharSequence vcsContent = myDocumentTracker.getContent(Side.LEFT);
            CharSequence currentContent = myDocumentTracker.getContent(Side.RIGHT);

            List<RangeState> rangeStates = collectRangeStates();

            return new FullState(getVirtualFile(), rangeStates, vcsContent.toString(), currentContent.toString());
        });
    }

    @RequiredUIAccess
    boolean restoreState(State state) {
        if (state instanceof FullState fullState) {
            return restoreFullState(fullState);
        }
        else {
            return restoreState(state.ranges());
        }
    }

    List<RangeState> collectRangeStates() {
        return myDocumentTracker.readLock(() -> {
            List<RangeState> result = new ArrayList<>();
            for (DocumentTracker.Block block : getBlocks()) {
                result.add(new RangeState(block.getRange(), getMarker(block).changelistId(), getExcludedFromCommit(block)));
            }
            return result;
        });
    }

    private boolean restoreFullState(FullState state) {
        boolean[] success = {false};
        myDocumentTracker.doFrozen(() -> {
            // ensure that changelist can't disappear in the middle of operation
            myChangeListManager.executeUnderReadActionDataLock(() -> {
                myDocumentTracker.writeLock(() -> {
                    success[0] = myDocumentTracker.setFrozenState(state.vcsContent(), state.currentContent(), toRanges(state.ranges()));
                    if (success[0]) {
                        restoreChangelistsState(state.ranges());
                    }
                });
            });

            if (success[0]) {
                updateDocument(Side.LEFT, vcsDocument -> vcsDocument.setText(state.vcsContent()));
            }
        });
        return success[0];
    }

    @RequiredUIAccess
    private boolean restoreState(List<RangeState> states) {
        boolean[] success = {false};
        myDocumentTracker.doFrozen(() -> {
            // ensure that changelist can't disappear in the middle of operation
            myChangeListManager.executeUnderReadActionDataLock(() -> {
                myDocumentTracker.writeLock(() -> {
                    success[0] = myDocumentTracker.setFrozenState(toRanges(states));
                    if (success[0]) {
                        restoreChangelistsState(states);
                    }
                });
            });
        });
        return success[0];
    }

    private static List<Range> toRanges(List<RangeState> states) {
        List<Range> result = new ArrayList<>(states.size());
        for (RangeState state : states) {
            result.add(state.range());
        }
        return result;
    }

    private void restoreChangelistsState(List<RangeState> states) {
        Map<String, ChangeListMarker> idToMarker = new HashMap<>();
        for (LocalChangeList changeList : myChangeListManager.getChangeLists()) {
            idToMarker.put(changeList.getId(), new ChangeListMarker(changeList.getId()));
        }

        List<DocumentTracker.Block> blocks = getBlocks();
        assert blocks.size() == states.size();
        for (int i = 0; i < blocks.size(); i++) {
            DocumentTracker.Block block = blocks.get(i);
            ChangeListMarker marker = idToMarker.get(states.get(i).changelistId());
            setMarker(block, marker != null ? marker : myDefaultMarker);
            RangeExclusionState excludedFromCommit = states.get(i).excludedFromCommit();
            if (excludedFromCommit != null) {
                setExcludedFromCommit(block, excludedFromCommit);
            }
        }

        updateAffectedChangeLists();
        updateHighlighters();
    }


    private static class MyUndoableAction extends BasicUndoableAction {
        private final WeakReference<Project> myProjectRef;
        private @Nullable List<RangeState> myStates;
        private final boolean myUndo;

        MyUndoableAction(Project project, Document document, List<RangeState> states, boolean undo) {
            super(document);
            myProjectRef = new WeakReference<>(project);
            myStates = states;
            myUndo = undo;
        }

        void drop() {
            myStates = null;
        }

        @Override
        public void undo() {
            if (myUndo) {
                restore();
            }
        }

        @Override
        public void redo() {
            if (!myUndo) {
                restore();
            }
        }

        private void restore() {
            DocumentReference[] affectedDocuments = getAffectedDocuments();
            Document document = affectedDocuments != null && affectedDocuments.length == 1 ? affectedDocuments[0].getDocument() : null;
            Project project = myProjectRef.get();
            List<RangeState> rangeStates = myStates;
            if (document != null && project != null && rangeStates != null) {
                if (LineStatusTrackerManagerI.getInstance(project).getLineStatusTracker(document) instanceof ChangelistsLocalLineStatusTracker tracker) {
                    tracker.restoreState(rangeStates);
                }
            }
        }
    }


    @Override
    public void addListener(PartialLocalLineStatusTracker.Listener listener, Disposable disposable) {
        myEventDispatcher.addListener(listener, disposable);
    }

    @Override
    public void addListener(LineStatusTrackerListener listener, Disposable disposable) {
        addListener(listener);
        Disposer.register(disposable, () -> removeListener(listener));
    }

    static final class FullState extends State {
        private final String myVcsContent;
        private final String myCurrentContent;

        FullState(VirtualFile virtualFile, List<RangeState> ranges, String vcsContent, String currentContent) {
            super(virtualFile, ranges);
            myVcsContent = vcsContent;
            myCurrentContent = currentContent;
        }

        String vcsContent() {
            return myVcsContent;
        }

        String currentContent() {
            return myCurrentContent;
        }
    }

    static class State {
        private final VirtualFile myVirtualFile;
        private final List<RangeState> myRanges;

        State(VirtualFile virtualFile, List<RangeState> ranges) {
            myVirtualFile = virtualFile;
            myRanges = ranges;
        }

        VirtualFile virtualFile() {
            return myVirtualFile;
        }

        List<RangeState> ranges() {
            return myRanges;
        }
    }

    /**
     * @param excludedFromCommit should not be persisted
     */
    record RangeState(Range range, String changelistId, @Nullable RangeExclusionState excludedFromCommit) {
        RangeState(Range range, String changelistId) {
            this(range, changelistId, null);
        }
    }

    protected record ChangeListMarker(String changelistId) {
        ChangeListMarker(LocalChangeList changelist) {
            this(changelist.getId());
        }
    }

    protected static class ChangeListBlockData implements LocalBlockData {
        private @Nullable List<VcsRange.InnerRange> myInnerRanges;
        @Nullable ChangeListMarker marker;
        RangeExclusionState excludedFromCommit = RangeExclusionState.Excluded.INSTANCE;

        @Override
        public @Nullable List<VcsRange.InnerRange> getInnerRanges() {
            return myInnerRanges;
        }

        @Override
        public void setInnerRanges(@Nullable List<VcsRange.InnerRange> innerRanges) {
            myInnerRanges = innerRanges;
        }
    }

    @Override
    protected ChangeListBlockData getOurData(DocumentTracker.Block block) {
        if (block.getData() == null) {
            block.setData(new ChangeListBlockData());
        }
        return (ChangeListBlockData) block.getData();
    }

    private ChangeListMarker getMarker(DocumentTracker.Block block) {
        ChangeListBlockData data = getOurData(block);
        ChangeListMarker marker = data.marker;
        if (marker == null) {
            // This field should be initialized by PartialDocumentTrackerHandler, and should not be accessed from outside in this time frame.
            // This error might indicate some internal inconsistency in DocumentTracker.
            // Initialize field with some value to prevent bigger problems later.
            LOG.error("Line range changelist was not set yet", new Throwable());
            data.marker = myDefaultMarker;
            return myDefaultMarker;
        }
        return marker;
    }

    private void setMarker(DocumentTracker.Block block, ChangeListMarker value) {
        getOurData(block).marker = value;
    }

    private RangeExclusionState getExcludedFromCommit(DocumentTracker.Block block) {
        return getOurData(block).excludedFromCommit;
    }

    private void setExcludedFromCommit(DocumentTracker.Block block, RangeExclusionState value) {
        getOurData(block).excludedFromCommit = value;
    }

    public static ChangelistsLocalLineStatusTracker createTracker(Project project, Document document, VirtualFile virtualFile) {
        return new ChangelistsLocalLineStatusTracker(project, document, virtualFile);
    }
}
