// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal;

import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.event.ApplicationListener;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.event.EditorFactoryEvent;
import consulo.codeEditor.event.EditorFactoryListener;
import consulo.component.messagebus.MessageBusConnection;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.event.DocumentBulkUpdateListener;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.fileEditor.FileEditorManager;
import consulo.language.file.light.LightVirtualFile;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ui.notification.Notification;
import consulo.project.ui.notification.NotificationService;
import consulo.ui.ModalityState;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.undoRedo.event.CommandEvent;
import consulo.undoRedo.event.CommandListener;
import consulo.util.dataholder.Key;
import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.ProjectLevelVcsManager;
import consulo.versionControlSystem.VcsApplicationSettings;
import consulo.versionControlSystem.VcsBaseContentProvider;
import consulo.versionControlSystem.VcsNotifier;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.ChangeList;
import consulo.versionControlSystem.change.ChangeListListener;
import consulo.versionControlSystem.change.ChangeListManager;
import consulo.versionControlSystem.change.ChangesViewManager;
import consulo.versionControlSystem.change.CurrentContentRevision;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.change.VcsFreezingProcessListener;
import consulo.versionControlSystem.history.VcsRevisionNumber;
import consulo.versionControlSystem.impl.internal.change.ChangeListManagerImpl;
import consulo.versionControlSystem.impl.internal.change.conflict.ChangelistConflictFileStatusProvider;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerI;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerListener;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerManagerI;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.util.VcsUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.event.BulkFileListener;
import consulo.virtualFileSystem.event.VFileDeleteEvent;
import consulo.virtualFileSystem.event.VFileEvent;
import consulo.virtualFileSystem.event.VFileMoveEvent;
import consulo.virtualFileSystem.event.VFilePropertyChangeEvent;
import consulo.virtualFileSystem.status.FileStatus;
import consulo.virtualFileSystem.status.FileStatusListener;
import consulo.virtualFileSystem.status.FileStatusManager;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.nio.charset.Charset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

@Singleton
@ServiceImpl
public class LineStatusTrackerManager implements LineStatusTrackerManagerI, Disposable {
    private static final Logger LOG = Logger.getInstance(LineStatusTrackerManager.class);

    private static final Key<Boolean> EDITOR_RELEASED_KEY = Key.create("LineStatusTrackerManager.EditorReleased");

    private final Project myProject;
    private final Application myApplication;
    private final VcsFileStatusProvider myStatusProvider;

    private volatile boolean myIsDisposed = false;

    /**
     * Any thread reads the map. Only the UI thread adds a tracker. The UI thread and {@link MyVirtualFileListener} remove a tracker.
     * The caller that removes an entry owns the release of its tracker.
     */
    private final Map<Document, TrackerData> myTrackers = new ConcurrentHashMap<>();

    /**
     * Only the UI thread changes the map and its values. {@link #dispose} reads it on its own thread.
     */
    private final Map<Document, Map<Object, Integer>> myForcedDocuments = new ConcurrentHashMap<>();

    private volatile boolean myPartialChangeListsEnabled = false;

    /**
     * The files that a document event found in the active changelist. The answer is valid until the end of the write action.
     * The UI thread fills the set. The thread of the write action clears it.
     */
    private final Set<VirtualFile> myDocumentsInDefaultChangeList = ConcurrentHashMap.newKeySet();

    // The state below belongs to the UI thread.
    private int myClmFreezeCounter = 0;

    private final Set<VirtualFile> myFilesWithDamagedInactiveRanges = new HashSet<>();
    private final Map<VirtualFile, ChangelistsLocalLineStatusTracker.State> myFileStatesAwaitingRefresh = new HashMap<>();
    private @Nullable InactiveRangesDamagedNotification myInactiveRangesDamagedNotification;

    private final MyBaseRevisionLoader myLoader;

    private final ChangelistsLocalStatusTrackerProvider myChangelistsProvider = new ChangelistsLocalStatusTrackerProvider();
    private final DefaultLocalStatusTrackerProvider myDefaultProvider = new DefaultLocalStatusTrackerProvider();

    @Inject
    public LineStatusTrackerManager(Project project, Application application) {
        myProject = project;
        myApplication = application;
        myStatusProvider = project.getInstance(VcsFileStatusProvider.class);
        myLoader = new MyBaseRevisionLoader();

        if (myProject.isDefault()) {
            return;
        }

        startListenForEditors();
    }

    public static LineStatusTrackerManagerI getInstance(Project project) {
        return LineStatusTrackerManagerI.getInstance(project);
    }

    public static LineStatusTrackerManager getInstanceImpl(Project project) {
        return (LineStatusTrackerManager) getInstance(project);
    }

    private void startListenForEditors() {
        MessageBusConnection connection = myProject.getMessageBus().connect(this);
        connection.subscribe(LineStatusTrackerSettingListener.class, new MyLineStatusTrackerSettingListener());
        connection.subscribe(VcsFreezingProcessListener.class, new MyFreezeListener());
        connection.subscribe(CommandListener.class, new MyCommandListener());
        connection.subscribe(ChangeListListener.class, new MyChangeListListener());
        connection.subscribe(FileStatusListener.class, new MyFileStatusListener());
        connection.subscribe(DocumentBulkUpdateListener.class, new MyDocumentBulkUpdateListener());

        myApplication.getMessageBus().connect(this).subscribe(BulkFileListener.class, new MyVirtualFileListener());

        updatePartialChangeListsAvailability();

        myApplication.invokeLater(() -> {
            if (myIsDisposed) {
                return;
            }
            myApplication.addApplicationListener(new MyWriteActionListener(), this);

            EditorFactory.getInstance().getEventMulticaster().addDocumentListener(new MyDocumentListener(), this);

            new MyEditorFactoryListener().install(this);
            onEverythingChanged();

            PartialLineStatusTrackerManagerState.restoreState(myProject);
        }, ModalityState.nonModal(), () -> myIsDisposed || myProject.isDisposed());
    }

    @Override
    public void dispose() {
        myIsDisposed = true;
        myLoader.dispose();

        for (Map.Entry<Document, Map<Object, Integer>> entry : myForcedDocuments.entrySet()) {
            for (Object requester : entry.getValue().keySet()) {
                warn("Tracker is being held on dispose by " + requester, entry.getKey());
            }
        }
        myForcedDocuments.clear();

        releaseAllTrackersSilently();
    }

    /**
     * Releases each tracker without a {@link LineStatusTrackerManagerListener} event.
     */
    private void releaseAllTrackersSilently() {
        for (Document document : new ArrayList<>(myTrackers.keySet())) {
            TrackerData data = myTrackers.remove(document);
            if (data == null) {
                continue;
            }
            unregisterTrackerInCLM(data.tracker);
            data.tracker.release();
        }
    }

