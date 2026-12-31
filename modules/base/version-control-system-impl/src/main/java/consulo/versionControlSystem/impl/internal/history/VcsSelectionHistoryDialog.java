/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.versionControlSystem.impl.internal.history;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.HelpManager;
import consulo.application.internal.BackgroundTaskUtil;
import consulo.application.progress.ProgressManager;
import consulo.application.util.DebouncedUpdates;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.diff.Block;
import consulo.diff.DiffContentFactory;
import consulo.diff.DiffManager;
import consulo.diff.DiffRequestPanel;
import consulo.diff.content.DiffContent;
import consulo.diff.request.LoadingDiffRequest;
import consulo.diff.request.MessageDiffRequest;
import consulo.diff.request.NoDiffRequest;
import consulo.diff.request.SimpleDiffRequest;
import consulo.diff.util.IntPair;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Table;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.event.details.InputDetails;
import consulo.ui.ex.action.*;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.PlaceholderLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.versionControlSystem.*;
import consulo.versionControlSystem.action.VcsActions;
import consulo.versionControlSystem.history.*;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.util.VcsUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static consulo.util.lang.ObjectUtil.notNull;

/**
 * How the selected lines of a file were changed, shown in a window of its own.
 */
public class VcsSelectionHistoryDialog extends DialogDescriptor implements UiDataProvider {
    private static final VcsRevisionNumber LOCAL_REVISION_NUMBER = new VcsRevisionNumber() {
        @Override
        public String asString() {
            return "Local Changes";
        }

        @Override
        public int compareTo(VcsRevisionNumber vcsRevisionNumber) {
            return 0;
        }

        @Override
        public String toString() {
            return asString();
        }
    };

    private static final String DIFF_SPLITTER_PROPORTION_KEY = "file.history.selection.diff.splitter.proportion";
    private static final String COMMENTS_SPLITTER_PROPORTION_KEY = "file.history.selection.comments.splitter.proportion";
    private static final String DETAILS_SPLITTER_PROPORTION_KEY = "file.history.selection.details.splitter.proportion";

    private static final WidthAndHeight DEFAULT_SIZE = WidthAndHeight.ofFont(60, 42);
    private static final int UPDATE_DELAY = 300;

    private static final Block EMPTY_BLOCK = new Block("", 0, 0);

    private final Project myProject;
    private final VirtualFile myFile;
    private final AbstractVcs myActiveVcs;
    private final String myHelpId;
    private final VcsDependentHistoryComponents myComponents;
    private final List<VcsFileRevision> myRevisions = new ArrayList<>();
    private final CurrentRevision myLocalRevision;
    private final BlockLoader myBlockLoader;

    private final MutableFlatDataModel<VcsFileRevision> myListModel = FlatDataModel.of(List.of());
    private @Nullable Ui myUi;

    /**
     * What is alive while the window is shown.
     */
    private record Ui(
        Table<VcsFileRevision> table,
        CheckBox changesOnly,
        Label status,
        DetailsPanel comments,
        DiffRequestPanel diffPanel,
        Component root
    ) {
    }

    /**
     * What the user has chosen, the list may not have it yet while the revisions are loading.
     */
    private List<VcsFileRevision> myChosenRevisions;
    /**
     * The event about a selection made here may come later, it is not a choice of the user.
     */
    private @Nullable List<VcsFileRevision> mySelectedByCode;
    private boolean myIsDuringUpdate = false;

    @RequiredUIAccess
    public VcsSelectionHistoryDialog(
        Project project,
        VirtualFile file,
        Document document,
        VcsHistoryProvider vcsHistoryProvider,
        VcsHistorySession session,
        AbstractVcs vcs,
        int selectionStart,
        int selectionEnd,
        LocalizeValue title
    ) {
        super(title);
        myProject = project;
        myFile = file;
        myActiveVcs = vcs;
        myHelpId = notNull(vcsHistoryProvider.getHelpId(), "reference.dialogs.vcs.selection.history");
        myComponents = vcsHistoryProvider.getUICustomization(session);

        myLocalRevision = new CurrentRevision(file, LOCAL_REVISION_NUMBER);
        myRevisions.add(myLocalRevision);
        myRevisions.addAll(session.getRevisionList());
        myChosenRevisions = List.of(myLocalRevision);

        myBlockLoader = new BlockLoader(myRevisions, myFile, document, selectionStart, selectionEnd);
    }

