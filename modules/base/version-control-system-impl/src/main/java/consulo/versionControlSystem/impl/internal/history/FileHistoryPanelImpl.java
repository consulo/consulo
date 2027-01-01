/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
import consulo.application.HelpManager;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.application.dumb.DumbAware;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.progress.Task;
import consulo.application.util.DateFormatUtil;
import consulo.codeEditor.Editor;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.document.FileDocumentManager;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.TextEditor;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.navigation.Navigatable;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Table;
import consulo.ui.Tree;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.TreeTable;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.event.details.InputDetails;
import consulo.ui.ex.CopyProvider;
import consulo.ui.ex.action.*;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.PlaceholderLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import consulo.util.lang.TreeItem;
import consulo.versionControlSystem.*;
import consulo.versionControlSystem.change.*;
import consulo.versionControlSystem.history.*;
import consulo.versionControlSystem.impl.internal.AbstractVcsHelperImpl;
import consulo.versionControlSystem.impl.internal.annotate.AnnotateRevisionActionBase;
import consulo.versionControlSystem.impl.internal.change.action.CreatePatchFromChangesAction;
import consulo.versionControlSystem.internal.FileHistoryRefresherI;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.versionBrowser.CommittedChangeList;
import consulo.versionControlSystem.virtualFileSystem.VcsFileSystem;
import consulo.versionControlSystem.virtualFileSystem.VcsVirtualFile;
import consulo.versionControlSystem.virtualFileSystem.VcsVirtualFolder;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * @author lesya
 */
public class FileHistoryPanelImpl implements Disposable, UiDataProvider, CopyProvider {
    private static final Logger LOG = Logger.getInstance(FileHistoryPanelImpl.class);
    private static final String VCS_HISTORY_ACTIONS_GROUP = "VcsHistoryActionsGroup";

    private static final String SPLITTER_KEY = "vcs.history.splitter.proportion";
    private static final String DETAILS_SPLITTER_KEY = "vcs.history.details.splitter.proportion";
    private static final int REFRESH_DELAY_SECONDS = 20;

    private final Project myProject;
    private final AbstractVcs myVcs;
    private final VcsHistoryProvider myProvider;
    private final FileHistoryRefresherI myRefresherI;
    private final DiffFromHistoryHandler myDiffHandler;
    private final FilePath myFilePath;
    private final @Nullable VcsRevisionNumber myStartingRevision;
    private final Map<VcsRevisionNumber, Integer> myRevisionsOrder = new HashMap<>();
    private final Map<VcsFileRevision, VirtualFile> myRevisionToVirtualFile = new HashMap<>();
    private final Comparator<VcsFileRevision> myRevisionsInOrderComparator = (o1, o2) -> {
        // descending
        return Comparing.compare(myRevisionsOrder.get(o2.getRevisionNumber()), myRevisionsOrder.get(o1.getRevisionNumber()));
    };
    private final @Nullable Consumer<VcsFileRevision> myRevisionSelectionListener;
    private final boolean myIsStaticAndEmbedded;

    private final MutableFlatDataModel<VcsFileRevision> myModel = FlatDataModel.lazyOf(List.of());
    private final Table<VcsFileRevision> myTable;
    private final @Nullable TreeTable<TreeItem<VcsFileRevision>> myTreeTable;
    private List<TreeItem<VcsFileRevision>> myRoots = List.of();

    private final Label myEmptyLabel = Label.create(VcsLocalize.historyEmpty());
    private final PlaceholderLayout myViewLayout = PlaceholderLayout.create();
    private final DetailsPanel myDetails;
    private final TwoComponentSplitLayout myDetailsSplitter;
    private final TwoComponentSplitLayout mySplitter;
    private final DockLayout myRootLayout = DockLayout.create();

    private final MyDiffAction myDiffAction = new MyDiffAction();
    private final ActionGroup myPopupGroup;
    private final ActionToolbar myToolbar;
    private final ScheduledFuture<?> myRefreshTimer;

    private volatile VcsHistorySession myHistorySession;
    private volatile boolean myInRefresh;
    private volatile boolean myDisposed;
    private @Nullable VcsFileRevision myBottomRevisionForShowDiff;

    @RequiredUIAccess
    public FileHistoryPanelImpl(
        AbstractVcs vcs,
        FilePath filePath,
        VcsHistorySession session,
        VcsHistoryProvider provider,
        FileHistoryRefresherI refresherI,
        boolean isStaticEmbedded
    ) {
        this(vcs, filePath, null, session, provider, refresherI, isStaticEmbedded);
    }