    @Override
    public @Nullable LocalLineStatusTrackerImpl getLineStatusTracker(Document document) {
        TrackerData data = myTrackers.get(document);
        return data != null ? data.tracker : null;
    }

    @Override
    public @Nullable LocalLineStatusTrackerImpl getLineStatusTracker(VirtualFile file) {
        Document document = FileDocumentManager.getInstance().getCachedDocument(file);
        if (document == null) {
            return null;
        }
        return getLineStatusTracker(document);
    }

    @Override
    @RequiredUIAccess
    public void requestTrackerFor(Document document, Object requester) {
        if (myIsDisposed) {
            warn("Tracker is being requested after dispose by " + requester, document);
            return;
        }

        Map<Object, Integer> multiset = myForcedDocuments.computeIfAbsent(document, it -> new HashMap<>());
        multiset.merge(requester, 1, Integer::sum);

        if (myTrackers.get(document) == null) {
            VirtualFile virtualFile = FileDocumentManager.getInstance().getFile(document);
            if (virtualFile == null) {
                return;
            }
            switchTracker(virtualFile, document, false);
        }
    }

    @Override
    @RequiredUIAccess
    public void releaseTrackerFor(Document document, Object requester) {
        Map<Object, Integer> multiset = myForcedDocuments.get(document);
        if (multiset == null || !multiset.containsKey(requester)) {
            warn("Tracker release underflow by " + requester, document);
            return;
        }

        multiset.computeIfPresent(requester, (key, count) -> count > 1 ? count - 1 : null);

        if (multiset.isEmpty()) {
            myForcedDocuments.remove(document);
            checkIfTrackerCanBeReleased(document);
        }
    }

    public boolean hasPendingUpdate(Document document) {
        return myLoader.hasRequestFor(document);
    }

    @Override
    public void invokeAfterUpdate(Runnable task) {
        myLoader.addAfterUpdateRunnable(task);
    }


    public List<LocalLineStatusTrackerImpl> getTrackers() {
        List<LocalLineStatusTrackerImpl> result = new ArrayList<>();
        for (TrackerData data : myTrackers.values()) {
            result.add(data.tracker);
        }
        return result;
    }

    /**
     * See {@link LineStatusTrackerManagerListener}
     */
    public void addTrackerListener(LineStatusTrackerManagerListener listener, Disposable disposable) {
        myProject.getMessageBus().connect(disposable).subscribe(LineStatusTrackerManagerListener.class, listener);
    }

    private LineStatusTrackerManagerListener publisher() {
        return myProject.getMessageBus().syncPublisher(LineStatusTrackerManagerListener.class);
    }


    @RequiredUIAccess
    private void checkIfTrackerCanBeReleased(Document document) {
        TrackerData data = myTrackers.get(document);
        if (data == null) {
            return;
        }

        if (myForcedDocuments.containsKey(document)) {
            return;
        }

        if (data.tracker instanceof ChangelistsLocalLineStatusTracker tracker) {
            boolean hasPartialChanges = tracker.hasPartialState();
            if (hasPartialChanges) {
                log("checkIfTrackerCanBeReleased - hasPartialChanges", tracker.getVirtualFile());
                return;
            }

            boolean isLoading = myLoader.hasRequestFor(document);
            if (isLoading) {
                log("checkIfTrackerCanBeReleased - isLoading", tracker.getVirtualFile());
                if (tracker.hasPendingPartialState() ||
                    myFileStatesAwaitingRefresh.containsKey(tracker.getVirtualFile())) {
                    log("checkIfTrackerCanBeReleased - has pending state", tracker.getVirtualFile());
                    return;
                }
            }
        }

        releaseTracker(document);
    }


    @RequiredUIAccess
    private void onEverythingChanged() {
        if (myIsDisposed) {
            return;
        }
        log("onEverythingChanged", null);

        Set<VirtualFile> files = new HashSet<>();

        for (TrackerData data : myTrackers.values()) {
            files.add(data.tracker.getVirtualFile());
        }
        for (Document document : myForcedDocuments.keySet()) {
            VirtualFile file = FileDocumentManager.getInstance().getFile(document);
            if (file != null) {
                files.add(file);
            }
        }

        for (VirtualFile file : files) {
            onFileChanged(file);
        }
    }

    @RequiredUIAccess
    private void onFileChanged(VirtualFile virtualFile) {
        Document document = FileDocumentManager.getInstance().getCachedDocument(virtualFile);
        if (document == null) {
            return;
        }

        if (myIsDisposed) {
            return;
        }
        log("onFileChanged", virtualFile);
        LocalLineStatusTrackerImpl tracker = getLineStatusTracker(document);

        if (tracker != null || myForcedDocuments.containsKey(document)) {
            switchTracker(virtualFile, document, true);
        }
    }

    private void registerTrackerInCLM(LocalLineStatusTrackerImpl tracker) {
        if (!(tracker instanceof ChangelistsLocalLineStatusTracker partialTracker)) {
            return;
        }

        VirtualFile virtualFile = partialTracker.getVirtualFile();
        LOG.assertTrue(virtualFile.isInLocalFileSystem(), virtualFile);
        ChangeListManagerImpl.getInstanceImpl(myProject).registerChangeTracker(virtualFile, partialTracker);
    }

    private void unregisterTrackerInCLM(LocalLineStatusTrackerImpl tracker) {
        if (!(tracker instanceof ChangelistsLocalLineStatusTracker partialTracker)) {
            return;
        }

        ChangeListManagerImpl.getInstanceImpl(myProject).unregisterChangeTracker(partialTracker);
    }

    private void reregisterTrackerInCLM(LocalLineStatusTrackerImpl tracker) {
        if (!(tracker instanceof ChangelistsLocalLineStatusTracker partialTracker)) {
            return;
        }

        ChangeListManagerImpl.getInstanceImpl(myProject).updateChangeTrackerPath(partialTracker.getVirtualFile(), partialTracker);
    }

    private boolean canCreateTrackerFor(VirtualFile virtualFile, Document document) {
        if (myIsDisposed) {
            return false;
        }
        return virtualFile.isValid() &&
            !(virtualFile instanceof LightVirtualFile) &&
            !virtualFile.getFileType().isBinary() &&
            !FileDocumentManager.getInstance().isPartialPreviewOfALargeFile(document);
    }