    @RequiredUIAccess
    public void show() {
        Application.get().getInstance(DialogService.class).build(myProject, this).showAsync();
    }

    @Override
    @RequiredUIAccess
    public Component createCenterComponent(Disposable uiDisposable) {
        Table<VcsFileRevision> table = Table.create(myListModel);
        table.setAllowMultipleSelect(true);
        FileHistoryColumns<VcsFileRevision> columns =
            new FileHistoryColumns<>(table::addColumn, revision -> revision, revision -> false, false);
        columns.addRevision((o1, o2) -> 0);
        columns.addDate();
        columns.addAuthor();
        columns.addAdditional(myComponents.getColumns());
        columns.addMessage();
        table.addSelectListener(event -> onSelectionChanged());

        VcsConfiguration configuration = VcsConfiguration.getInstance(myProject);
        CheckBox changesOnly =
            CheckBox.create(VcsLocalize.checkboxShowChangedRevisionsOnly(), configuration.SHOW_ONLY_CHANGED_IN_SELECTION_DIFF);
        changesOnly.addValueListener(event -> {
            configuration.SHOW_ONLY_CHANGED_IN_SELECTION_DIFF = changesOnly.getValue();
            updateRevisionsList();
        });

        Label status = Label.create();
        DetailsPanel comments = new DetailsPanel(myProject);
        DiffRequestPanel diffPanel = DiffManager.getInstance().createRequestPanel(myProject, uiDisposable, null);

        PlaceholderLayout tableLayout = PlaceholderLayout.create();
        tableLayout.setPlaceholder(DockLayout.create().center(Label.create(VcsLocalize.historyEmpty())));
        tableLayout.setContent(ScrollableLayout.create(table));
        tableLayout.setPlaceholderVisibility(() -> myRevisions.isEmpty());

        DockLayout tablePanel = DockLayout.create();
        tablePanel.top(DockLayout.create().left(changesOnly).right(status));
        tablePanel.center(tableLayout);

        TwoComponentSplitLayout commentsSplitter =
            VcsSplitters.create(SplitLayoutPosition.HORIZONTAL, DETAILS_SPLITTER_PROPORTION_KEY, 0.5f);
        commentsSplitter.setFirstComponent(comments.getComponent());
        commentsSplitter.setSecondComponent(myComponents.getDetailsComponent());

        TwoComponentSplitLayout bottomSplitter =
            VcsSplitters.create(SplitLayoutPosition.VERTICAL, COMMENTS_SPLITTER_PROPORTION_KEY, 0.8f);
        bottomSplitter.setFirstComponent(tablePanel);
        bottomSplitter.setSecondComponent(commentsSplitter);

        TwoComponentSplitLayout root = VcsSplitters.create(SplitLayoutPosition.VERTICAL, DIFF_SPLITTER_PROPORTION_KEY, 0.5f);
        root.setFirstComponent(diffPanel.getComponent());
        root.setSecondComponent(bottomSplitter);
        root.putUserData(UiDataProvider.KEY, this);

        installActions(table, root, uiDisposable);

        myUi = new Ui(table, changesOnly, status, comments, diffPanel, root);
        Disposer.register(uiDisposable, () -> myUi = null);

        updateRevisionsList();

        DebouncedUpdates<Object> updates = new DebouncedUpdates<>(
            uiDisposable,
            "VcsSelectionHistoryDialog",
            UPDATE_DELAY,
            false,
            ignored -> myProject.getUIAccess().give(() -> {
                updateStatus();
                updateRevisionsList();
            })
        );
        myBlockLoader.start(uiDisposable, () -> updates.queue(this));
        return root;
    }