    @RequiredUIAccess
    public FileHistoryPanelImpl(
        AbstractVcs vcs,
        FilePath filePath,
        @Nullable VcsRevisionNumber startingRevision,
        VcsHistorySession session,
        VcsHistoryProvider provider,
        FileHistoryRefresherI refresherI,
        boolean isStaticEmbedded
    ) {
        myProject = vcs.getProject();
        myIsStaticAndEmbedded = isStaticEmbedded;
        myVcs = vcs;
        myProvider = provider;
        myRefresherI = refresherI;
        myHistorySession = session;
        myFilePath = filePath;
        myStartingRevision = startingRevision;
        // it is created when the loading starts
        myInRefresh = !isStaticEmbedded;

        DiffFromHistoryHandler customDiffHandler = provider.getHistoryDiffHandler();
        myDiffHandler = customDiffHandler == null ? new StandardDiffFromHistoryHandler() : customDiffHandler;

        VcsDependentHistoryComponents components = provider.getUICustomization(session);
        myRevisionSelectionListener = components.getRevisionListener();

        myTable = createTable(components.getColumns());
        myTreeTable = session.getHistoryAsTreeProvider() == null ? null : createTreeTable(components.getColumns());
        myViewLayout.setPlaceholder(DockLayout.create().center(myEmptyLabel));
        // the list is there while it is loading, else it could not take the focus
        myViewLayout.setPlaceholderVisibility(() -> !myInRefresh && myModel.getSize() == 0);

        myDetails = new DetailsPanel(myProject);
        myDetailsSplitter = VcsSplitters.create(SplitLayoutPosition.HORIZONTAL, DETAILS_SPLITTER_KEY, 0.5f);
        myDetailsSplitter.setFirstComponent(myDetails.getComponent());
        myDetailsSplitter.setSecondComponent(components.getDetailsComponent());

        mySplitter = VcsSplitters.create(SplitLayoutPosition.VERTICAL, SPLITTER_KEY, 0.6f);
        mySplitter.setFirstComponent(myViewLayout);
        setupDetails();
        chooseView();

        myPopupGroup = createActions(true);
        ActionGroup toolbarGroup = createActions(false);
        myToolbar = ActionToolbarFactory.getInstance().createActionToolbar(
            ActionPlaces.FILEHISTORY_VIEW_TOOLBAR,
            toolbarGroup,
            isStaticEmbedded ? ActionToolbar.Style.HORIZONTAL : ActionToolbar.Style.VERTICAL
        );
        myToolbar.setTargetUIComponent(mySplitter);
        for (AnAction action : toolbarGroup.getChildren(null)) {
            action.registerCustomShortcutSet(mySplitter, this);
        }

        if (isStaticEmbedded) {
            myRootLayout.top(myToolbar.getUIComponent());
        }
        else {
            myRootLayout.left(myToolbar.getUIComponent());
        }
        myRootLayout.center(mySplitter);
        myRootLayout.putUserData(UiDataProvider.KEY, this);

        setRevisions(session);

        myRefreshTimer = myProject.getApplication()
            .getInstance(ApplicationConcurrency.class)
            .getScheduledExecutorService()
            .scheduleWithFixedDelay(this::refreshIfChanged, REFRESH_DELAY_SECONDS, REFRESH_DELAY_SECONDS, TimeUnit.SECONDS);
    }

    public Component getUIComponent() {
        return myRootLayout;
    }

    /**
     * The list of revisions, as it is shown now.
     */
    public Component getPreferredFocusedComponent() {
        return isTreeShown() ? Objects.requireNonNull(myTreeTable) : myTable;
    }

    // region components

    @RequiredUIAccess
    private Table<VcsFileRevision> createTable(List<VcsHistoryColumn> additionalColumns) {
        Table<VcsFileRevision> table = Table.create(myModel);
        table.setAllowMultipleSelect(true);
        FileHistoryColumns<VcsFileRevision> columns =
            new FileHistoryColumns<>(table::addColumn, revision -> revision, this::isCurrentRevision, true);
        addColumns(columns, true, additionalColumns);
        table.setSpeedSearchConverter(FileHistoryPanelImpl::getSearchText);
        table.addSelectListener(event -> onSelectionChanged());
        table.addDoubleClickListener(event -> showDiff());
        table.addContextMenuListener(this::showContextMenu);
        return table;
    }