    @Override
    public boolean arePartialChangelistsEnabled() {
        if (!myPartialChangeListsEnabled) {
            return false;
        }

        for (AbstractVcs vcs : ProjectLevelVcsManager.getInstance(myProject).getAllActiveVcss()) {
            if (vcs.arePartialChangelistsSupported()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean arePartialChangelistsEnabled(VirtualFile virtualFile) {
        if (!myPartialChangeListsEnabled) {
            return false;
        }

        AbstractVcs vcs = VcsUtil.getVcsFor(myProject, virtualFile);
        return vcs != null && vcs.arePartialChangelistsSupported();
    }

    /**
     * True when a new tracker of the file is a partial one, so that a commit can include the changed ranges of the file one by one. The answer
     * depends on the VCS, the settings, and the file status.
     */
    public boolean canCreatePartialTracker(VirtualFile virtualFile, Document document) {
        return getTrackerProvider(virtualFile, document) == myChangelistsProvider;
    }


    @RequiredUIAccess
    private void switchTracker(VirtualFile virtualFile, Document document, boolean refreshExisting) {
        myApplication.assertIsDispatchThread();

        LocalLineStatusTrackerProvider provider = getTrackerProvider(virtualFile, document);

        LocalLineStatusTrackerImpl oldTracker = getLineStatusTracker(document);
        if (oldTracker != null && provider != null && provider.isMyTracker(oldTracker)) {
            if (refreshExisting) {
                refreshTracker(oldTracker, provider);
            }
        }
        else {
            releaseTracker(document);
            if (provider != null) {
                installTracker(virtualFile, document, provider);
            }
        }
    }

    @RequiredUIAccess
    private @Nullable LocalLineStatusTrackerImpl installTracker(VirtualFile virtualFile,
                                                                Document document,
                                                                LocalLineStatusTrackerProvider provider) {
        myApplication.assertIsDispatchThread();

        if (myIsDisposed) {
            return null;
        }
        if (myTrackers.get(document) != null) {
            return null;
        }

        LocalLineStatusTrackerImpl tracker = createTrackerSafely(provider, virtualFile, document);
        if (tracker == null) {
            return null;
        }
        tracker.setMode(getTrackingMode());

        tracker.addListener(new MyTrackerStateListener(tracker));

        // The map gets the tracker before the registration, so [MyVirtualFileListener] sees each tracker that can have a registration.
        TrackerData data = new TrackerData(tracker);
        TrackerData replacedData = myTrackers.putIfAbsent(document, data);
        LOG.assertTrue(replacedData == null);

        registerTrackerInCLM(tracker);

        if (myTrackers.get(document) != data) {
            // [MyVirtualFileListener] or [dispose] removed the tracker before the registration. The remover releases it.
            unregisterTrackerInCLM(tracker);
            return null;
        }

        if (myIsDisposed) {
            // [dispose] can miss a tracker that the UI thread adds at the same time.
            if (myTrackers.remove(document, data)) {
                unregisterTrackerInCLM(tracker);
                tracker.release();
            }
            return null;
        }

        refreshTracker(tracker, provider);
        data.isAnnounced = true;
        publisher().onTrackerAdded(tracker);

        if (myClmFreezeCounter > 0) {
            tracker.freeze();
        }

        log("Tracker installed", virtualFile);
        return tracker;
    }

    private @Nullable LocalLineStatusTrackerProvider getTrackerProvider(VirtualFile virtualFile, Document document) {
        if (!canCreateTrackerFor(virtualFile, document)) {
            return null;
        }

        LocalLineStatusTrackerProvider extensionProvider = myProject.getExtensionPoint(LocalLineStatusTrackerProvider.class)
            .findFirstSafe(it -> it.isTrackedFile(virtualFile));
        if (extensionProvider != null) {
            return extensionProvider;
        }
        for (LocalLineStatusTrackerProvider provider : List.of(myChangelistsProvider, myDefaultProvider)) {
            if (provider.isTrackedFile(virtualFile)) {
                return provider;
            }
        }
        return null;
    }

    /**
     * Logs an exception of the [provider]. The file then gets no tracker.
     */
    @RequiredUIAccess
    private @Nullable LocalLineStatusTrackerImpl createTrackerSafely(LocalLineStatusTrackerProvider provider,
                                                                     VirtualFile virtualFile,
                                                                     Document document) {
        try {
            return provider.createTracker(virtualFile, document);
        }
        catch (Throwable e) {
            LOG.error(provider.getClass().getName() + " failed to create a tracker for " + virtualFile, e);
            return null;
        }
    }

    @RequiredUIAccess
    private void releaseTracker(Document document) {
        TrackerData data = detachTracker(document);
        if (data == null) {
            return;
        }
        disposeTracker(data);
    }

    /**
     * First phase of [releaseTracker]: stop tracking the document. Can be called from any thread.
     * Must be followed by [disposeTracker].
     */
    private @Nullable TrackerData detachTracker(Document document) {
        TrackerData data = myTrackers.remove(document);
        if (data == null) {
            return null;
        }
        unregisterTrackerInCLM(data.tracker);
        return data;
    }

    /**
     * Second phase of [releaseTracker]: notify listeners and release the tracker.
     */
    @RequiredUIAccess
    private void disposeTracker(TrackerData data) {
        if (data.isAnnounced && !myProject.isDisposed()) {
            publisher().onTrackerRemoved(data.tracker);
        }
        data.tracker.release();

        log("Tracker released", data.tracker.getVirtualFile());
    }

    private void updatePartialChangeListsAvailability() {
        myPartialChangeListsEnabled = VcsApplicationSettings.getInstance().getState().ENABLE_PARTIAL_CHANGELISTS &&
            ChangeListManager.getInstance(myProject).areChangeListsEnabled();
    }

    @RequiredUIAccess
    private void updateTrackingSettings() {
        if (myIsDisposed) {
            return;
        }
        LocalLineStatusTrackerImpl.Mode mode = getTrackingMode();
        for (TrackerData data : myTrackers.values()) {
            data.tracker.setMode(mode);
        }

        onEverythingChanged();
    }

    private static LocalLineStatusTrackerImpl.Mode getTrackingMode() {
        VcsApplicationSettings vcsApplicationSettings = VcsApplicationSettings.getInstance();
        if (!vcsApplicationSettings.getState().SHOW_LST_GUTTER_MARKERS) {
            return LocalLineStatusTrackerImpl.Mode.SILENT;
        }
        return vcsApplicationSettings.getState().SHOW_WHITESPACES_IN_LST
            ? LocalLineStatusTrackerImpl.Mode.SMART
            : LocalLineStatusTrackerImpl.Mode.DEFAULT;
    }

    @RequiredUIAccess
    private void refreshTracker(LocalLineStatusTrackerImpl tracker, LocalLineStatusTrackerProvider provider) {
        if (myIsDisposed) {
            return;
        }
        if (!(provider instanceof LineStatusTrackerContentLoader loader)) {
            return;
        }
        myLoader.scheduleRefresh(new RefreshRequest(tracker.getDocument(), tracker.getVirtualFile(), loader));

        log("Refresh queued", tracker.getVirtualFile());
    }

    private class MyBaseRevisionLoader extends SingleThreadLoader<RefreshRequest, RefreshData> {
        MyBaseRevisionLoader() {
            super(myApplication);
        }

        boolean hasRequestFor(Document document) {
            return hasRequest(it -> it.document() == document);
        }

        @Override
        protected Result<RefreshData> loadRequest(RefreshRequest request) {
            if (myIsDisposed) {
                return Result.canceled();
            }
            Document document = request.document();
            VirtualFile virtualFile = request.virtualFile();
            LineStatusTrackerContentLoader loader = request.loader();

            log("Loading started", virtualFile);

            if (!virtualFile.isValid()) {
                log("Loading error: virtual file is not valid", virtualFile);
                return Result.error();
            }

            if (!canCreateTrackerFor(virtualFile, document) || !loader.isTrackedFile(virtualFile)) {
                log("Loading error: virtual file is not a tracked file", virtualFile);
                return Result.error();
            }

            LineStatusTrackerContentLoader.ContentInfo newContentInfo = loader.getContentInfo(virtualFile);
            if (newContentInfo == null) {
                log("Loading error: base revision not found", virtualFile);
                return Result.error();
            }

            TrackerData data = myTrackers.get(document);
            if (data == null) {
                log("Loading cancelled: tracker not found", virtualFile);
                return Result.canceled();
            }

            if (!loader.shouldBeUpdated(data.contentInfo, newContentInfo)) {
                log("Loading cancelled: no need to update", virtualFile);
                return Result.canceled();
            }

            LineStatusTrackerContentLoader.TrackerContent content = loader.loadContent(newContentInfo);
            if (content == null) {
                log("Loading error: provider failure", virtualFile);
                return Result.error();
            }

            log("Loading successful", virtualFile);
            return Result.success(new RefreshData(content, newContentInfo));
        }

        @Override
        @RequiredUIAccess
        protected void handleResult(RefreshRequest request, Result<RefreshData> result) {
            Document document = request.document();
            switch (result.kind()) {
                case CANCELED -> handleCanceled(document);
                case ERROR -> handleError(request, document);
                case SUCCESS -> handleSuccess(request, document, Objects.requireNonNull(result.data()));
            }

            checkIfTrackerCanBeReleased(document);
        }

        @RequiredUIAccess
        private void handleCanceled(Document document) {
            restorePendingTrackerState(document);
        }

        @RequiredUIAccess
        private void handleError(RefreshRequest request, Document document) {
            LineStatusTrackerContentLoader loader = request.loader();
            TrackerData data = myTrackers.get(document);
            if (data == null) {
                return;
            }
            LocalLineStatusTrackerImpl tracker = data.tracker;

            if (loader.isMyTracker(tracker)) {
                loader.handleLoadingError(tracker);
            }
            data.contentInfo = null;
        }

        @RequiredUIAccess
        private void handleSuccess(RefreshRequest request, Document document, RefreshData refreshData) {
            VirtualFile virtualFile = request.virtualFile();

            LineStatusTrackerContentLoader loader = request.loader();

            TrackerData data = myTrackers.get(document);
            if (data == null) {
                log("Loading finished: tracker already released", virtualFile);
                return;
            }

            LocalLineStatusTrackerImpl tracker = data.tracker;
            if (!loader.isMyTracker(tracker)) {
                log("Loading finished: wrong tracker. tracker: " + tracker + ", loader: " + loader, virtualFile);
                return;
            }

            if (!loader.shouldBeUpdated(data.contentInfo, refreshData.contentInfo())) {
                log("Loading finished: no need to update", virtualFile);
                return;
            }

            data.contentInfo = refreshData.contentInfo();

            log("Loading finished: applying content", virtualFile);
            loader.setLoadedContent(tracker, refreshData.content());
            log("Loading finished: success", virtualFile);

            restorePendingTrackerState(document);
        }

        @RequiredUIAccess
        private void restorePendingTrackerState(Document document) {
            if (getLineStatusTracker(document) instanceof ChangelistsLocalLineStatusTracker tracker) {
                VirtualFile virtualFile = tracker.getVirtualFile();

                ChangelistsLocalLineStatusTracker.State state = myFileStatesAwaitingRefresh.remove(virtualFile);
                if (state == null) {
                    return;
                }

                boolean success = tracker.restoreState(state);
                log("Pending state restored. success - " + success, virtualFile);
            }
        }
    }

    /**
     * We can speed up initial content loading if it was already loaded by someone.
     * We do not set 'contentInfo' here to ensure, that following refresh will fix potential inconsistency.
     */
    @RequiredUIAccess
    public void offerTrackerContent(Document document, CharSequence text) {
        try {
            TrackerData data = myTrackers.get(document);
            if (data == null || data.contentInfo != null) {
                return;
            }

            data.tracker.setBaseRevision(text);
            log("Offered content", data.tracker.getVirtualFile());
        }
        catch (Throwable e) {
            LOG.error(e);
        }
    }

    private void runInEdt(@RequiredUIAccess Runnable task) {
        if (myApplication.isDispatchThread()) {
            task.run();
        }
        else {
            myApplication.invokeLater(task, ModalityState.any(), () -> myIsDisposed || myProject.isDisposed());
        }
    }

    private class MyFileStatusListener implements FileStatusListener {
        @Override
        public void fileStatusesChanged() {
            runInEdt(LineStatusTrackerManager.this::onEverythingChanged);
        }

        @Override
        public void fileStatusChanged(VirtualFile virtualFile) {
            runInEdt(() -> onFileChanged(virtualFile));
        }
    }

    private class MyEditorFactoryListener implements EditorFactoryListener {
        @RequiredUIAccess
        void install(Disposable disposable) {
            EditorFactory editorFactory = EditorFactory.getInstance();
            for (Editor editor : editorFactory.getAllEditors()) {
                if (isTrackedEditor(editor)) {
                    requestTrackerFor(editor.getDocument(), new EditorRequester(editor));
                }
            }
            editorFactory.addEditorFactoryListener(this, disposable);
        }

        @Override
        public void editorCreated(EditorFactoryEvent event) {
            // An editor may be created where locks are prohibited, while a tracker provider or a file status provider may take a lock.
            Editor editor = event.getEditor();
            myApplication.invokeLater(() -> {
                if (isTrackedEditor(editor)) {
                    requestTrackerFor(editor.getDocument(), new EditorRequester(editor));
                }
            }, ModalityState.any(), () -> myIsDisposed || myProject.isDisposed());
        }

        @Override
        public void editorReleased(EditorFactoryEvent event) {
            Editor editor = event.getEditor();
            // Editor.isDisposed stays false until each listener gets this event.
            editor.putUserData(EDITOR_RELEASED_KEY, true);

            // The file of the document can be gone by now, so the release does not check isTrackedEditor.
            Document document = editor.getDocument();
            EditorRequester requester = new EditorRequester(editor);
            Map<Object, Integer> multiset = myForcedDocuments.get(document);
            if (multiset != null && multiset.containsKey(requester)) {
                releaseTrackerFor(document, requester);
            }
        }

        private boolean isTrackedEditor(Editor editor) {
            // can't filter out "!isInLocalFileSystem" files, custom VcsBaseContentProvider can handle them
            // check for isDisposed - light project in tests
            return !myProject.isDisposed() && !editor.isDisposed() && editor.getUserData(EDITOR_RELEASED_KEY) != Boolean.TRUE &&
                (editor.getProject() == null || editor.getProject() == myProject) &&
                FileDocumentManager.getInstance().getFile(editor.getDocument()) != null;
        }
    }

    /**
     * The requester of [MyEditorFactoryListener] for [editor]. No external requester is equal to it.
     */
    private record EditorRequester(Editor editor) {
    }

    private class MyVirtualFileListener implements BulkFileListener {
        @Override
        public void before(List<? extends VFileEvent> events) {
            List<TrackerData> trackersToRelease = new ArrayList<>();
            for (VFileEvent event : events) {
                if (event instanceof VFileDeleteEvent deleteEvent) {
                    handleFileDeletion(deleteEvent.getFile(), trackersToRelease);
                }
            }

            if (!trackersToRelease.isEmpty()) {
                myApplication.invokeLater(() -> trackersToRelease.forEach(LineStatusTrackerManager.this::disposeTracker));
            }
        }

        @Override
        public void after(List<? extends VFileEvent> events) {
            List<VirtualFile> filesToRefresh = new ArrayList<>();
            for (VFileEvent event : events) {
                if (event instanceof VFilePropertyChangeEvent propertyEvent) {
                    if (VirtualFile.PROP_ENCODING.equals(propertyEvent.getPropertyName())) {
                        filesToRefresh.add(propertyEvent.getFile());
                    }
                    else if (propertyEvent.isRename()) {
                        handleFileMovement(propertyEvent.getFile());
                    }
                }
                else if (event instanceof VFileMoveEvent moveEvent) {
                    handleFileMovement(moveEvent.getFile());
                }
            }

            if (!filesToRefresh.isEmpty()) {
                myApplication.invokeLater(() -> {
                    for (VirtualFile file : filesToRefresh) {
                        onFileChanged(file);
                    }
                });
            }
        }

        private void handleFileMovement(VirtualFile file) {
            if (!myPartialChangeListsEnabled) {
                return;
            }

            forEachTrackerUnder(file, data -> reregisterTrackerInCLM(data.tracker));
        }

        private void handleFileDeletion(VirtualFile file, List<TrackerData> trackersToRelease) {
            if (!myPartialChangeListsEnabled) {
                return;
            }

            forEachTrackerUnder(file, data -> {
                TrackerData detached = detachTracker(data.tracker.getDocument());
                if (detached != null) {
                    trackersToRelease.add(detached);
                }
            });
        }

        private void forEachTrackerUnder(VirtualFile file, Consumer<TrackerData> action) {
            if (file.isDirectory()) {
                List<TrackerData> affected = new ArrayList<>();
                for (TrackerData data : myTrackers.values()) {
                    if (VirtualFileUtil.isAncestor(file, data.tracker.getVirtualFile(), false)) {
                        affected.add(data);
                    }
                }
                for (TrackerData data : affected) {
                    action.accept(data);
                }
            }
            else {
                Document document = FileDocumentManager.getInstance().getCachedDocument(file);
                if (document == null) {
                    return;
                }
                TrackerData data = myTrackers.get(document);
                if (data == null) {
                    return;
                }

                action.accept(data);
            }
        }
    }

    private class MyDocumentListener implements DocumentListener {
        @Override
        public void documentChanged(DocumentEvent event) {
            if (!myApplication.isDispatchThread()) {
                return; // disable for documents forUseInNonAWTThread
            }
            ensureTrackerOnDocumentEvent(event);
        }
    }

    @RequiredUIAccess
    private void ensureTrackerOnDocumentEvent(DocumentEvent event) {
        if (!myPartialChangeListsEnabled || myProject.isDisposed()) {
            return;
        }

        Document document = event.getDocument();

        VirtualFile virtualFile = FileDocumentManager.getInstance().getFile(document);
        if (virtualFile == null) {
            return;
        }
        if (!virtualFile.isInLocalFileSystem()) {
            return;
        }
        if (myDocumentsInDefaultChangeList.contains(virtualFile)) {
            return;
        }

        if (getLineStatusTracker(document) != null) {
            return;
        }

        LocalChangeList changeList = ChangeListManager.getInstance(myProject).getChangeList(virtualFile);
        boolean inAnotherChangelist = changeList != null && !ActiveChangeListTracker.getInstance(myProject).isActiveChangeList(changeList);
        if (inAnotherChangelist) {
            LocalLineStatusTrackerProvider provider = getTrackerProvider(virtualFile, document);
            if (provider != myChangelistsProvider) {
                return;
            }

            log("Tracker install from DocumentListener: ", virtualFile);

            LocalLineStatusTrackerImpl tracker = installTracker(virtualFile, document, provider);
            if (tracker instanceof ChangelistsLocalLineStatusTracker partialTracker) {
                partialTracker.replayChangesFromDocumentEvents(List.of(event));
            }
        }
        else {
            myDocumentsInDefaultChangeList.add(virtualFile);
        }
    }

    private class MyTrackerStateListener implements LineStatusTrackerListener {
        private final LocalLineStatusTrackerImpl myTracker;

        MyTrackerStateListener(LocalLineStatusTrackerImpl tracker) {
            myTracker = tracker;
        }

        @Override
        public void onBecomingValid() {
            publisher().onTrackerBecomeValid(myTracker);
        }
    }

    private class MyWriteActionListener implements ApplicationListener {
        @Override
        public void writeActionFinished(Object action) {
            // The write lock is still held here, so the next write action cannot see an old answer.
            myDocumentsInDefaultChangeList.clear();
        }

        @Override
        public void afterWriteActionFinished(Object action) {
            // The event comes on the thread of the write action. For a background write action, this is not the UI thread.
            runInEdt(LineStatusTrackerManager.this::releaseUnneededTrackers);
        }
    }

    @RequiredUIAccess
    private void releaseUnneededTrackers() {
        List<Document> documents = new ArrayList<>();
        for (TrackerData data : myTrackers.values()) {
            documents.add(data.tracker.getDocument());
        }
        for (Document document : documents) {
            checkIfTrackerCanBeReleased(document);
        }
    }

    private class MyLineStatusTrackerSettingListener implements LineStatusTrackerSettingListener {
        @Override
        public void settingsUpdated() {
            updatePartialChangeListsAvailability();
            runInEdt(LineStatusTrackerManager.this::updateTrackingSettings);
        }
    }

    private class MyChangeListListener implements ChangeListListener {
        @Override
        public void defaultListChanged(ChangeList oldDefaultList, ChangeList newDefaultList) {
            runInEdt(() -> {
                if (myProject.isDisposed()) {
                    return;
                }

                expireInactiveRangesDamagedNotifications();

                for (TrackerData data : myTrackers.values()) {
                    data.tracker.updateHighlighters();
                }
            });
        }
    }

    private class MyCommandListener implements CommandListener {
        @Override
        public void commandFinished(CommandEvent event) {
            if (!myPartialChangeListsEnabled) {
                return;
            }

            if (!CommandProcessor.getInstance().hasCurrentCommand() &&
                !myFilesWithDamagedInactiveRanges.isEmpty()) {
                showInactiveRangesDamagedNotification();
            }
        }
    }

    private class MyFreezeListener implements VcsFreezingProcessListener {
        @Override
        @RequiredUIAccess
        public void onFreeze() {
            if (myClmFreezeCounter == 0) {
                for (TrackerData data : myTrackers.values()) {
                    try {
                        data.tracker.freeze();
                    }
                    catch (Throwable e) {
                        LOG.error(e);
                    }
                }
            }
            myClmFreezeCounter++;
        }

        @Override
        @RequiredUIAccess
        public void onUnfreeze() {
            myClmFreezeCounter--;
            if (myClmFreezeCounter == 0) {
                for (TrackerData data : myTrackers.values()) {
                    try {
                        data.tracker.unfreeze();
                    }
                    catch (Throwable e) {
                        LOG.error(e);
                    }
                }
            }
        }
    }

    private class MyDocumentBulkUpdateListener implements DocumentBulkUpdateListener {
        @Override
        public void updateStarted(Document doc) {
            LocalLineStatusTrackerImpl tracker = getLineStatusTracker(doc);
            if (tracker != null) {
                tracker.startBulkUpdate();
            }
        }

        @Override
        public void updateFinished(Document doc) {
            LocalLineStatusTrackerImpl tracker = getLineStatusTracker(doc);
            if (tracker != null) {
                tracker.finishBulkUpdate();
            }
        }
    }

    private static class TrackerData {
        final LocalLineStatusTrackerImpl tracker;

        /**
         * The UI thread writes the field. The loader thread reads it.
         */
        volatile LineStatusTrackerContentLoader.@Nullable ContentInfo contentInfo;

        /**
         * True after [installTracker] publishes [onTrackerAdded]. Only then [disposeTracker] publishes [onTrackerRemoved].
         * The UI thread reads and writes the field.
         */
        boolean isAnnounced = false;

        TrackerData(LocalLineStatusTrackerImpl tracker) {
            this.tracker = tracker;
        }
    }

    private record RefreshRequest(Document document, VirtualFile virtualFile, LineStatusTrackerContentLoader loader) {
        @Override
        public boolean equals(Object other) {
            return other instanceof RefreshRequest request && document == request.document;
        }

        @Override
        public int hashCode() {
            return document.hashCode();
        }

        @Override
        public String toString() {
            VirtualFile file = FileDocumentManager.getInstance().getFile(document);
            return "RefreshRequest: " + (file != null ? file.getPath() : "unknown");
        }
    }

    private record RefreshData(LineStatusTrackerContentLoader.TrackerContent content,
                               LineStatusTrackerContentLoader.ContentInfo contentInfo) {
    }


    private static void log(String message, @Nullable VirtualFile file) {
        if (LOG.isDebugEnabled()) {
            if (file != null) {
                LOG.debug(message + "; file: " + file.getPath());
            }
            else {
                LOG.debug(message);
            }
        }
    }

    private static void warn(String message, @Nullable Document document) {
        VirtualFile file = document != null ? FileDocumentManager.getInstance().getFile(document) : null;
        if (file != null) {
            LOG.warn(message + "; file: " + file.getPath());
        }
        else {
            LOG.warn(message);
        }
    }


    @RequiredUIAccess
    public void resetExcludedFromCommitMarkers() {
        List<Document> documents = new ArrayList<>();

        for (TrackerData data : myTrackers.values()) {
            if (data.tracker instanceof ChangelistsLocalLineStatusTracker tracker) {
                tracker.resetExcludedFromCommitMarkers();
                documents.add(tracker.getDocument());
            }
        }

        for (Document document : documents) {
            checkIfTrackerCanBeReleased(document);
        }
    }


    List<ChangelistsLocalLineStatusTracker.FullState> collectPartiallyChangedFilesStates() {
        List<ChangelistsLocalLineStatusTracker.FullState> result = new ArrayList<>();
        for (TrackerData data : myTrackers.values()) {
            if (data.tracker instanceof ChangelistsLocalLineStatusTracker tracker) {
                boolean hasPartialChanges = tracker.getAffectedChangeListsIds().size() > 1;
                if (hasPartialChanges) {
                    result.add(tracker.storeTrackerState());
                }
            }
        }
        return result;
    }


    @RequiredUIAccess
    void restoreTrackersForPartiallyChangedFiles(List<? extends ChangelistsLocalLineStatusTracker.State> trackerStates) {
        if (myIsDisposed) {
            return;
        }
        for (ChangelistsLocalLineStatusTracker.State state : trackerStates) {
            VirtualFile virtualFile = state.virtualFile();
            Document document = myApplication.runReadAction((Supplier<@Nullable Document>) () -> FileDocumentManager.getInstance().getDocument(virtualFile));
            if (document == null) {
                continue;
            }

            LocalLineStatusTrackerProvider provider = getTrackerProvider(virtualFile, document);
            if (provider != myChangelistsProvider) {
                continue;
            }

            switchTracker(virtualFile, document, false);

            if (!(getLineStatusTracker(document) instanceof ChangelistsLocalLineStatusTracker tracker)) {
                continue;
            }

            boolean isLoading = myLoader.hasRequestFor(document);
            if (isLoading) {
                myFileStatesAwaitingRefresh.put(state.virtualFile(), state);
                log("State restoration scheduled", virtualFile);
            }
            else {
                boolean success = tracker.restoreState(state);
                log("State restored. success - " + success, virtualFile);
            }
        }

        myLoader.addAfterUpdateRunnable(() -> {
            log("State restoration finished", null);
            myFileStatesAwaitingRefresh.clear();
        });

        onEverythingChanged();
    }


    @RequiredUIAccess
    void notifyInactiveRangesDamaged(VirtualFile virtualFile) {
        if (myFilesWithDamagedInactiveRanges.contains(virtualFile) ||
            virtualFile.equals(FileEditorManager.getInstance(myProject).getCurrentFile())) {
            return;
        }
        myFilesWithDamagedInactiveRanges.add(virtualFile);
    }

    @RequiredUIAccess
    private void showInactiveRangesDamagedNotification() {
        InactiveRangesDamagedNotification lastNotification = myInactiveRangesDamagedNotification;
        if (lastNotification != null && !lastNotification.notification().isExpired()) {
            myFilesWithDamagedInactiveRanges.addAll(lastNotification.virtualFiles());
        }

        expireLastNotification();

        Set<VirtualFile> files = Set.copyOf(myFilesWithDamagedInactiveRanges);
        myFilesWithDamagedInactiveRanges.clear();

        Notification notification = NotificationService.getInstance()
            .newInfo(VcsNotifier.STANDARD_NOTIFICATION)
            .content(VcsLocalize.lstInactiveRangesDamagedNotification())
            .addClosingAction(VcsLocalize.actionNotificationactionInactiverangesdamagednotificationTextViewChanges(), () -> {
                LocalChangeList defaultList = ChangeListManager.getInstance(myProject).getDefaultChangeList();
                for (Change change : defaultList.getChanges()) {
                    VirtualFile file = change.getVirtualFile();
                    if (file != null && files.contains(file)) {
                        ChangesViewManager.getInstance(myProject).selectFile(file);
                        break;
                    }
                }
            })
            .notifyAndGet(myProject);
        myInactiveRangesDamagedNotification = new InactiveRangesDamagedNotification(files, notification);
    }

    @RequiredUIAccess
    private void expireInactiveRangesDamagedNotifications() {
        myFilesWithDamagedInactiveRanges.clear();
        expireLastNotification();
    }

    private void expireLastNotification() {
        InactiveRangesDamagedNotification notification = myInactiveRangesDamagedNotification;
        myInactiveRangesDamagedNotification = null;
        if (notification != null) {
            notification.notification().expire();
        }
    }

    private record InactiveRangesDamagedNotification(Set<VirtualFile> virtualFiles, Notification notification) {
    }


    /**
     * Single threaded queue with the following properties:
     * - Ignores duplicated requests (the first queued is used).
     * - Allows to check whether request is scheduled or is waiting for completion.
     * - Notifies callbacks when queue is exhausted.
     */
    private abstract static class SingleThreadLoader<Request, T> {
        private static final Logger LOG = Logger.getInstance(SingleThreadLoader.class);

        private final Object LOCK = new Object();

        private final Application myApplication;

        private final ArrayDeque<Request> myTaskQueue = new ArrayDeque<>();
        private final Set<Request> myWaitingForRefresh = new HashSet<>();

        private final List<Runnable> myCallbacksWaitingUpdateCompletion = new ArrayList<>();

        private boolean myIsScheduled = false;
        private volatile boolean myIsDisposed = false;

        SingleThreadLoader(Application application) {
            myApplication = application;
        }

        protected abstract Result<T> loadRequest(Request request);

        @RequiredUIAccess
        protected abstract void handleResult(Request request, Result<T> result);

        @RequiredUIAccess
        void scheduleRefresh(Request request) {
            if (myIsDisposed) {
                return;
            }

            synchronized (LOCK) {
                if (myTaskQueue.contains(request)) {
                    return;
                }

                myTaskQueue.add(request);
                schedule();
            }
        }

        void dispose() {
            List<Runnable> callbacks = new ArrayList<>();
            synchronized (LOCK) {
                myIsDisposed = true;
                myTaskQueue.clear();
                myWaitingForRefresh.clear();

                callbacks.addAll(myCallbacksWaitingUpdateCompletion);
                myCallbacksWaitingUpdateCompletion.clear();
            }

            if (!callbacks.isEmpty()) {
                myApplication.invokeLater(() -> executeCallbacks(callbacks), ModalityState.any());
            }
        }

        protected boolean hasRequest(Predicate<Request> condition) {
            synchronized (LOCK) {
                return myTaskQueue.stream().anyMatch(condition) ||
                    myWaitingForRefresh.stream().anyMatch(condition);
            }
        }

        void addAfterUpdateRunnable(Runnable task) {
            boolean updateScheduled = putRunnableIfUpdateScheduled(task);
            if (updateScheduled) {
                return;
            }

            Runnable runnable = () -> {
                if (!putRunnableIfUpdateScheduled(task)) {
                    task.run();
                }
            };
            if (myApplication.isDispatchThread()) {
                runnable.run();
            }
            else {
                myApplication.invokeLater(runnable, ModalityState.any());
            }
        }

        private boolean putRunnableIfUpdateScheduled(Runnable task) {
            synchronized (LOCK) {
                if (myTaskQueue.isEmpty() && myWaitingForRefresh.isEmpty()) {
                    return false;
                }
                myCallbacksWaitingUpdateCompletion.add(task);
                return true;
            }
        }


        private void schedule() {
            if (myIsDisposed) {
                return;
            }

            synchronized (LOCK) {
                if (myIsScheduled || myTaskQueue.isEmpty()) {
                    return;
                }

                myIsScheduled = true;
                myApplication.executeOnPooledThread(this::handleRequests);
            }
        }

        private void handleRequests() {
            while (true) {
                Request request;
                synchronized (LOCK) {
                    request = myTaskQueue.poll();

                    if (myIsDisposed || request == null) {
                        myIsScheduled = false;
                        return;
                    }

                    myWaitingForRefresh.add(request);
                }

                handleSingleRequest(request);
            }
        }

        private void handleSingleRequest(Request request) {
            Result<T> result;
            try {
                result = loadRequest(request);
            }
            catch (Throwable e) {
                LOG.error(e);
                result = Result.error();
            }

            Result<T> finalResult = result;
            myApplication.invokeLater(() -> {
                try {
                    synchronized (LOCK) {
                        myWaitingForRefresh.remove(request);
                    }

                    handleResult(request, finalResult);
                }
                finally {
                    notifyTrackerRefreshed();
                }
            }, ModalityState.any());
        }

        @RequiredUIAccess
        private void notifyTrackerRefreshed() {
            if (myIsDisposed) {
                return;
            }

            List<Runnable> callbacks = new ArrayList<>();
            synchronized (LOCK) {
                if (myTaskQueue.isEmpty() && myWaitingForRefresh.isEmpty()) {
                    callbacks.addAll(myCallbacksWaitingUpdateCompletion);
                    myCallbacksWaitingUpdateCompletion.clear();
                }
            }

            executeCallbacks(callbacks);
        }

        @RequiredUIAccess
        private static void executeCallbacks(List<Runnable> callbacks) {
            for (Runnable callback : callbacks) {
                try {
                    callback.run();
                }
                catch (Throwable e) {
                    LOG.error(e);
                }
            }
        }
    }

    private enum ResultKind {
        SUCCESS,
        CANCELED,
        ERROR
    }

    private record Result<T>(ResultKind kind, @Nullable T data) {
        static <T> Result<T> success(T data) {
            return new Result<>(ResultKind.SUCCESS, data);
        }

        static <T> Result<T> canceled() {
            return new Result<>(ResultKind.CANCELED, null);
        }

        static <T> Result<T> error() {
            return new Result<>(ResultKind.ERROR, null);
        }
    }

    private class ChangelistsLocalStatusTrackerProvider extends BaseRevisionStatusTrackerContentLoader {
        @Override
        public boolean isTrackedFile(VirtualFile file) {
            if (!arePartialChangelistsEnabled(file)) {
                return false;
            }
            if (!super.isTrackedFile(file)) {
                return false;
            }

            FileStatus status = FileStatusManager.getInstance(myProject).getStatus(file);
            if (status != FileStatus.MODIFIED &&
                status != ChangelistConflictFileStatusProvider.MODIFIED_OUTSIDE &&
                status != FileStatus.NOT_CHANGED) {
                return false;
            }

            Change change = ChangeListManager.getInstance(myProject).getChange(file);
            return change == null ||
                change.getClass() == Change.class &&
                    (change.getType() == Change.Type.MODIFICATION || change.getType() == Change.Type.MOVED) &&
                    change.getAfterRevision() instanceof CurrentContentRevision;
        }

        @Override
        public boolean isMyTracker(LocalLineStatusTrackerImpl tracker) {
            return tracker instanceof ChangelistsLocalLineStatusTracker;
        }

        @Override
        @RequiredUIAccess
        public LocalLineStatusTrackerImpl createTracker(VirtualFile file, Document document) {
            return ChangelistsLocalLineStatusTracker.createTracker(myProject, document, file);
        }
    }

    private class DefaultLocalStatusTrackerProvider extends BaseRevisionStatusTrackerContentLoader {
        @Override
        public boolean isTrackedFile(VirtualFile file) {
            VirtualFile vcsFile = VcsUtil.resolveSymlinkIfNeeded(myProject, file);
            return super.isTrackedFile(vcsFile);
        }

        @Override
        public LineStatusTrackerContentLoader.@Nullable ContentInfo getContentInfo(VirtualFile file) {
            VirtualFile vcsFile = VcsUtil.resolveSymlinkIfNeeded(myProject, file);
            return super.getContentInfo(vcsFile);
        }

        @Override
        public boolean isMyTracker(LocalLineStatusTrackerImpl tracker) {
            return tracker instanceof SimpleLocalLineStatusTracker;
        }

        @Override
        @RequiredUIAccess
        public LocalLineStatusTrackerImpl createTracker(VirtualFile file, Document document) {
            return SimpleLocalLineStatusTracker.createTracker(myProject, document, file);
        }
    }

    private abstract class BaseRevisionStatusTrackerContentLoader implements LineStatusTrackerContentLoader {
        @Override
        public boolean isTrackedFile(VirtualFile file) {
            if (!myStatusProvider.isSupported(file)) {
                return false;
            }
            FileStatus status = FileStatusManager.getInstance(myProject).getStatus(file);
            return status != FileStatus.ADDED &&
                status != FileStatus.DELETED &&
                status != FileStatus.UNKNOWN &&
                status != FileStatus.IGNORED;
        }

        @Override
        public LineStatusTrackerContentLoader.@Nullable ContentInfo getContentInfo(VirtualFile file) {
            VcsBaseContentProvider.BaseContent baseContent = myStatusProvider.getBaseRevision(file);
            if (baseContent == null) {
                return null;
            }
            return new BaseRevisionContentInfo(baseContent, file.getCharset());
        }

        @Override
        public boolean shouldBeUpdated(LineStatusTrackerContentLoader.@Nullable ContentInfo oldInfo,
                                       LineStatusTrackerContentLoader.ContentInfo newInfo) {
            BaseRevisionContentInfo newBaseInfo = (BaseRevisionContentInfo) newInfo;
            return !(oldInfo instanceof BaseRevisionContentInfo oldBaseInfo) ||
                !oldBaseInfo.baseContent().getRevisionNumber().equals(newBaseInfo.baseContent().getRevisionNumber()) ||
                oldBaseInfo.baseContent().getRevisionNumber().equals(VcsRevisionNumber.NULL) ||
                !oldBaseInfo.charset().equals(newBaseInfo.charset());
        }

        @Override
        public LineStatusTrackerContentLoader.@Nullable TrackerContent loadContent(LineStatusTrackerContentLoader.ContentInfo info) {
            BaseRevisionContentInfo baseInfo = (BaseRevisionContentInfo) info;
            String lastUpToDateContent = baseInfo.baseContent().loadContent();
            if (lastUpToDateContent == null) {
                return null;
            }
            String correctedText = StringUtil.convertLineSeparators(lastUpToDateContent);
            return new BaseRevisionContent(correctedText);
        }

        @Override
        @RequiredUIAccess
        public void setLoadedContent(LocalLineStatusTrackerImpl tracker, LineStatusTrackerContentLoader.TrackerContent content) {
            tracker.setBaseRevision(((BaseRevisionContent) content).text());
        }

        @Override
        public void handleLoadingError(LocalLineStatusTrackerImpl tracker) {
            tracker.dropBaseRevision();
        }
    }

    private record BaseRevisionContentInfo(VcsBaseContentProvider.BaseContent baseContent, Charset charset)
        implements LineStatusTrackerContentLoader.ContentInfo {
    }

    private record BaseRevisionContent(CharSequence text) implements LineStatusTrackerContentLoader.TrackerContent {
    }
}