    @RequiredUIAccess
    private void installActions(Table<VcsFileRevision> table, Component root, Disposable uiDisposable) {
        ActionManager actionManager = ActionManager.getInstance();
        ActionGroup.Builder popupActions = ActionGroup.newImmutableBuilder();
        popupActions.add(new MyDiffAction());
        popupActions.add(new MyDiffLocalAction());
        popupActions.add(actionManager.getAction(VcsActions.ACTION_SHOW_ALL_AFFECTED));
        popupActions.add(actionManager.getAction(VcsActions.ACTION_COPY_REVISION_NUMBER));

        ActionGroup group = popupActions.build();
        for (AnAction action : group.getChildren(null)) {
            action.registerCustomShortcutSet(root, uiDisposable);
        }
        table.addContextMenuListener(event -> showContextMenu(event, group, root));
    }

    @RequiredUIAccess
    private static void showContextMenu(ContextMenuEvent event, ActionGroup group, Component root) {
        ActionPopupMenu menu = ActionManager.getInstance().createActionPopupMenu(ActionPlaces.UPDATE_POPUP, group);
        menu.setTargetComponent(root);
        InputDetails details = event.getInputDetails();
        menu.show(event.getComponent(), details.getX(), details.getY());
    }

    @Override
    public AnAction[] createActions(boolean inverseOrder) {
        return AnAction.EMPTY_ARRAY;
    }

    @Override
    public boolean isModal() {
        return false;
    }

    @Override
    public boolean hasDefaultContentBorder() {
        return false;
    }

    @Override
    public String getDimensionServiceKey() {
        return "VCS.FileHistoryDialog";
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return DEFAULT_SIZE;
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        Ui ui = myUi;
        return ui == null ? null : ui.table();
    }

    private static LocalizeValue cannotLoadMessage(@Nullable VcsException e) {
        return e == null
            ? VcsLocalize.selectionHistoryCannotLoadRevision()
            : VcsLocalize.selectionHistoryCannotLoadRevisionReason(e.getMessage());
    }

    @RequiredUIAccess
    private void onSelectionChanged() {
        Ui ui = myUi;
        if (ui == null || myIsDuringUpdate) {
            return;
        }
        List<VcsFileRevision> selection = ui.table().getSelectedItems();
        if (selection.equals(mySelectedByCode)) {
            return;
        }
        mySelectedByCode = null;
        if (!selection.isEmpty()) {
            myChosenRevisions = List.copyOf(selection);
        }
        updateSelected(ui, selection);
    }

    @RequiredUIAccess
    private void updateSelected(Ui ui, List<VcsFileRevision> selection) {
        ui.comments().update(selection.size() == 1 ? selection : List.of());
        if (myComponents.getRevisionListener() != null && selection.size() == 1) {
            myComponents.getRevisionListener().accept(selection.get(0));
        }
        updateDiff();
    }

    @RequiredUIAccess
    private void updateRevisionsList() {
        Ui ui = myUi;
        if (ui == null || myIsDuringUpdate) {
            return;
        }
        List<VcsFileRevision> newItems = ui.changesOnly().getValue() ? filteredRevisions() : myRevisions;
        List<VcsFileRevision> shown = new ArrayList<>(myListModel.getSize());
        myListModel.forEach(shown::add);
        if (!shown.equals(newItems)) {
            List<VcsFileRevision> selection = myChosenRevisions.stream().filter(newItems::contains).toList();
            if (selection.isEmpty()) {
                selection = List.of(getNearestVisibleRevision(newItems, myChosenRevisions.get(0)));
            }
            mySelectedByCode = selection;
            myIsDuringUpdate = true;
            try {
                myListModel.replaceAll(newItems);
                ui.table().selectItems(selection);
            }
            finally {
                myIsDuringUpdate = false;
            }
            updateSelected(ui, selection);
        }
        else {
            updateDiff();
        }
    }