    @RequiredUIAccess
    private TreeTable<TreeItem<VcsFileRevision>> createTreeTable(List<VcsHistoryColumn> additionalColumns) {
        TreeTable<TreeItem<VcsFileRevision>> table = TreeTable.create(new RevisionTreeModel());
        table.setAllowMultipleSelect(true);
        table.setTreeColumnHeader(VcsLocalize.columnNameRevisionVersion());
        FileHistoryColumns<TreeItem<VcsFileRevision>> columns =
            new FileHistoryColumns<>(table::addColumn, TreeItem::getData, this::isCurrentRevision, false);
        addColumns(columns, false, additionalColumns);
        table.setSpeedSearchConverter(node -> {
            TreeItem<VcsFileRevision> item = node.getValue();
            return item == null ? "" : getSearchText(item.getData());
        });
        table.addSelectListener(event -> onSelectionChanged());
        table.addContextMenuListener(this::showContextMenu);
        return table;
    }

    private void addColumns(FileHistoryColumns<?> columns, boolean addRevision, List<VcsHistoryColumn> additionalColumns) {
        if (addRevision) {
            columns.addRevision(myRevisionsInOrderComparator);
        }
        if (!myProvider.isDateOmittable()) {
            columns.addDate();
        }
        columns.addAuthor();
        columns.addAdditional(additionalColumns);
        columns.addMessage();
    }

    private static String getSearchText(VcsFileRevision revision) {
        return FileHistoryColumns.getRevisionText(revision) + " " + StringUtil.notNullize(revision.getAuthor()) + " " +
            FileHistoryColumns.getSubject(revision);
    }

    @RequiredUIAccess
    private void setupDetails() {
        boolean showDetails = !myIsStaticAndEmbedded && getConfiguration().SHOW_FILE_HISTORY_DETAILS;
        mySplitter.setSecondComponent(showDetails ? myDetailsSplitter : null);
    }

    private boolean isTreeShown() {
        return myTreeTable != null && getConfiguration().SHOW_FILE_HISTORY_AS_TREE;
    }

    @RequiredUIAccess
    private void chooseView() {
        myViewLayout.setContent(ScrollableLayout.create(getPreferredFocusedComponent()));
        myViewLayout.testPlaceholder();
    }

    @RequiredUIAccess
    private void showContextMenu(ContextMenuEvent event) {
        ActionPopupMenu menu = ActionManager.getInstance().createActionPopupMenu(ActionPlaces.UPDATE_POPUP, myPopupGroup);
        menu.setTargetComponent(mySplitter);
        InputDetails details = event.getInputDetails();
        menu.show(event.getComponent(), details.getX(), details.getY());
    }

    private ActionGroup createActions(boolean popup) {
        ActionManager actionManager = ActionManager.getInstance();
        ActionGroup.Builder result = ActionGroup.newImmutableBuilder();
        if (popup) {
            result.add(actionManager.getAction(IdeActions.ACTION_EDIT_SOURCE));
        }

        result.add(myDiffAction);
        result.add(actionManager.getAction("Vcs.ShowDiffWithLocal"));

        AnAction diffGroup = actionManager.getAction(VCS_HISTORY_ACTIONS_GROUP);
        if (diffGroup != null) {
            result.add(diffGroup);
        }
        result.add(new MyCreatePatch());
        result.add(new GetVersionAction());
        result.add(new MyAnnotateAction());
        AnAction[] additionalActions =
            myProvider.getAdditionalActions(() -> myProject.getUIAccess().giveIfNeed(() -> scheduleRefresh(true)));
        if (additionalActions != null) {
            for (AnAction additionalAction : additionalActions) {
                if (popup || additionalAction.getTemplatePresentation().getIcon() != null) {
                    result.add(additionalAction);
                }
            }
        }
        result.add(new RefreshFileHistoryAction());
        if (!myIsStaticAndEmbedded) {
            result.add(new MyShowDetailsAction());
        }

        if (!popup) {
            if (myTreeTable != null) {
                result.add(new MyShowAsTreeAction());
            }
            result.add(actionManager.getAction(IdeActions.ACTION_CONTEXT_HELP));
        }
        return result.build();
    }

    // endregion

    // region history

    /**
     * Shows a newer state of the history, the revisions may be still loading.
     */
    @RequiredUIAccess
    public void setHistorySession(VcsHistorySession session) {
        if (!myDisposed) {
            setRevisions(session);
        }
    }

    @RequiredUIAccess
    public void finishRefresh() {
        if (myDisposed) {
            return;
        }
        myInRefresh = false;
        updateEmptyText();
        TreeTable<TreeItem<VcsFileRevision>> treeTable = myTreeTable;
        if (treeTable != null) {
            treeTable.expandAll();
        }
    }

    @RequiredUIAccess
    private void setRevisions(VcsHistorySession session) {
        List<VcsFileRevision> shown = new ArrayList<>(myModel.getSize());
        myModel.forEach(shown::add);
        List<VcsFileRevision> revisions = List.copyOf(session.getRevisionList());
        boolean sameCurrentRevision =
            Objects.equals(myHistorySession.getCurrentRevisionNumber(), session.getCurrentRevisionNumber());

        myHistorySession = session;
        refreshRevisionsOrder(revisions);

        if (!shown.isEmpty() && sameCurrentRevision && revisions.size() >= shown.size() && revisions.subList(0, shown.size()).equals(shown)) {
            // while the history is loading only new revisions come, the selection and the scroll position are kept
            for (VcsFileRevision revision : revisions.subList(shown.size(), revisions.size())) {
                myModel.add(revision);
            }
        }
        else {
            replaceRevisions(revisions);
        }

        HistoryAsTreeProvider treeProvider = session.getHistoryAsTreeProvider();
        if (myTreeTable != null && treeProvider != null && !revisions.equals(shown)) {
            myRoots = treeProvider.createTreeOn(revisions);
            myTreeTable.refreshAll();
        }
        updateEmptyText();
    }

    @RequiredUIAccess
    private void replaceRevisions(List<VcsFileRevision> revisions) {
        Set<VcsRevisionNumber> selected = new HashSet<>();
        for (VcsFileRevision revision : myTable.getSelectedItems()) {
            selected.add(revision.getRevisionNumber());
        }
        myModel.replaceAll(revisions);
        if (!selected.isEmpty()) {
            myTable.selectItems(revisions.stream().filter(revision -> selected.contains(revision.getRevisionNumber())).toList());
        }
    }

    @RequiredUIAccess
    private void updateEmptyText() {
        myEmptyLabel.setText(getEmptyText());
        myViewLayout.testPlaceholder();
    }

    private LocalizeValue getEmptyText() {
        VirtualFile virtualFile = myFilePath.getVirtualFile();
        if ((virtualFile == null || !virtualFile.isValid()) && !myFilePath.getIOFile().exists()) {
            return VcsLocalize.historyFileNotFound(myFilePath.getName());
        }
        return VcsLocalize.historyEmpty();
    }

    private void refreshIfChanged() {
        try {
            if (!myDisposed && !myInRefresh && myProject.getApplication().isActive() && myHistorySession.shouldBeRefreshed()) {
                myProject.getUIAccess().give(() -> scheduleRefresh(true));
            }
        }
        catch (Exception e) {
            LOG.warn(e);
        }
    }

    @RequiredUIAccess
    public void scheduleRefresh(boolean canUseLastRevision) {
        if (myInRefresh || myDisposed) {
            return;
        }
        myInRefresh = true;
        myRefresherI.run(true, canUseLastRevision);
    }

    private void refreshRevisionsOrder(List<VcsFileRevision> revisions) {
        myRevisionsOrder.clear();

        int cnt = 0;
        for (VcsFileRevision revision : revisions) {
            myRevisionsOrder.put(revision.getRevisionNumber(), cnt);
            ++cnt;
        }
    }

    private boolean isCurrentRevision(VcsFileRevision revision) {
        return myHistorySession.isCurrentRevision(revision.getRevisionNumber());
    }

    // endregion

    public static String getPresentableText(VcsFileRevision revision, boolean withMessage) {
        // implementation reflected by consulo.versionControlSystem.log.impl.internal.ui.VcsLogGraphTable.getPresentableText()
        StringBuilder sb = new StringBuilder();
        sb.append(FileHistoryColumns.getRevisionText(revision)).append(" ");
        sb.append(revision.getAuthor());
        long time = revision.getRevisionDate().getTime();
        sb.append(" on ").append(DateFormatUtil.formatDate(time)).append(" at ").append(DateFormatUtil.formatTime(time));
        if (revision instanceof VcsFileRevisionEx vcsFileRevision
            && !Objects.equals(revision.getAuthor(), vcsFileRevision.getCommitterName())) {
            sb.append(" (committed by ").append(vcsFileRevision.getCommitterName()).append(")");
        }
        if (withMessage) {
            sb.append(" ").append(FileHistoryColumns.getSubject(revision));
        }
        return sb.toString();
    }