    @RequiredUIAccess
    private void updateStatus() {
        Ui ui = myUi;
        if (ui == null) {
            return;
        }
        BlockData data = myBlockLoader.getLoadedData();
        if (data.isLoading()) {
            VcsFileRevision revision = data.getCurrentLoadingRevision();
            ui.status().setText(
                revision == null
                    ? VcsLocalize.selectionHistoryLoading()
                    : VcsLocalize.selectionHistoryLoadingRevision(FileHistoryColumns.getRevisionText(revision))
            );
        }
        else {
            ui.status().setText(data.getException() == null ? LocalizeValue.empty() : cannotLoadMessage(data.getException()));
        }
    }

    private List<VcsFileRevision> getSelection() {
        Ui ui = myUi;
        return ui == null ? List.of() : ui.table().getSelectedItems();
    }

    private IntPair getSelectedRevisionsRange() {
        List<VcsFileRevision> selection = getSelection();
        if (selection.isEmpty()) {
            return new IntPair(0, 0);
        }
        int startIndex = Integer.MAX_VALUE;
        int endIndex = -1;
        for (VcsFileRevision revision : selection) {
            int index = myRevisions.indexOf(revision);
            startIndex = Math.min(startIndex, index);
            endIndex = Math.max(endIndex, index);
        }
        return new IntPair(startIndex, endIndex + 1);
    }

    private VcsFileRevision getNearestVisibleRevision(List<VcsFileRevision> visible, VcsFileRevision anchor) {
        for (int i = myRevisions.indexOf(anchor) - 1; i > 0; i--) {
            if (visible.contains(myRevisions.get(i))) {
                return myRevisions.get(i);
            }
        }
        return visible.get(0);
    }

    private List<VcsFileRevision> filteredRevisions() {
        ArrayList<VcsFileRevision> result = new ArrayList<>();
        BlockData data = myBlockLoader.getLoadedData();

        int firstRevision;
        boolean foundInitialRevision = false;
        for (firstRevision = myRevisions.size() - 1; firstRevision > 0; firstRevision--) {
            Block block = data.getBlock(firstRevision);
            if (block == EMPTY_BLOCK) {
                foundInitialRevision = true;
            }
            if (block != null && block != EMPTY_BLOCK) {
                break;
            }
        }
        if (!foundInitialRevision && data.isLoading()) {
            firstRevision = myRevisions.size() - 1;
        }

        result.add(myRevisions.get(firstRevision));

        for (int i = firstRevision - 1; i >= 0; i--) {
            Block block1 = data.getBlock(i + 1);
            Block block2 = data.getBlock(i);
            if (block1 == null || block2 == null) {
                continue;
            }
            if (block1.getLines().equals(block2.getLines())) {
                continue;
            }
            result.add(myRevisions.get(i));
        }

        Collections.reverse(result);
        return result;
    }

    @RequiredUIAccess
    private void updateDiff() {
        Ui ui = myUi;
        if (ui == null || myIsDuringUpdate) {
            return;
        }

        DiffRequestPanel diffPanel = ui.diffPanel();
        int count = myRevisions.size();
        IntPair range = getSelectedRevisionsRange();
        int revIndex1 = range.val2();
        int revIndex2 = range.val1();

        if (getSelection().isEmpty() || revIndex1 == count && revIndex2 == count) {
            diffPanel.setRequest(NoDiffRequest.INSTANCE);
            return;
        }

        BlockData blockData = myBlockLoader.getLoadedData();
        DiffContent content1 = createDiffContent(revIndex1, blockData);
        DiffContent content2 = createDiffContent(revIndex2, blockData);
        String title1 = createDiffContentTitle(revIndex1);
        String title2 = createDiffContentTitle(revIndex2);
        if (content1 != null && content2 != null) {
            diffPanel.setRequest(new SimpleDiffRequest(null, content1, content2, title1, title2), new IntPair(revIndex1, revIndex2));
            return;
        }

        if (blockData.isLoading()) {
            diffPanel.setRequest(new LoadingDiffRequest());
        }
        else {
            diffPanel.setRequest(new MessageDiffRequest(cannotLoadMessage(blockData.getException()).get()));
        }
    }