    /**
     * Checks if the given historyPanel shows the history for given path and revision number.
     */
    public static boolean sameHistories(
        FileHistoryPanelImpl historyPanel,
        FilePath path,
        @Nullable VcsRevisionNumber startingRevisionNumber
    ) {
        String existingRevision = historyPanel.myStartingRevision == null ? null : historyPanel.myStartingRevision.asString();
        String newRevision = startingRevisionNumber == null ? null : startingRevisionNumber.asString();
        return historyPanel.myFilePath.equals(path) && Objects.equals(existingRevision, newRevision);
    }

    public FileHistoryRefresherI getRefresher() {
        return myRefresherI;
    }

    public void setBottomRevisionForShowDiff(VcsFileRevision bottomRevisionForShowDiff) {
        myBottomRevisionForShowDiff = bottomRevisionForShowDiff;
    }

    private VcsConfiguration getConfiguration() {
        return VcsConfiguration.getInstance(myProject);
    }

    @Override
    public void dispose() {
        myDisposed = true;
        myRefreshTimer.cancel(false);
    }

    // region selection

    @RequiredUIAccess
    private void onSelectionChanged() {
        List<VcsFileRevision> selection = getSelection();
        myDetails.update(selection);
        myToolbar.updateActionsAsync();
        if (!selection.isEmpty() && myRevisionSelectionListener != null) {
            myRevisionSelectionListener.accept(selection.get(0));
        }
    }

    private List<VcsFileRevision> getSelection() {
        TreeTable<TreeItem<VcsFileRevision>> treeTable = myTreeTable;
        if (treeTable == null || !isTreeShown()) {
            return myTable.getSelectedItems();
        }
        List<VcsFileRevision> result = new ArrayList<>();
        for (TreeNode<TreeItem<VcsFileRevision>> node : treeTable.getSelectedNodes()) {
            TreeItem<VcsFileRevision> item = node.getValue();
            if (item != null) {
                result.add(item.getData());
            }
        }
        return result;
    }

    public VcsFileRevision[] getSelectedRevisions() {
        return getSelection().toArray(new VcsFileRevision[0]);
    }

    @Override
    public void uiDataSnapshot(DataSink sink) {
        VcsFileRevision[] revisions = getSelectedRevisions();
        VcsFileRevision firstRevision = revisions.length == 0 ? null : revisions[0];
        VcsHistorySession session = myHistorySession;

        sink.set(HelpManager.HELP_ID, StringUtil.notNullize(myProvider.getHelpId(), "reference.versionControl.toolwindow.history"));
        sink.set(Project.KEY, myProject);
        sink.set(VcsDataKeys.VCS, myVcs.getKeyInstanceMethod());
        sink.set(VcsDataKeys.VCS_FILE_REVISION, firstRevision);
        sink.set(VcsDataKeys.VCS_FILE_REVISIONS, revisions);
        sink.set(VcsDataKeys.VCS_NON_LOCAL_HISTORY_SESSION, !session.hasLocalSource());
        sink.set(VcsDataKeys.REMOTE_HISTORY_CHANGED_LISTENER, s -> myProject.getUIAccess().giveIfNeed(this::redraw));
        if (firstRevision != null) {
            VirtualFile revisionFile = createVirtualFileForRevision(firstRevision);
            sink.set(VcsDataKeys.VCS_VIRTUAL_FILE, revisionFile);
            sink.lazy(Navigatable.KEY, () -> {
                if (revisions.length != 1 || !session.isContentAvailable(firstRevision)) {
                    return null;
                }
                return OpenFileDescriptorFactory.getInstance(myProject).newBuilder(revisionFile).build();
            });
            sink.lazy(VcsDataKeys.CHANGES, () -> getChanges(session, revisions));
        }
        sink.set(VcsDataKeys.FILE_PATH, myFilePath);
        sink.set(VcsDataKeys.IO_FILE, myFilePath.getIOFile());
        sink.lazy(VirtualFile.KEY, () -> {
            VirtualFile virtualFile = myFilePath.getVirtualFile();
            return virtualFile == null || !virtualFile.isValid() ? null : virtualFile;
        });
        sink.set(VcsDataKeys.HISTORY_SESSION, session);
        sink.set(VcsDataKeys.HISTORY_PROVIDER, myProvider);
        sink.set(CopyProvider.KEY, this);
    }

    @RequiredUIAccess
    private void redraw() {
        myModel.forEach(myModel::update);
        if (myTreeTable != null) {
            myTreeTable.refreshAll();
        }
    }

    private Change @Nullable [] getChanges(VcsHistorySession session, VcsFileRevision[] selected) {
        VcsFileRevision[] revisions = selected.clone();
        Arrays.sort(revisions, Comparator.comparing(VcsFileRevision::getRevisionNumber));

        for (VcsFileRevision revision : revisions) {
            if (!session.isContentAvailable(revision)) {
                return null;
            }
        }

        ContentRevision startRevision = new LoadedContentRevision(myFilePath, revisions[0], myProject);
        ContentRevision endRevision = revisions.length == 1
            ? new CurrentContentRevision(myFilePath)
            : new LoadedContentRevision(myFilePath, revisions[revisions.length - 1], myProject);

        return new Change[]{new Change(startRevision, endRevision)};
    }

    private VirtualFile createVirtualFileForRevision(VcsFileRevision revision) {
        return myRevisionToVirtualFile.computeIfAbsent(revision, key -> {
            FilePath filePath = key instanceof VcsFileRevisionEx vcsFileRevision ? vcsFileRevision.getPath() : myFilePath;
            return filePath.isDirectory()
                ? new VcsVirtualFolder(filePath.getPath(), null, VcsFileSystem.getInstance())
                : new VcsVirtualFile(filePath.getPath(), key, VcsFileSystem.getInstance());
        });
    }

    @Override
    public void performCopy(DataContext dataContext) {
        VcsFileRevision[] revisions = dataContext.getData(VcsDataKeys.VCS_FILE_REVISIONS);
        if (revisions != null) {
            myProject.getUIAccess().getClipboard().setText(
                StringUtil.join(revisions, revision -> getPresentableText(revision, true), "\n")
            );
        }
    }

    @Override
    public boolean isCopyEnabled(DataContext dataContext) {
        VcsFileRevision[] revisions = dataContext.getData(VcsDataKeys.VCS_FILE_REVISIONS);
        return revisions != null && revisions.length > 0;
    }

    @Override
    public boolean isCopyVisible(DataContext dataContext) {
        return true;
    }

    // endregion

    // region diff

    @RequiredUIAccess
    private void showDiff() {
        DataContext dataContext = DataManager.getInstance().getDataContext(mySplitter);
        AnActionEvent event = AnActionEvent.createFromDataContext(ActionPlaces.UPDATE_POPUP, null, dataContext);
        myDiffAction.actionPerformed(event);
    }

    private VcsFileRevision getPreviousRevision(VcsFileRevision revision) {
        // the order of the history, the table may be sorted by the author
        List<VcsFileRevision> revisions = myHistorySession.getRevisionList();
        int index = revisions.indexOf(revision);
        if (index >= 0 && index + 1 < revisions.size()) {
            return revisions.get(index + 1);
        }
        return myBottomRevisionForShowDiff != null ? myBottomRevisionForShowDiff : VcsFileRevision.NULL;
    }

    // endregion

    private static class LoadedContentRevision implements ByteBackedContentRevision {
        private final FilePath myFile;
        private final VcsFileRevision myRevision;
        private final Project myProject;

        private LoadedContentRevision(FilePath file, VcsFileRevision revision, Project project) {
            myFile = file;
            myRevision = revision;
            myProject = project;
        }

        @Override
        public String getContent() throws VcsException {
            try {
                return VcsHistoryUtil.loadRevisionContentGuessEncoding(myRevision, myFile.getVirtualFile(), myProject);
            }
            catch (IOException e) {
                throw new VcsException(VcsLocalize.messageTextCannotLoadRevision(e.getLocalizedMessage()));
            }
        }

        @Override
        public @Nullable byte[] getContentAsBytes() throws VcsException {
            try {
                return VcsHistoryUtil.loadRevisionContent(myRevision);
            }
            catch (IOException e) {
                throw new VcsException(VcsLocalize.messageTextCannotLoadRevision(e.getLocalizedMessage()));
            }
        }

        @Override
        public FilePath getFile() {
            return myFile;
        }

        @Override
        public VcsRevisionNumber getRevisionNumber() {
            return myRevision.getRevisionNumber();
        }
    }

    private static class FolderPatchCreationTask extends Task.Backgroundable {
        private final AbstractVcs myVcs;
        private final VcsFileRevision myRevision;
        private CommittedChangeList myList;
        private VcsException myException;