    private @Nullable String createDiffContentTitle(int index) {
        if (index >= myRevisions.size()) {
            return null;
        }
        return VcsLocalize.diffContentTitleRevisionNumber(myRevisions.get(index).getRevisionNumber()).get();
    }

    private @Nullable DiffContent createDiffContent(int index, BlockData data) {
        if (index >= myRevisions.size()) {
            return DiffContentFactory.getInstance().createEmpty();
        }
        Block block = data.getBlock(index);
        if (block == null) {
            return null;
        }
        if (block == EMPTY_BLOCK) {
            return DiffContentFactory.getInstance().createEmpty();
        }
        return DiffContentFactory.getInstance().create(block.getBlockContent(), myFile.getFileType());
    }

    @Override
    public void uiDataSnapshot(DataSink sink) {
        List<VcsFileRevision> selection = getSelection();
        VcsFileRevision first = selection.isEmpty() ? null : selection.get(0);

        sink.set(Project.KEY, myProject);
        sink.set(VcsDataKeys.VCS_VIRTUAL_FILE, myFile);
        sink.set(VcsDataKeys.VCS_FILE_REVISION, first == myLocalRevision ? null : first);
        sink.set(
            VcsDataKeys.VCS_FILE_REVISIONS,
            selection.stream().filter(revision -> revision != myLocalRevision).toArray(VcsFileRevision[]::new)
        );
        sink.set(VcsDataKeys.VCS, myActiveVcs.getKeyInstanceMethod());
        sink.set(HelpManager.HELP_ID, myHelpId);
    }

    private class MyDiffAction extends FileHistoryAction {
        private MyDiffAction() {
            super(VcsLocalize.actionNameCompare(), VcsLocalize.actionDescriptionCompare(), PlatformIconGroup.actionsDiff());
            setShortcutSet(CommonShortcuts.getDiff());
        }

        @Override
        @RequiredReadAction
        protected boolean isEnabled(AnActionEvent e) {
            VcsFileRevision[] revisions = e.getData(VcsDataKeys.VCS_FILE_REVISIONS);
            // the local revision is not among them
            return revisions != null && revisions.length > 0;
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            IntPair range = getSelectedRevisionsRange();
            if (range.val1() == range.val2()) {
                return;
            }
            VcsFileRevision beforeRevision = range.val2() < myRevisions.size() ? myRevisions.get(range.val2()) : VcsFileRevision.NULL;
            VcsFileRevision afterRevision = myRevisions.get(range.val1());

            FilePath filePath = VcsUtil.getFilePath(myFile);

            if (range.val2() - range.val1() > 1) {
                getDiffHandler().showDiffForTwo(myProject, filePath, beforeRevision, afterRevision);
            }
            else {
                getDiffHandler().showDiffForOne(e, myProject, filePath, beforeRevision, afterRevision);
            }
        }
    }

    private class MyDiffLocalAction extends FileHistoryAction {
        private MyDiffLocalAction() {
            super(
                VcsLocalize.showDiffWithLocalActionText(),
                VcsLocalize.showDiffWithLocalActionDescription(),
                PlatformIconGroup.actionsDiffwithcurrent()
            );
            setShortcutSet(ActionManager.getInstance().getAction("Vcs.ShowDiffWithLocal").getShortcutSet());
        }

        @Override
        @RequiredReadAction
        protected boolean isEnabled(AnActionEvent e) {
            VcsFileRevision[] revisions = e.getData(VcsDataKeys.VCS_FILE_REVISIONS);
            return revisions != null && revisions.length == 1 && e.hasData(VcsDataKeys.VCS_FILE_REVISION);
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            VcsFileRevision revision = e.getData(VcsDataKeys.VCS_FILE_REVISION);
            if (revision != null) {
                getDiffHandler().showDiffForTwo(myProject, VcsUtil.getFilePath(myFile), revision, myLocalRevision);
            }
        }
    }