        private FolderPatchCreationTask(AbstractVcs vcs, VcsFileRevision revision) {
            super(vcs.getProject(), VcsLocalize.createPatchLoadingContentProgress(), true);
            myVcs = vcs;
            myRevision = revision;
        }

        @Override
        public void run(ProgressIndicator indicator) {
            CommittedChangesProvider provider = myVcs.getCommittedChangesProvider();
            if (provider == null) {
                return;
            }
            RepositoryLocation changedRepositoryPath = myRevision.getChangedRepositoryPath();
            if (changedRepositoryPath == null) {
                return;
            }
            VcsVirtualFile vf =
                new VcsVirtualFile(changedRepositoryPath.toPresentableString(), myRevision, VcsFileSystem.getInstance());
            try {
                myList = AbstractVcsHelperImpl.getRemoteList(myVcs, myRevision.getRevisionNumber(), vf);
                //myList = provider.getOneList(vf, myRevision.getRevisionNumber());
            }
            catch (VcsException e1) {
                myException = e1;
            }
        }

        @Override
        @RequiredUIAccess
        public void onSuccess() {
            AbstractVcsHelper helper = AbstractVcsHelper.getInstance((Project) myProject);
            if (myException != null) {
                helper.showError(myException, VcsLocalize.createPatchErrorTitle(myException.getMessage()));
            }
            else if (myList == null) {
                helper.showError(null, LocalizeValue.localizeTODO("Can not load changelist contents"));
            }
            else {
                CreatePatchFromChangesAction.createPatch((Project) myProject, myList.getComment(), new ArrayList<>(myList.getChanges()));
            }
        }
    }

    private final class RevisionTreeModel implements TreeModel<TreeItem<VcsFileRevision>> {
        @Override
        public void buildChildren(
            Function<TreeItem<VcsFileRevision>, TreeNode<TreeItem<VcsFileRevision>>> nodeFactory,
            @Nullable TreeItem<VcsFileRevision> parentValue
        ) {
            for (TreeItem<VcsFileRevision> item : parentValue == null ? myRoots : parentValue.getChildren()) {
                TreeNode<TreeItem<VcsFileRevision>> node = nodeFactory.apply(item);
                node.setLeaf(item.getChildren().isEmpty());
                node.setRenderer((value, presentation) -> {
                    VcsFileRevision revision = value.getData();
                    presentation.append(
                        FileHistoryColumns.getRevisionText(revision),
                        FileHistoryColumns.getAttribute(isCurrentRevision(revision))
                    );
                });
            }
        }

        @Override
        public boolean onDoubleClick(Tree<TreeItem<VcsFileRevision>> tree, TreeNode<TreeItem<VcsFileRevision>> node) {
            showDiff();
            return false;
        }
    }

    private class MyShowAsTreeAction extends ToggleAction implements DumbAware {
        private MyShowAsTreeAction() {
            super(VcsLocalize.actionNameShowFilesAsTree(), LocalizeValue.empty(), PlatformIconGroup.actionsShowastree());
        }

        @Override
        public boolean isSelected(AnActionEvent e) {
            return getConfiguration().SHOW_FILE_HISTORY_AS_TREE;
        }

        @Override
        @RequiredUIAccess
        public void setSelected(AnActionEvent e, boolean state) {
            getConfiguration().SHOW_FILE_HISTORY_AS_TREE = state;
            chooseView();
            onSelectionChanged();
        }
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
            return revisions != null && isEnabled(revisions);
        }

        private boolean isEnabled(VcsFileRevision[] revisions) {
            return revisions.length > 0
                && myHistorySession.isContentAvailable(revisions[0])
                && myHistorySession.isContentAvailable(revisions[revisions.length - 1]);
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            VcsFileRevision[] revisions = getSelectedRevisions();
            if (!isEnabled(revisions)) {
                return;
            }
            if (revisions.length > 1) {
                Arrays.sort(revisions, myRevisionsInOrderComparator);
                myDiffHandler.showDiffForTwo(myProject, myFilePath, revisions[0], revisions[revisions.length - 1]);
            }
            else {
                myDiffHandler.showDiffForOne(e, myProject, myFilePath, getPreviousRevision(revisions[0]), revisions[0]);
            }
        }
    }

    private class MyAnnotateAction extends AnnotateRevisionActionBase implements DumbAware {
        public MyAnnotateAction() {
            super(
                VcsLocalize.annotateActionName(),
                VcsLocalize.annotateActionDescription(),
                PlatformIconGroup.actionsAnnotate()
            );
            setShortcutSet(ActionManager.getInstance().getAction("Annotate").getShortcutSet());
        }

        @Override
        protected @Nullable Editor getEditor(AnActionEvent e) {
            VirtualFile virtualFile = myFilePath.getVirtualFile();
            if (virtualFile == null) {
                return null;
            }

            Editor editor = e.getData(Editor.KEY);
            if (editor != null) {
                VirtualFile editorFile = FileDocumentManager.getInstance().getFile(editor.getDocument());
                if (Comparing.equal(editorFile, virtualFile)) {
                    return editor;
                }
            }

            FileEditor fileEditor = FileEditorManager.getInstance(myProject).getSelectedEditor(virtualFile);
            return fileEditor instanceof TextEditor textEditor ? textEditor.getEditor() : null;
        }

        @Override
        protected @Nullable AbstractVcs getVcs(AnActionEvent e) {
            return myVcs;
        }

        @Override
        protected @Nullable VirtualFile getFile(AnActionEvent e) {
            Boolean nonLocal = e.getData(VcsDataKeys.VCS_NON_LOCAL_HISTORY_SESSION);
            if (Boolean.TRUE.equals(nonLocal)) {
                return null;
            }

            VirtualFile file = e.getData(VcsDataKeys.VCS_VIRTUAL_FILE);
            if (file == null || file.isDirectory()) {
                return null;
            }
            if (myFilePath.getFileType().isBinary()) {
                return null;
            }
            return file;
        }

        @Override
        protected @Nullable VcsFileRevision getFileRevision(AnActionEvent e) {
            VcsFileRevision revision = e.getData(VcsDataKeys.VCS_FILE_REVISION);

            if (revision == null || !myHistorySession.isContentAvailable(revision)) {
                return null;
            }

            return revision;
        }
    }

    private class RefreshFileHistoryAction extends FileHistoryAction {
        private RefreshFileHistoryAction() {
            super(VcsLocalize.actionNameRefresh(), VcsLocalize.actionDesctiptionRefresh(), PlatformIconGroup.actionsRefresh());
            setShortcutSet(ActionManager.getInstance().getAction(IdeActions.ACTION_REFRESH).getShortcutSet());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            scheduleRefresh(false);
        }

        @Override
        @RequiredReadAction
        protected boolean isEnabled(AnActionEvent e) {
            return !myInRefresh;
        }
    }

    private class MyCreatePatch extends FileHistoryAction {
        private final CreatePatchFromChangesAction myUsualDelegate = new CreatePatchFromChangesAction();

        private MyCreatePatch() {
            super(
                VcsLocalize.actionNameCreatePatchForSelectedRevisions(),
                VcsLocalize.actionDescriptionCreatePatchForSelectedRevisions(),
                PlatformIconGroup.filetypesPatch()
            );
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            if (myFilePath.isDirectory()) {
                VcsFileRevision[] revisions = getSelectedRevisions();
                if (revisions.length == 1) {
                    ProgressManager.getInstance().run(new FolderPatchCreationTask(myVcs, revisions[0]));
                }
            }
            else {
                myUsualDelegate.actionPerformed(e);
            }
        }

        @Override
        @RequiredReadAction
        protected boolean isEnabled(AnActionEvent e) {
            VcsFileRevision[] revisions = e.getData(VcsDataKeys.VCS_FILE_REVISIONS);
            if (revisions == null || myFilePath.isNonLocal()) {
                return false;
            }
            if (myFilePath.isDirectory()) {
                return myProvider.supportsHistoryForDirectories()
                    && revisions.length == 1
                    && revisions[0].getChangedRepositoryPath() != null;
            }
            // in order to do not load changes only for action update
            return revisions.length > 0 && revisions.length < 3;
        }
    }

    private class MyShowDetailsAction extends ToggleAction implements DumbAware {
        private MyShowDetailsAction() {
            super(
                VcsLocalize.actionShowHistoryDetailsText(),
                VcsLocalize.actionShowHistoryDetailsDescription(),
                PlatformIconGroup.actionsPreview()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent e) {
            return getConfiguration().SHOW_FILE_HISTORY_DETAILS;
        }

        @Override
        @RequiredUIAccess
        public void setSelected(AnActionEvent e, boolean state) {
            getConfiguration().SHOW_FILE_HISTORY_DETAILS = state;
            setupDetails();
        }
    }
}