    private DiffFromHistoryHandler getDiffHandler() {
        VcsHistoryProvider historyProvider = myActiveVcs.getVcsHistoryProvider();
        DiffFromHistoryHandler handler = historyProvider != null ? historyProvider.getHistoryDiffHandler() : null;
        return handler != null ? handler : new StandardDiffFromHistoryHandler();
    }

    private static class BlockLoader {
        private final Object LOCK = new Object();

        private final List<VcsFileRevision> myRevisions;
        private final Charset myCharset;

        private final List<Block> myBlocks = new ArrayList<>();
        private @Nullable VcsException myException;
        private boolean myIsLoading = true;
        private VcsFileRevision myCurrentLoadingRevision;

        public BlockLoader(
            List<VcsFileRevision> revisions,
            VirtualFile file,
            Document document,
            int selectionStart,
            int selectionEnd
        ) {
            myRevisions = revisions;
            myCharset = file.getCharset();

            String[] lastContent = Block.tokenize(document.getText());
            myBlocks.add(new Block(lastContent, selectionStart, selectionEnd + 1));
        }

        public BlockData getLoadedData() {
            synchronized (LOCK) {
                return new BlockData(myIsLoading, new ArrayList<>(myBlocks), myException, myCurrentLoadingRevision);
            }
        }

        public void start(Disposable disposable, Runnable notifyUpdate) {
            BackgroundTaskUtil.executeOnPooledThread(disposable, () -> {
                try {
                    // first block is loaded in constructor
                    for (int index = 1; index < myRevisions.size(); index++) {
                        ProgressManager.checkCanceled();

                        Block block = myBlocks.get(index - 1);
                        VcsFileRevision revision = myRevisions.get(index);

                        synchronized (LOCK) {
                            myCurrentLoadingRevision = revision;
                        }
                        notifyUpdate.run();

                        Block previousBlock = createBlock(block, revision);

                        synchronized (LOCK) {
                            myBlocks.add(previousBlock);
                        }
                        notifyUpdate.run();
                    }
                }
                catch (VcsException e) {
                    synchronized (LOCK) {
                        myException = e;
                    }
                }
                finally {
                    synchronized (LOCK) {
                        myIsLoading = false;
                        myCurrentLoadingRevision = null;
                    }
                    notifyUpdate.run();
                }
            });
        }

        private Block createBlock(Block block, VcsFileRevision revision) throws VcsException {
            if (block == EMPTY_BLOCK) {
                return EMPTY_BLOCK;
            }

            String revisionContent = loadContents(revision);

            Block newBlock = block.createPreviousBlock(revisionContent);
            return newBlock.getStart() != newBlock.getEnd() ? newBlock : EMPTY_BLOCK;
        }

        private String loadContents(VcsFileRevision revision) throws VcsException {
            try {
                byte[] bytes = revision.loadContent();
                return new String(bytes, myCharset);
            }
            catch (IOException e) {
                throw new VcsException(e);
            }
        }
    }

    private static class BlockData {
        private final boolean myIsLoading;
        private final List<Block> myBlocks;
        private final @Nullable VcsException myException;
        private final @Nullable VcsFileRevision myCurrentLoadingRevision;

        public BlockData(
            boolean isLoading,
            List<Block> blocks,
            @Nullable VcsException exception,
            @Nullable VcsFileRevision currentLoadingRevision
        ) {
            myIsLoading = isLoading;
            myBlocks = blocks;
            myException = exception;
            myCurrentLoadingRevision = currentLoadingRevision;
        }

        public boolean isLoading() {
            return myIsLoading;
        }

        public @Nullable VcsException getException() {
            return myException;
        }

        public @Nullable VcsFileRevision getCurrentLoadingRevision() {
            return myCurrentLoadingRevision;
        }

        public @Nullable Block getBlock(int index) {
            if (myBlocks.size() <= index) {
                return null;
            }
            return myBlocks.get(index);
        }
    }
}
