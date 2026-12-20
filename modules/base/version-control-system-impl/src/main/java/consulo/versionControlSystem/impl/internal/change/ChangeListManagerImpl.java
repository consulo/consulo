/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.versionControlSystem.impl.internal.change;

import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.application.internal.BackgroundTaskUtil;
import consulo.application.internal.ProgressIndicatorUtils;
import consulo.application.progress.EmptyProgressIndicator;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.progress.Task;
import consulo.application.util.Semaphore;
import consulo.component.ProcessCanceledException;
import consulo.component.messagebus.MessageBusConnection;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.FileDocumentManager;
import consulo.fileEditor.EditorNotifications;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.event.ProjectManagerListener;
import consulo.project.startup.StartupManager;
import consulo.project.ui.notification.NotificationType;
import consulo.proxy.EventDispatcher;
import consulo.ui.ModalityState;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.Messages;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.MultiMap;
import consulo.util.lang.Couple;
import consulo.util.lang.ExceptionUtil;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ThreeState;
import consulo.util.lang.ref.SimpleReference;
import consulo.versionControlSystem.*;
import consulo.versionControlSystem.change.*;
import consulo.versionControlSystem.checkin.CheckinEnvironment;
import consulo.versionControlSystem.impl.internal.AbstractVcsHelperImpl;
import consulo.versionControlSystem.impl.internal.ProjectLevelVcsManagerImpl;
import consulo.versionControlSystem.impl.internal.change.action.ChangeListRemoveConfirmation;
import consulo.versionControlSystem.impl.internal.change.conflict.ChangelistConflictTracker;
import consulo.versionControlSystem.impl.internal.change.ui.ChangeListDeltaListener;
import consulo.versionControlSystem.impl.internal.change.ui.awt.CommitHelper;
import consulo.versionControlSystem.internal.ChangeListManagerEx;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.root.VcsRoot;
import consulo.versionControlSystem.ui.VcsBalloonProblemNotifier;
import consulo.versionControlSystem.util.VcsRootIterator;
import consulo.versionControlSystem.util.VcsUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileManager;
import consulo.virtualFileSystem.status.FileStatus;
import consulo.virtualFileSystem.status.FileStatusManager;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jdom.Element;
import org.jetbrains.annotations.TestOnly;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@State(name = "ChangeListManager", storages = @Storage(file = StoragePathMacros.WORKSPACE_FILE))
@Singleton
@ServiceImpl
public class ChangeListManagerImpl extends ChangeListManagerEx implements ChangeListOwner, Disposable, PersistentStateComponent<Element> {
    public static final Logger LOG = Logger.getInstance(ChangeListManagerImpl.class);

    private final Project myProject;
    private final VcsConfiguration myConfig;
    private final ChangesViewManager myChangesViewManager;
    private final FileStatusManager myFileStatusManager;
    private final UpdateRequestsQueue myUpdater;

    private final ChangeListsModifier myModifier;

    private FileHolderComposite myComposite;

    private final ChangeListWorker.Main myWorker;
    private VcsException myUpdateException;
    private @Nullable LocalizeValue myAdditionalInfo;

    private final EventDispatcher<ChangeListListener> myListeners = EventDispatcher.create(ChangeListListener.class);

    private final Object myDataLock = new Object();

    private final Disposable myUpdateDisposable = Disposable.newDisposable();

    private final List<CommitExecutor> myExecutors = new ArrayList<>();

    private volatile ProgressIndicator myUpdateChangesProgressIndicator = createProgressIndicator();

    private volatile boolean myShowLocalChangesInvalidated;

    private boolean myInitialUpdate = true;
    private final AtomicReference<String> myFreezeName;

    // notifies myListeners on the same thread that local changes update is done
    private final DelayedNotificator myDelayedNotificator;

    private final VcsListener myVcsListener = new VcsListener() {
        @Override
        public void directoryMappingChanged() {
            VcsDirtyScopeManager.getInstance(myProject).markEverythingDirty();
        }
    };
    private final ChangelistConflictTracker myConflictTracker;

    private final ChangeListScheduler myScheduler = new ChangeListScheduler(); // update thread

    private boolean myModalNotificationsBlocked;
    
    private final Collection<LocalChangeList> myListsToBeDeleted = new HashSet<>();

    public static ChangeListManagerImpl getInstanceImpl(Project project) {
        return (ChangeListManagerImpl) project.getInstance(ChangeListManager.class);
    }

    @Inject
    public ChangeListManagerImpl(
        Project project,
        VcsConfiguration config,
        ApplicationConcurrency applicationConcurrency,
        EditorNotifications editorNotifications,
        FileStatusManager fileStatusManager,
        FileDocumentManager fileDocumentManager,
        ChangesViewManager changesViewManager,
        StartupManager startupManager,
        ProjectLevelVcsManager projectLevelVcsManager
    ) {
        myProject = project;
        myConfig = config;
        myFreezeName = new AtomicReference<>(null);
        myAdditionalInfo = null;
        myChangesViewManager = changesViewManager;
        myFileStatusManager = fileStatusManager;
        myComposite = new FileHolderComposite(project);
        myUpdater = new UpdateRequestsQueue(myProject, projectLevelVcsManager, startupManager, myScheduler, this::updateImmediately);

        myDelayedNotificator = new DelayedNotificator(this, myListeners, myScheduler);
        myWorker = new ChangeListWorker.Main(myProject, myDelayedNotificator);
        myModifier = new ChangeListsModifier(myWorker, myDelayedNotificator);

        myConflictTracker = new ChangelistConflictTracker(project,
            this,
            myFileStatusManager,
            editorNotifications,
            applicationConcurrency,
            fileDocumentManager
        );

        myListeners.addListener(new ChangeListListener() {
            @Override
            public void defaultListChanged(ChangeList oldDefaultList, ChangeList newDefaultList, boolean automatic) {
                LocalChangeList oldList = (LocalChangeList) oldDefaultList;
                if (automatic || oldDefaultList == null || oldList.hasDefaultName() || oldDefaultList.equals(newDefaultList)) {
                    return;
                }

                scheduleAutomaticChangeListDeletionIfEmpty(oldList, config);
            }
        });

        myListeners.addListener(new ChangeListListener() {
            
            private ChangeListListener topic() {
                return myProject.getMessageBus().syncPublisher(ChangeListListener.class);
            }

            @Override
            public void changeListAdded(ChangeList list) {
                topic().changeListAdded(list);
            }

            @Override
            public void changesRemoved(Collection<Change> changes, ChangeList fromList) {
                topic().changesRemoved(changes, fromList);
            }

            @Override
            public void changesAdded(Collection<Change> changes, ChangeList toList) {
                topic().changesAdded(changes, toList);
            }

            @Override
            public void changeListRemoved(ChangeList list) {
                topic().changeListRemoved(list);
            }

            @Override
            public void changeListChanged(ChangeList list) {
                topic().changeListChanged(list);
            }

            @Override
            public void changeListDataChanged(ChangeList list) {
                topic().changeListDataChanged(list);
            }

            @Override
            public void changeListRenamed(ChangeList list, String oldName) {
                topic().changeListRenamed(list, oldName);
            }

            @Override
            public void changeListCommentChanged(ChangeList list, String oldComment) {
                topic().changeListCommentChanged(list, oldComment);
            }

            @Override
            public void changesMoved(Collection<Change> changes, ChangeList fromList, ChangeList toList) {
                topic().changesMoved(changes, fromList, toList);
            }

            @Override
            public void defaultListChanged(ChangeList oldDefaultList, ChangeList newDefaultList) {
                topic().defaultListChanged(oldDefaultList, newDefaultList);
            }

            @Override
            public void allChangeListsMappingsChanged() {
                topic().allChangeListsMappingsChanged();
            }

            @Override
            public void changeListAvailabilityChanged() {
                topic().changeListAvailabilityChanged();
            }

            @Override
            public void unchangedFileStatusChanged() {
                topic().unchangedFileStatusChanged();
            }

            @Override
            public void changeListUpdateDone() {
                topic().changeListUpdateDone();
            }
        });

        Disposer.register(this, myUpdateDisposable); // register defensively, in case "projectClosing" won't be called

        MessageBusConnection connection = project.getApplication().getMessageBus().connect(this);
        connection.subscribe(ProjectManagerListener.class, new ProjectManagerListener() {
            @Override
            public void projectClosing(Project project) {
                if (project == ChangeListManagerImpl.this.myProject) {
                    // Can't use Project disposable - it will be called after pending tasks are finished
                    Disposer.dispose(myUpdateDisposable);
                }
            }
        });
    }

    private void scheduleAutomaticChangeListDeletionIfEmpty(LocalChangeList oldList, VcsConfiguration config) {
        if (oldList.isReadOnly() || !oldList.getChanges().isEmpty()) {
            return;
        }

        invokeAfterUpdate(() -> {
            LocalChangeList actualList = getChangeList(oldList.getId());
            if (actualList == null) {
                return; // removed already
            }

            if (myModalNotificationsBlocked && config.REMOVE_EMPTY_INACTIVE_CHANGELISTS != VcsShowConfirmationOption.Value.DO_ACTION_SILENTLY) {
                myListsToBeDeleted.add(oldList);
            }
            else {
                deleteEmptyChangeLists(Collections.singletonList(actualList));
            }
        }, InvokeAfterUpdateMode.SILENT, null, null);
    }

    private void deleteEmptyChangeLists(Collection<LocalChangeList> lists) {
        if (lists.isEmpty() || myConfig.REMOVE_EMPTY_INACTIVE_CHANGELISTS == VcsShowConfirmationOption.Value.DO_NOTHING_SILENTLY) {
            return;
        }

        ChangeListRemoveConfirmation.processLists(myProject, false, lists, new ChangeListRemoveConfirmation() {
            @RequiredUIAccess
            @Override
            public boolean askIfShouldRemoveChangeLists(List<? extends LocalChangeList> toAsk) {
                return myConfig.REMOVE_EMPTY_INACTIVE_CHANGELISTS != VcsShowConfirmationOption.Value.SHOW_CONFIRMATION
                    || showRemoveEmptyChangeListsProposal(myConfig, toAsk);
            }
        });
    }

    /**
     * Shows the proposal to delete one or more changelists that were default and became empty.
     *
     * @return true if the changelists have to be deleted, false if not.
     */
    @RequiredUIAccess
    private boolean showRemoveEmptyChangeListsProposal(VcsConfiguration config, Collection<? extends LocalChangeList> lists) {
        if (lists.isEmpty()) {
            return false;
        }

        String question;
        if (lists.size() == 1) {
            question = String.format(
                "<html>The empty changelist '%s' is no longer active.<br>Do you want to remove it?</html>",
                StringUtil.first(lists.iterator().next().getName(), 30, true)
            );
        }
        else {
            question = String.format(
                "<html>Empty changelists<br/>%s are no longer active.<br>Do you want to remove them?</html>",
                StringUtil.join(
                    lists,
                    list -> StringUtil.first(list.getName(), 30, true),
                    "<br/>"
                )
            );
        }

        VcsConfirmationDialog dialog =
            new VcsConfirmationDialog(myProject, "Remove Empty Changelist", "Remove", "Cancel", new VcsShowConfirmationOption() {
                @Override
                public Value getValue() {
                    return config.REMOVE_EMPTY_INACTIVE_CHANGELISTS;
                }

                @Override
                public void setValue(Value value) {
                    config.REMOVE_EMPTY_INACTIVE_CHANGELISTS = value;
                }

                @Override
                public boolean isPersistent() {
                    return true;
                }
            }, question, "&Remember my choice");
        return dialog.showAndGet();
    }

    @Override
    @RequiredUIAccess
    public void blockModalNotifications() {
        myModalNotificationsBlocked = true;
    }

    @Override
    @RequiredUIAccess
    public void unblockModalNotifications() {
        myModalNotificationsBlocked = false;
        deleteEmptyChangeLists(myListsToBeDeleted);
        myListsToBeDeleted.clear();
    }

    public void projectOpened() {
        ProjectLevelVcsManager vcsManager = ProjectLevelVcsManager.getInstance(myProject);
        ((ProjectLevelVcsManagerImpl) vcsManager).addInitializationRequest(VcsInitObject.CHANGE_LIST_MANAGER, () -> {
            myUpdater.initialized();
            broadcastStateAfterLoad();
            myProject.getMessageBus().connect().subscribe(VcsMappingListener.class, myVcsListener);
            myProject.getMessageBus().connect().subscribe(VcsManagedFilesHolderListener.class, this::notifyUnchangedFileStatusChanged);
        });

        myConflictTracker.startTracking();
    }

    private void broadcastStateAfterLoad() {
        List<LocalChangeList> listCopy = getChangeListsCopy();
        if (!myProject.isDisposed()) {
            myProject.getMessageBus().syncPublisher(LocalChangeListsLoadedListener.class).processLoadedLists(listCopy);
        }
    }

    /**
     * Registers the {@code tracker} under the current path of the {@code file}.
     * <p>
     * The function reads the path under the data lock, and {@link #updateChangeTrackerPath} does the same.
     * A background write action can rename the file at the same moment. The later of the two calls then reads the new path.
     */
    public void registerChangeTracker(VirtualFile file, ChangeListWorker.PartialChangeTracker tracker) {
        executeUnderDataLock(() -> myWorker.registerChangeTracker(VcsUtil.getFilePath(file), tracker));
    }

    /**
     * Does nothing when the {@code tracker} is not registered.
     */
    public void unregisterChangeTracker(ChangeListWorker.PartialChangeTracker tracker) {
        executeUnderDataLock(() -> myWorker.unregisterChangeTracker(tracker));
    }

    /**
     * Moves the registration of the {@code tracker} to the current path of the {@code file}. Call it after a rename or a move of the file.
     * Does nothing when the {@code tracker} is not registered.
     */
    public void updateChangeTrackerPath(VirtualFile file, ChangeListWorker.PartialChangeTracker tracker) {
        executeUnderDataLock(() -> myWorker.changeTrackerPath(tracker, VcsUtil.getFilePath(file)));
    }

    /**
     * Runs {@code operation} under the data lock, without taking a read action.
     * <p>
     * To avoid deadlocks, the data lock must either be acquired inside a read action,
     * or no read/write action may be taken while it is held.
     */
    private <T extends @Nullable Object> T executeUnderDataLock(Supplier<T> operation) {
        synchronized (myDataLock) {
            return operation.get();
        }
    }

    private void executeUnderDataLock(Runnable operation) {
        synchronized (myDataLock) {
            operation.run();
        }
    }

    /**
     * Runs {@code operation} under a read action and the data lock, acquired in that order.
     *
     * @see #executeUnderDataLock(Supplier)
     */
    public <T extends @Nullable Object> T executeUnderReadActionDataLock(Supplier<T> operation) {
        return myProject.getApplication().runReadAction(() -> {
            synchronized (myDataLock) {
                return operation.get();
            }
        });
    }

    /**
     * Runs {@code operation} under a read action and the data lock, acquired in that order.
     *
     * @see #executeUnderDataLock(Supplier)
     */
    public void executeUnderReadActionDataLock(Runnable operation) {
        myProject.getApplication().runReadAction(() -> {
            synchronized (myDataLock) {
                operation.run();
            }
        });
    }

    @Override
    public void dispose() {
        synchronized (myDataLock) {
            myUpdateChangesProgressIndicator.cancel();
        }

        myUpdater.stop();
        myConflictTracker.stopTracking();
    }

    /**
     * update itself might produce actions done on AWT thread (invoked-after),
     * so waiting for its completion on AWT thread is not good runnable is invoked on AWT thread
     */
    @Override
    public void invokeAfterUpdate(
        Runnable afterUpdate,
        InvokeAfterUpdateMode mode,
        @Nullable String title,
        @Nullable ModalityState state
    ) {
        myUpdater.invokeAfterUpdate(afterUpdate, mode, title, null, state);
    }

    @Override
    public void invokeAfterUpdate(
        Runnable afterUpdate,
        InvokeAfterUpdateMode mode,
        String title,
        Consumer<VcsDirtyScopeManager> dirtyScopeManagerFiller,
        ModalityState state
    ) {
        myUpdater.invokeAfterUpdate(afterUpdate, mode, title, dirtyScopeManagerFiller, state);
    }

    @Override
    public void freeze(String reason) {
        myUpdater.setIgnoreBackgroundOperation(true);
        Semaphore sem = new Semaphore();
        sem.down();

        invokeAfterUpdate(
            () -> {
                myUpdater.setIgnoreBackgroundOperation(false);
                myUpdater.pause();
                myFreezeName.set(reason);
                sem.up();
            },
            InvokeAfterUpdateMode.SILENT_CALLBACK_POOLED,
            "",
            Application.get().getDefaultModalityState()
        );

        boolean free = false;
        while (!free) {
            ProgressIndicator pi = ProgressManager.getInstance().getProgressIndicator();
            if (pi != null) {
                pi.checkCanceled();
            }
            free = sem.waitFor(500);
        }
    }

    @Override
    public void letGo() {
        unfreeze();
    }

    @Override
    public void unfreeze() {
        myUpdater.go();
        myFreezeName.set(null);
    }

    @Override
    public String isFreezed() {
        return myFreezeName.get();
    }

    @Override
    public void scheduleUpdateImpl() {
        myUpdater.schedule();
    }

    @Override
    public void scheduleUpdate() {
        myUpdater.schedule();
    }

    @Override
    public void scheduleUpdate(boolean updateUnversionedFiles) {
        myUpdater.schedule();
    }

    private void filterOutIgnoredFiles(List<VcsDirtyScope> scopes) {
        Set<VirtualFile> refreshFiles = new HashSet<>();
        try {
            synchronized (myDataLock) {
                CompositeFilePathHolder.IgnoredFilesCompositeHolder fileHolder = myComposite.getIgnoredFileHolder();

                for (Iterator<VcsDirtyScope> iterator = scopes.iterator(); iterator.hasNext(); ) {
                    VcsModifiableDirtyScope scope = (VcsModifiableDirtyScope) iterator.next();
                    VcsDirtyScopeModifier modifier = scope.getModifier();
                    if (modifier != null) {
                        fileHolder.notifyVcsStarted(scope.getVcs());
                        Iterator<FilePath> filesIterator = modifier.getDirtyFilesIterator();
                        while (filesIterator.hasNext()) {
                            FilePath dirtyFile = filesIterator.next();
                            if (dirtyFile.getVirtualFile() != null && isIgnoredFile(dirtyFile)) {
                                filesIterator.remove();
                                fileHolder.addFile(scope.getVcs(), dirtyFile);
                                refreshFiles.add(dirtyFile.getVirtualFile());
                            }
                        }
                        Collection<VirtualFile> roots = modifier.getAffectedVcsRoots();
                        for (VirtualFile root : roots) {
                            Iterator<FilePath> dirIterator = modifier.getDirtyDirectoriesIterator(root);
                            while (dirIterator.hasNext()) {
                                FilePath dir = dirIterator.next();
                                if (dir.getVirtualFile() != null && isIgnoredFile(dir)) {
                                    dirIterator.remove();
                                    fileHolder.addFile(scope.getVcs(), dir);
                                    refreshFiles.add(dir.getVirtualFile());
                                }
                            }
                        }
                        modifier.recheckDirtyKeys();
                        if (scope.isEmpty()) {
                            iterator.remove();
                        }
                    }
                }
            }
        }
        catch (Exception | AssertionError ex) {
            LOG.error(ex);
        }
        for (VirtualFile file : refreshFiles) {
            myFileStatusManager.fileStatusChanged(file);
        }
    }

    private boolean updateImmediately() {
        return BackgroundTaskUtil.runUnderDisposeAwareIndicator(myUpdateDisposable, this::updateImmediatelyImpl);
    }

    /**
     * @return false if update was re-scheduled due to new 'markEverythingDirty' event, true otherwise.
     */
    private boolean updateImmediatelyImpl() {
        ProjectLevelVcsManager vcsManager = ProjectLevelVcsManager.getInstance(myProject);
        if (!vcsManager.hasActiveVcss()) {
            return true;
        }

        VcsDirtyScopeManagerImpl dirtyScopeManager = (VcsDirtyScopeManagerImpl) VcsDirtyScopeManager.getInstance(myProject);

        VcsInvalidated invalidated = dirtyScopeManager.retrieveScopes();
        if (checkScopeIsEmpty(invalidated)) {
            LOG.debug("[update] - dirty scope is empty");
            dirtyScopeManager.changesProcessed();
            return true;
        }

        boolean wasEverythingDirty = invalidated.isEverythingDirty();
        List<VcsModifiableDirtyScope> scopes = invalidated.getScopes();

        try {
            checkIfDisposed();

            // copy existing data to objects that would be updated.
            // mark for "modifier" that update started (it would create duplicates of modification commands done by user during update;
            // after update of copies of objects is complete, it would apply the same modifications to copies.)
            DataHolder dataHolder;
            ProgressIndicator indicator = createProgressIndicator();
            synchronized (myDataLock) {
                dataHolder = new DataHolder((FileHolderComposite) myComposite.copy(), myWorker.copyForUpdate(), wasEverythingDirty);
                myModifier.enterUpdate();
                myInitialUpdate = false;
                if (wasEverythingDirty) {
                    myUpdateException = null;
                    myAdditionalInfo = null;
                }
                myUpdateChangesProgressIndicator = indicator;
                if (LOG.isDebugEnabled()) {
                    String scopeInString = StringUtil.join(scopes, Object::toString, "->\n");
                    LOG.debug("refresh procedure started, everything: " + wasEverythingDirty + " dirty scope: " + scopeInString +
                        "\ncurrent changes: " + myWorker);
                }
            }
            myChangesViewManager.scheduleRefresh();

            ProgressManager.getInstance().runProcess(() -> iterateScopes(dataHolder, scopes), indicator);

            ChangesDeltaForwarder deltaForwarder = new ChangesDeltaForwarder(myProject, myScheduler);

            // for the case of project being closed we need a read action here -> to be more consistent
            executeUnderReadActionDataLock(() -> {
                if (myProject.isDisposed()) {
                    return;
                }

                ChangeListWorker.ForUpdate updatedWorker = dataHolder.getChangeListWorker();
                boolean takeChanges = myUpdateException == null
                    && updatedWorker.areChangeListsEnabled() == myWorker.areChangeListsEnabled();

                // update member from copy
                if (takeChanges) {
                    dataHolder.finish();
                    // do same modifications to change lists as was done during update + do delayed notifications
                    myModifier.finishUpdate(updatedWorker);

                    myWorker.applyChangesFromUpdate(updatedWorker, deltaForwarder);

                    if (LOG.isDebugEnabled()) {
                        LOG.debug("refresh procedure finished, unversioned size: " + dataHolder.getComposite()
                            .getUnversionedFileHolder()
                            .getFiles().size() + "\nchanges: " + myWorker);
                    }
                    boolean statusChanged = !myComposite.equals(dataHolder.getComposite());
                    myComposite = dataHolder.getComposite();
                    if (statusChanged) {
                        myDelayedNotificator.unchangedFileStatusChanged();
                    }
                    LOG.debug("[update] - success");
                }
                else {
                    myModifier.finishUpdate(null);
                    LOG.debug("[update] - aborted");
                }
                myShowLocalChangesInvalidated = false;
            });

            if (deltaForwarder.isSomethingChanged()) {
                myFileStatusManager.fileStatusesChanged();
            }

            for (VcsDirtyScope scope : scopes) {
                if (scope.getVcs().isTrackingUnchangedContent()) {
                    VcsRootIterator.iterateExistingInsideScope(scope, file -> {
                        LastUnchangedContentTracker.markUntouched(file); //todo what if it has become dirty again during update?
                        return true;
                    });
                }
            }

            myChangesViewManager.scheduleRefresh();
        }
        catch (ProcessCanceledException e) {
            // OK, we're finishing all the stuff now.
        }
        catch (Exception | AssertionError ex) {
            LOG.error(ex);
        }
        finally {
            dirtyScopeManager.changesProcessed();

            synchronized (myDataLock) {
                myDelayedNotificator.changeListUpdateDone();
                myChangesViewManager.scheduleRefresh();
            }
        }

        return true;
    }

    private static boolean checkScopeIsEmpty(VcsInvalidated invalidated) {
        return invalidated == null || !invalidated.isEverythingDirty() && invalidated.isEmpty();
    }

    private void iterateScopes(DataHolder dataHolder, List<? extends VcsModifiableDirtyScope> scopes) {
        ChangeListWorker.ForUpdate updateWorker = dataHolder.getChangeListWorker();
        // do actual requests about file statuses
        Supplier<Boolean> disposedGetter = () -> myProject.isDisposed() || myUpdater.isStopped();
        UpdatingChangeListBuilder builder =
            new UpdatingChangeListBuilder(myProject, updateWorker, dataHolder.getComposite(), disposedGetter, this);

        dataHolder.notifyStart();
        try {
            for (VcsModifiableDirtyScope scope : scopes) {
                myUpdateChangesProgressIndicator.checkCanceled();

                AbstractVcs vcs = scope.getVcs();
                if (vcs == null) {
                    continue;
                }
                scope.setWasEverythingDirty(dataHolder.myWasEverythingDirty);

                myChangesViewManager.setBusy(true);
                dataHolder.notifyStartProcessingChanges(scope);

                actualUpdate(builder, scope, vcs, dataHolder, updateWorker.getGate());

                if (myUpdateException != null) {
                    break;
                }
            }
        }
        finally {
            dataHolder.notifyEnd();
        }
        synchronized (myDataLock) {
            if (myAdditionalInfo == null) {
                myAdditionalInfo = builder.getAdditionalInfo();
            }
        }
    }

    private static ProgressIndicator createProgressIndicator() {
        return new EmptyProgressIndicator();
    }

    private class DataHolder {
        private final boolean myWasEverythingDirty;
        private final FileHolderComposite myComposite;
        private final ChangeListWorker.ForUpdate myChangeListWorker;

        private DataHolder(FileHolderComposite composite, ChangeListWorker.ForUpdate changeListWorker, boolean wasEverythingDirty) {
            myComposite = composite;
            myChangeListWorker = changeListWorker;
            myWasEverythingDirty = wasEverythingDirty;
        }

        private void notifyStart() {
            if (myWasEverythingDirty) {
                myComposite.cleanAll();
                myChangeListWorker.notifyStartProcessingChanges(null);
            }
        }

        private void notifyStartProcessingChanges(VcsModifiableDirtyScope scope) {
            if (!myWasEverythingDirty) {
                myComposite.cleanAndAdjustScope(scope);
                myChangeListWorker.notifyStartProcessingChanges(scope);
            }

            myComposite.notifyVcsStarted(scope.getVcs());
        }

        private void notifyDoneProcessingChanges(VcsDirtyScope scope) {
            if (!myWasEverythingDirty) {
                myChangeListWorker.notifyDoneProcessingChanges(myDelayedNotificator, scope);
            }
        }

        void notifyEnd() {
            if (myWasEverythingDirty) {
                myChangeListWorker.notifyDoneProcessingChanges(myDelayedNotificator, null);
            }
        }

        void finish() {
            myChangeListWorker.finish();
        }

        public FileHolderComposite getComposite() {
            return myComposite;
        }

        ChangeListWorker.ForUpdate getChangeListWorker() {
            return myChangeListWorker;
        }
    }

    private void actualUpdate(
        UpdatingChangeListBuilder builder,
        VcsDirtyScope scope,
        AbstractVcs vcs,
        DataHolder dataHolder,
        ChangeListManagerGate gate
    ) {
        try {
            ChangeProvider changeProvider = vcs.getChangeProvider();
            if (changeProvider != null) {
                FoldersCutDownWorker foldersCutDownWorker = new FoldersCutDownWorker();
                try {
                    builder.setCurrent(scope, foldersCutDownWorker);
                    changeProvider.getChanges(scope, builder, myUpdateChangesProgressIndicator, gate);
                }
                catch (VcsException e) {
                    handleUpdateException(e);
                }
            }
        }
        catch (ProcessCanceledException e) {
            throw e;
        }
        catch (Throwable t) {
            LOG.debug(t);
            ExceptionUtil.rethrowAllAsUnchecked(t);
        }
        finally {
            if (!myUpdater.isStopped()) {
                dataHolder.notifyDoneProcessingChanges(scope);
            }
        }
    }

    private void handleUpdateException(VcsException e) {
        LOG.info(e);

        if (e instanceof VcsConnectionProblem vcsConnectionProblem) {
            myProject.getApplication().invokeLater(() -> vcsConnectionProblem.attemptQuickFix(false));
        }

        if (myUpdateException == null) {
            if (myProject.getApplication().isUnitTestMode()) {
                AbstractVcsHelper helper = AbstractVcsHelper.getInstance(myProject);
                if (helper instanceof AbstractVcsHelperImpl helperImpl && helperImpl.handleCustom(e)) {
                    return;
                }
                //noinspection CallToPrintStackTrace
                e.printStackTrace();
            }
            myUpdateException = e;
        }
    }

    private void checkIfDisposed() {
        if (myProject.getDisposeState().get() == ThreeState.UNSURE) {
            throw new ProcessCanceledException();
        }

        if (myUpdater.isStopped()) {
            throw new ProcessCanceledException();
        }
    }

    public static boolean isUnder(Change change, VcsDirtyScope scope) {
        ContentRevision before = change.getBeforeRevision();
        ContentRevision after = change.getAfterRevision();
        return before != null && scope.belongsTo(before.getFile()) || after != null && scope.belongsTo(after.getFile());
    }

    @Override
    public List<LocalChangeList> getChangeListsCopy() {
        return executeUnderDataLock(() -> new ArrayList<>(myWorker.getChangeLists()));
    }

    /**
     * @deprecated this method made equivalent to {@link #getChangeListsCopy()} so to don't be confused by method name,
     * better use {@link #getChangeListsCopy()}
     */
    @Override
    public List<LocalChangeList> getChangeLists() {
        return getChangeListsCopy();
    }

    @Override
    public List<LocalChangeList> getChangeLists(Change change) {
        return getAffectedLists(Collections.singletonList(change));
    }

    @Override
    public List<LocalChangeList> getChangeLists(VirtualFile file) {
        return executeUnderDataLock(() -> {
            Change change = myWorker.getIdx().getChange(VcsUtil.getFilePath(file));
            if (change == null) {
                return Collections.<LocalChangeList>emptyList();
            }
            return getChangeLists(change);
        });
    }

    @Override
    public List<FilePath> getAffectedPaths() {
        return executeUnderDataLock(() -> new ArrayList<>(myWorker.getIdx().getAffectedPaths()));
    }

    @Override
    public List<LocalChangeList> getAffectedLists(Collection<? extends Change> changes) {
        return executeUnderDataLock(() -> myWorker.getAffectedLists(changes));
    }

    /**
     * Notifies that the changelists of a file tracked by a {@link ChangeListWorker.PartialChangeTracker} changed.
     * Called without the data lock.
     */
    public void notifyChangelistsChanged(FilePath path, List<String> beforeChangeListsIds, List<String> afterChangeListsIds) {
        myWorker.notifyChangelistsChanged(path, beforeChangeListsIds, afterChangeListsIds);
    }

    /**
     * Notifies that file statuses of unchanged (non-modified) files may have changed.
     * Triggers a file status refresh so that ignored/unversioned state is re-queried.
     * Called by VCS-managed file holders (e.g. {@code GitIgnoredFilesHolder}) after an async update.
     */
    public void notifyUnchangedFileStatusChanged() {
        myDelayedNotificator.unchangedFileStatusChanged();
        myChangesViewManager.scheduleRefresh();
    }

    @Override
    public List<VirtualFile> getAffectedFiles() {
        Set<FilePath> paths = executeUnderDataLock(() -> myWorker.getIdx().getAffectedPaths());
        return ContainerUtil.mapNotNull(paths, FilePath::getVirtualFile);
    }

    @Override
    public Collection<Change> getAllChanges() {
        return executeUnderDataLock(() -> new HashSet<>(myWorker.getIdx().getChanges()));
    }

    @Override
    public List<VirtualFile> getUnversionedFiles() {
        synchronized (myDataLock) {
            return myComposite.getUnversionedFileHolder().getFiles().stream()
              .map(FilePath::getVirtualFile)
              .filter(Objects::nonNull)
              .collect(Collectors.toList());
        }
    }

    public Couple<Integer> getUnversionedFilesSize() {
        synchronized (myDataLock) {
            Collection<FilePath> files = myComposite.getUnversionedFileHolder().getFiles();
            int fileCount = (int) files.stream().filter(f -> !f.isDirectory()).count();
            int dirCount = (int) files.stream().filter(FilePath::isDirectory).count();
            return Couple.of(fileCount, dirCount);
        }
    }

    @Override
    public List<VirtualFile> getModifiedWithoutEditing() {
        synchronized (myDataLock) {
            return myComposite.getModifiedWithoutEditingFileHolder().getFiles();
        }
    }

    /**
     * @return only roots for ignored folders, and ignored files
     */
    @Override
    public List<VirtualFile> getIgnoredFiles() {
        synchronized (myDataLock) {
            return myComposite.getIgnoredFileHolder().getFiles().stream()
              .map(FilePath::getVirtualFile)
              .filter(Objects::nonNull)
              .collect(Collectors.toList());
        }
    }

    boolean isIgnoredInUpdateMode() {
        return myComposite.getIgnoredFileHolder().isInUpdatingMode();
    }

    public List<VirtualFile> getLockedFolders() {
        synchronized (myDataLock) {
            return myComposite.getLockedFileHolder().getFiles();
        }
    }

    Map<VirtualFile, LogicalLock> getLogicallyLockedFolders() {
        synchronized (myDataLock) {
            return new HashMap<>(myComposite.getLogicallyLockedFileHolder().getMap());
        }
    }

    public boolean isLogicallyLocked(VirtualFile file) {
        synchronized (myDataLock) {
            return myComposite.getLogicallyLockedFileHolder().containsKey(file);
        }
    }

    @Override
    public boolean isContainedInLocallyDeleted(FilePath filePath) {
        synchronized (myDataLock) {
            return myComposite.getDeletedFileHolder().isContainedInLocallyDeleted(filePath);
        }
    }

    public List<LocallyDeletedChange> getDeletedFiles() {
        synchronized (myDataLock) {
            return myComposite.getDeletedFileHolder().getFiles();
        }
    }

    MultiMap<String, VirtualFile> getSwitchedFilesMap() {
        synchronized (myDataLock) {
            return myComposite.getSwitchedFileHolder().getBranchToFileMap();
        }
    }

    @Nullable Map<VirtualFile, String> getSwitchedRoots() {
        synchronized (myDataLock) {
            return myComposite.getRootSwitchFileHolder().getFilesMapCopy();
        }
    }

    public VcsException getUpdateException() {
        synchronized (myDataLock) {
            return myUpdateException;
        }
    }

    @Nullable LocalizeValue getAdditionalUpdateInfo() {
        synchronized (myDataLock) {
            return myAdditionalInfo;
        }
    }

    @Override
    public boolean isFileAffected(VirtualFile file) {
        return executeUnderDataLock(() -> myWorker.getIdx().getStatus(VcsUtil.getFilePath(file)) != null);
    }

    @Override
    public @Nullable LocalChangeList findChangeList(String name) {
        return executeUnderDataLock(() -> myWorker.getChangeListByName(name));
    }

    @Override
    public @Nullable LocalChangeList getChangeList(String id) {
        return executeUnderDataLock(() -> myWorker.getChangeListById(id));
    }

    @Override
    public LocalChangeList addChangeList(String name, @Nullable String comment) {
        return addChangeList(name, comment, null);
    }

    @Override
    public LocalChangeList addChangeList(String name, @Nullable String comment, @Nullable Object data) {
        return executeUnderReadActionDataLock(() -> {
            LocalChangeList changeList = myModifier.addChangeList(name, comment, data);
            myChangesViewManager.scheduleRefresh();
            return changeList;
        });
    }

    @Override
    public void removeChangeList(String name) {
        executeUnderReadActionDataLock(() -> {
            myModifier.removeChangeList(name);
            myChangesViewManager.scheduleRefresh();
        });
    }

    @Override
    public void removeChangeList(LocalChangeList list) {
        removeChangeList(list.getName());
    }

    /**
     * does no modification to change lists, only notification is sent
     */
    @Override
    public Runnable prepareForChangeDeletion(Collection<Change> changes) {
        Map<String, LocalChangeList> lists = new HashMap<>();
        Map<String, List<Change>> map = new HashMap<>();
        executeUnderDataLock(() -> {
            LocalChangeList defaultList = myWorker.getDefaultList();
            for (Change change : changes) {
                List<LocalChangeList> changeLists = myWorker.getAffectedLists(Collections.singletonList(change));
                LocalChangeList list = changeLists.isEmpty() ? defaultList : changeLists.get(0);
                lists.putIfAbsent(list.getName(), list);
                map.computeIfAbsent(list.getName(), it -> new ArrayList<>()).add(change);
            }
        });
        return () -> executeUnderReadActionDataLock(() -> {
            for (Map.Entry<String, List<Change>> entry : map.entrySet()) {
                List<Change> changes1 = entry.getValue();
                for (Iterator<Change> iterator = changes1.iterator(); iterator.hasNext(); ) {
                    Change change = iterator.next();
                    if (getChangeList(change) != null) {
                        // was not actually rolled back
                        iterator.remove();
                    }
                }
                myDelayedNotificator.changesRemoved(changes1, lists.get(entry.getKey()));
            }
            for (String listName : map.keySet()) {
                LocalChangeList byName = myWorker.getChangeListByName(listName);
                if (byName != null && !byName.isDefault()) {
                    scheduleAutomaticChangeListDeletionIfEmpty(byName, myConfig);
                }
            }
        });
    }

    @Override
    public void setDefaultChangeList(LocalChangeList list, boolean automatic) {
        setDefaultChangeList(list.getName(), automatic);
    }

    public void setDefaultChangeList(String name, boolean automatic) {
        executeUnderReadActionDataLock(() -> myModifier.setDefault(name, automatic));
        myChangesViewManager.scheduleRefresh();
    }

    @Override
    public boolean editChangeListData(String name, @Nullable Object newData) {
        return executeUnderReadActionDataLock(() -> {
            boolean result = myModifier.editData(name, newData);
            myChangesViewManager.scheduleRefresh();
            return result;
        });
    }

    @Override
    public void waitForUpdate() {
        assert !myProject.getApplication().isReadAccessAllowed();
        CountDownLatch waiter = new CountDownLatch(1);
        invokeAfterUpdate(waiter::countDown, InvokeAfterUpdateMode.SILENT_CALLBACK_POOLED, null, null);
        ProgressIndicatorUtils.awaitWithCheckCanceled(waiter);
    }

    @Override
    public void scheduleAutomaticEmptyChangeListDeletion(LocalChangeList list) {
        scheduleAutomaticEmptyChangeListDeletion(list, false);
    }

    @Override
    public void scheduleAutomaticEmptyChangeListDeletion(LocalChangeList oldList, boolean silently) {
        if (!silently) {
            if (!oldList.hasDefaultName()) {
                scheduleAutomaticChangeListDeletionIfEmpty(oldList, myConfig);
            }
            return;
        }

        invokeAfterUpdate(() -> {
            LocalChangeList actualList = getChangeList(oldList.getId());
            if (actualList == null || actualList.isDefault() || actualList.isReadOnly() || !actualList.getChanges().isEmpty()) {
                return;
            }
            removeChangeList(actualList);
        }, InvokeAfterUpdateMode.SILENT, null, null);
    }

    @Override
    public void setDefaultChangeList(LocalChangeList list) {
        setDefaultChangeList(list, false);
    }

    @Override
    public LocalChangeList getDefaultChangeList() {
        return executeUnderDataLock(() -> myWorker.getDefaultList());
    }

    @Override
    public boolean isDefaultChangeList(ChangeList list) {
        return list instanceof LocalChangeList localChangeList && localChangeList.getId().equals(getDefaultChangeList().getId());
    }

    @Override
    public Collection<LocalChangeList> getInvolvedListsFilterChanges(Collection<Change> changes, List<Change> validChanges) {
        return executeUnderDataLock(() -> {
            Set<LocalChangeList> result = new HashSet<>();
            for (Change change : changes) {
                List<LocalChangeList> changeLists = myWorker.getAffectedLists(Collections.singletonList(change));
                if (!changeLists.isEmpty()) {
                    result.addAll(changeLists);
                    validChanges.add(change);
                }
            }
            return result;
        });
    }

    @Override
    public @Nullable LocalChangeList getChangeList(Change change) {
        return ContainerUtil.getFirstItem(getChangeLists(change));
    }

    @Override
    public @Nullable String getChangeListNameIfOnlyOne(Change[] changes) {
        return executeUnderDataLock(() -> {
            List<LocalChangeList> lists = myWorker.getAffectedLists(Arrays.asList(changes));
            return lists.size() == 1 ? lists.get(0).getName() : null;
        });
    }

    /**
     * @deprecated better use normal comparison, with equals
     */
    @Override
    public @Nullable LocalChangeList getIdentityChangeList(Change change) {
        for (LocalChangeList list : getChangeListsCopy()) {
            for (Change oldChange : list.getChanges()) {
                if (oldChange == change) {
                    return list;
                }
            }
        }
        return null;
    }

    @Override
    public boolean isInUpdate() {
        return myModifier.isInsideUpdate() || myShowLocalChangesInvalidated;
    }

    @Override
    public @Nullable Change getChange(VirtualFile file) {
        return getChange(VcsUtil.getFilePath(file));
    }

    @Override
    public @Nullable LocalChangeList getChangeList(VirtualFile file) {
        return ContainerUtil.getFirstItem(getChangeLists(file));
    }

    @Override
    public @Nullable Change getChange(FilePath file) {
        return executeUnderDataLock(() -> myWorker.getIdx().getChange(file));
    }

    @Override
    public boolean isUnversioned(VirtualFile file) {
        synchronized (myDataLock) {
            FilePath fp = VcsUtil.getFilePath(file);
            VcsRoot vcsRoot = ProjectLevelVcsManager.getInstance(myProject).getVcsRootObjectFor(fp);
            return vcsRoot != null && myComposite.getUnversionedFileHolder().containsFile(fp, vcsRoot);
        }
    }

    @Override
    public FileStatus getStatus(VirtualFile file) {
        synchronized (myDataLock) {
            FilePath fp = VcsUtil.getFilePath(file);
            VcsRoot vcsRoot = ProjectLevelVcsManager.getInstance(myProject).getVcsRootObjectFor(fp);
            if (vcsRoot != null && myComposite.getUnversionedFileHolder().containsFile(fp, vcsRoot)) {
                return FileStatus.UNKNOWN;
            }
            if (myComposite.getModifiedWithoutEditingFileHolder().containsFile(file)) {
                return FileStatus.HIJACKED;
            }
            if (myProject.getExtensionPoint(IgnoredFileProvider.class).findFirstSafe(p -> p.isIgnoredFilePath(fp)) != null
                || (vcsRoot != null && myComposite.getIgnoredFileHolder().containsFile(fp, vcsRoot))) {
                return FileStatus.IGNORED;
            }

            boolean switched = myComposite.getSwitchedFileHolder().containsFile(file);
            FileStatus status = myWorker.getIdx().getStatus(fp);
            if (status != null) {
                return FileStatus.NOT_CHANGED.equals(status) && switched ? FileStatus.SWITCHED : status;
            }
            if (switched) {
                return FileStatus.SWITCHED;
            }
            return FileStatus.NOT_CHANGED;
        }
    }

    @Override
    public Collection<Change> getChangesIn(VirtualFile dir) {
        return getChangesIn(VcsUtil.getFilePath(dir));
    }

    @Override
    public ThreeState haveChangesUnder(VirtualFile vf) {
        if (!vf.isValid() || !vf.isDirectory()) {
            return ThreeState.NO;
        }
        FilePath filePath = VcsUtil.getFilePath(vf);
        return executeUnderDataLock(() -> myWorker.getIdx().haveChangesUnder(filePath));
    }

    @Override
    public Collection<Change> getChangesIn(FilePath dirPath) {
        Set<Change> result = new HashSet<>();
        for (Change change : getAllChanges()) {
            if (isChangeUnder(dirPath, change)) {
                result.add(change);
            }
        }
        return result;
    }

    private static boolean isChangeUnder(FilePath parent, Change change) {
        FilePath after = ChangesUtil.getAfterPath(change);
        FilePath before = ChangesUtil.getBeforePath(change);
        return after != null && after.isUnder(parent, false) ||
            !Objects.equals(before, after) && before != null && before.isUnder(parent, false);
    }

    @Override
    public @Nullable AbstractVcs getVcsFor(Change change) {
        return executeUnderDataLock(() -> myWorker.getIdx().getVcsFor(change));
    }

    @Override
    public void moveChangesTo(LocalChangeList list, Change... changes) {
        moveChangesTo(list, ContainerUtil.filter(changes, Objects::nonNull));
    }

    @Override
    public void moveChangesTo(LocalChangeList list, List<? extends Change> changes) {
        executeUnderReadActionDataLock(() -> myModifier.moveChangesTo(list.getName(), changes));
        myChangesViewManager.scheduleRefresh();
    }

    @Override
    @RequiredUIAccess
    public void addUnversionedFiles(LocalChangeList list, List<VirtualFile> files) {
        addUnversionedFiles(list, files, getDefaultUnversionedFileCondition(), null);
    }

    // TODO this is for quick-fix for GitAdd problem. To be removed after proper fix
    // (which should introduce something like VcsAddRemoveEnvironment)
    @Deprecated
    @Override
    @RequiredUIAccess
    public List<VcsException> addUnversionedFiles(
        LocalChangeList list,
        List<VirtualFile> files,
        Predicate<FileStatus> statusChecker,
        @Nullable Consumer<List<Change>> changesConsumer
    ) {
        List<VcsException> exceptions = new ArrayList<>();
        Set<VirtualFile> allProcessedFiles = new HashSet<>();
        ChangesUtil.processVirtualFilesByVcs(
            myProject,
            files,
            (vcs, items) -> {
                CheckinEnvironment environment = vcs.getCheckinEnvironment();
                if (environment != null) {
                    Set<VirtualFile> descendants = getUnversionedDescendantsRecursively(items, statusChecker);
                    Set<VirtualFile> parents = vcs.areDirectoriesVersionedItems()
                        ? getUnversionedParents(items, statusChecker)
                        : Collections.<VirtualFile>emptySet();

                    // it is assumed that not-added parents of files passed to scheduleUnversionedFilesForAddition() will also be added to vcs
                    // (inside the method) - so common add logic just needs to refresh statuses of parents
                    List<VcsException> result = new ArrayList<>();
                    ProgressManager.getInstance().run(new Task.Modal(myProject, "Adding files to VCS…", true) {
                        @Override
                        public void run(ProgressIndicator indicator) {
                            indicator.setIndeterminate(true);
                            List<VcsException> exs = environment.scheduleUnversionedFilesForAddition(new ArrayList<>(descendants));
                            if (exs != null) {
                                ContainerUtil.addAll(result, exs);
                            }
                        }
                    });

                    allProcessedFiles.addAll(descendants);
                    allProcessedFiles.addAll(parents);
                    exceptions.addAll(result);
                }
            }
        );

        if (!exceptions.isEmpty()) {
            StringBuilder message = new StringBuilder(VcsLocalize.errorAddingFilesPrompt().get());
            for (VcsException ex : exceptions) {
                message.append("\n").append(ex.getMessage());
            }
            Messages.showErrorDialog(myProject, message.toString(), VcsLocalize.errorAddingFilesTitle().get());
        }

        for (VirtualFile file : allProcessedFiles) {
            myFileStatusManager.fileStatusChanged(file);
        }
        VcsDirtyScopeManager.getInstance(myProject).filesDirty(allProcessedFiles, null);

        SimpleReference<List<Change>> foundChanges = SimpleReference.create();
        boolean moveRequired = !list.isDefault();
        boolean syncUpdateRequired = changesConsumer != null;

        if (moveRequired || syncUpdateRequired) {
            // find the changes for the added files and move them to the necessary changelist
            InvokeAfterUpdateMode updateMode = syncUpdateRequired
                ? InvokeAfterUpdateMode.SYNCHRONOUS_CANCELLABLE : InvokeAfterUpdateMode.BACKGROUND_NOT_CANCELLABLE;

            invokeAfterUpdate(
                () -> {
                    myProject.getApplication().runReadAction(() -> {
                        synchronized (myDataLock) {
                            List<Change> newChanges = findChanges(allProcessedFiles);
                            foundChanges.set(newChanges);

                            if (moveRequired && !newChanges.isEmpty()) {
                                moveChangesTo(list, newChanges.toArray(new Change[newChanges.size()]));
                            }
                        }
                    });

                    myChangesViewManager.scheduleRefresh();
                },
                updateMode,
                VcsLocalize.changeListsManagerAddUnversioned().get(),
                null
            );

            if (changesConsumer != null) {
                changesConsumer.accept(foundChanges.get());
            }
        }
        else {
            myChangesViewManager.scheduleRefresh();
        }

        return exceptions;
    }

    private List<Change> findChanges(Collection<VirtualFile> files) {
        List<Change> result = new ArrayList<>();

        for (Change change : getDefaultChangeList().getChanges()) {
            ContentRevision afterRevision = change.getAfterRevision();
            if (afterRevision != null) {
                VirtualFile file = afterRevision.getFile().getVirtualFile();
                if (files.contains(file)) {
                    result.add(change);
                }
            }
        }

        return result;
    }

    public static Predicate<FileStatus> getDefaultUnversionedFileCondition() {
        return status -> status == FileStatus.UNKNOWN;
    }

    private Set<VirtualFile> getUnversionedDescendantsRecursively(List<VirtualFile> items, Predicate<FileStatus> condition) {
        Set<VirtualFile> result = new HashSet<>();
        Predicate<VirtualFile> addToResultProcessor = file -> {
            if (condition.test(getStatus(file))) {
                result.add(file);
            }
            return true;
        };

        for (VirtualFile item : items) {
            VcsRootIterator.iterateVfUnderVcsRoot(myProject, item, addToResultProcessor);
        }

        return result;
    }

    
    private Set<VirtualFile> getUnversionedParents(Collection<VirtualFile> items, Predicate<FileStatus> condition) {
        Set<VirtualFile> result = new HashSet<>();

        for (VirtualFile item : items) {
            VirtualFile parent = item.getParent();

            while (parent != null && condition.test(getStatus(parent))) {
                result.add(parent);
                parent = parent.getParent();
            }
        }

        return result;
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    @Override
    public void addChangeListListener(ChangeListListener listener) {
        myListeners.addListener(listener);
    }

    @Override
    public void removeChangeListListener(ChangeListListener listener) {
        myListeners.removeListener(listener);
    }

    @Override
    public void registerCommitExecutor(CommitExecutor executor) {
        myExecutors.add(executor);
    }

    @Override
    public void commitChanges(LocalChangeList changeList, List<Change> changes) {
        doCommit(changeList, changes, false);
    }

    private boolean doCommit(LocalChangeList changeList, List<Change> changes, boolean synchronously) {
        FileDocumentManager.getInstance().saveAllDocuments();
        return new CommitHelper(
            myProject,
            changeList,
            changes,
            changeList.getName(),
            StringUtil.isEmpty(changeList.getComment()) ? changeList.getName() : changeList.getComment(),
            new ArrayList<>(),
            false,
            synchronously,
            new CommitContext(),
            null
        ).doCommit();
    }

    @Override
    public void commitChangesSynchronously(LocalChangeList changeList, List<Change> changes) {
        doCommit(changeList, changes, true);
    }

    @Override
    public boolean commitChangesSynchronouslyWithResult(LocalChangeList changeList, List<Change> changes) {
        return doCommit(changeList, changes, true);
    }

    @Override
    public void loadState(Element element) {
        if (myProject.isDefault()) {
            return;
        }

        List<LocalChangeListImpl> changeLists = ChangeListManagerSerialization.readExternal(element, myProject);

        executeUnderDataLock(() -> {
            if (!myInitialUpdate) {
                LOG.warn("Local changes overwritten");
                VcsDirtyScopeManager.getInstance(myProject).markEverythingDirty();
            }
            myWorker.setChangeLists(changeLists);
        });
        myConflictTracker.loadState(element);
    }

    @Override
    public @Nullable Element getState() {
        Element element = new Element("state");
        if (myProject.isDefault()) {
            return element;
        }

        boolean areChangeListsEnabled;
        List<LocalChangeList> changesToSave;
        synchronized (myDataLock) {
            areChangeListsEnabled = myWorker.areChangeListsEnabled();
            changesToSave = myWorker.getChangeLists();
        }
        ChangeListManagerSerialization.writeExternal(element, changesToSave, areChangeListsEnabled);
        myConflictTracker.saveState(element);
        return element;
    }

    @Override
    public List<CommitExecutor> getRegisteredExecutors() {
        return Collections.unmodifiableList(myExecutors);
    }

    private static class MyDirtyFilesScheduler {
        private static final int ourPiecesLimit = 100;
        private final List<VirtualFile> myFiles = new ArrayList<>();
        private final List<VirtualFile> myDirs = new ArrayList<>();
        private boolean myEveryThing;
        private int myCnt;
        private final Project myProject;

        private MyDirtyFilesScheduler(Project project) {
            myProject = project;
            myCnt = 0;
            myEveryThing = false;
        }

        public void accept(Collection<VirtualFile> coll) {
            for (VirtualFile vf : coll) {
                if (myCnt > ourPiecesLimit) {
                    myEveryThing = true;
                    break;
                }
                if (vf.isDirectory()) {
                    myDirs.add(vf);
                }
                else {
                    myFiles.add(vf);
                }
                ++myCnt;
            }
        }

        public void arise() {
            VcsDirtyScopeManager vcsDirtyScopeManager = VcsDirtyScopeManager.getInstance(myProject);
            if (myEveryThing) {
                vcsDirtyScopeManager.markEverythingDirty();
            }
            else {
                vcsDirtyScopeManager.filesDirty(myFiles, myDirs);
            }
        }
    }

    @Override
    public void addFilesToIgnore(IgnoredFileBean... filesToIgnore) {
    }

    @Override
    public void addDirectoryToIgnoreImplicitly(String path) {
    }

    @Override
    public void setFilesToIgnore(IgnoredFileBean... filesToIgnore) {
    }

    @Override
    public IgnoredFileBean[] getFilesToIgnore() {
        return new IgnoredFileBean[0];
    }

    @Override
    public boolean isIgnoredFile(FilePath filePath) {
        if (myProject.getExtensionPoint(IgnoredFileProvider.class).findFirstSafe(p -> p.isIgnoredFilePath(filePath)) != null) {
            return true;
        }
        VcsRoot vcsRoot = ProjectLevelVcsManager.getInstance(myProject).getVcsRootObjectFor(filePath);
        if (vcsRoot == null) {
            return false;
        }
        synchronized (myDataLock) {
            return myComposite.getIgnoredFileHolder().containsFile(filePath, vcsRoot);
        }
    }

    @Override
    public @Nullable String getSwitchedBranch(VirtualFile file) {
        synchronized (myDataLock) {
            return myComposite.getSwitchedFileHolder().getBranchForFile(file);
        }
    }

    @Override
    public String getDefaultListName() {
        return executeUnderDataLock(() -> myWorker.getDefaultList().getName());
    }

    private static VirtualFile[] collectFiles(List<FilePath> paths) {
        ArrayList<VirtualFile> result = new ArrayList<>();
        for (FilePath path : paths) {
            if (path.getVirtualFile() != null) {
                result.add(path.getVirtualFile());
            }
        }

        return VirtualFileUtil.toVirtualFileArray(result);
    }

    @Override
    public boolean setReadOnly(String name, boolean value) {
        return executeUnderReadActionDataLock(() -> {
            boolean result = myModifier.setReadOnly(name, value);
            myChangesViewManager.scheduleRefresh();
            return result;
        });
    }

    @Override
    public boolean editName(String fromName, String toName) {
        return executeUnderReadActionDataLock(() -> {
            boolean result = myModifier.editName(fromName, toName);
            myChangesViewManager.scheduleRefresh();
            return result;
        });
    }

    @Override
    public @Nullable String editComment(String fromName, @Nullable String newComment) {
        return executeUnderReadActionDataLock(() -> {
            String oldComment = myModifier.editComment(fromName, StringUtil.notNullize(newComment));
            myChangesViewManager.scheduleRefresh();
            return oldComment;
        });
    }

    @TestOnly
    public void waitUntilRefreshed() {
        VcsDirtyScopeVfsListener.getInstance(myProject).waitForAsyncTaskCompletion();
        myUpdater.waitUntilRefreshed();
        waitUpdateAlarm();
    }

    // this is for perforce tests to ensure that LastSuccessfulUpdateTracker receives the event it needs
    private void waitUpdateAlarm() {
        Semaphore semaphore = new Semaphore();
        semaphore.down();
        myScheduler.submit(semaphore::up);
        semaphore.waitFor();
    }

    public void executeOnUpdaterThread(Runnable runnable) {
        myScheduler.submit(runnable);
    }

    @Override
    @TestOnly
    public boolean ensureUpToDate(boolean canBeCanceled) {
        if (myProject.getApplication().isDispatchThread()) {
            updateImmediately();
            return true;
        }
        VcsDirtyScopeVfsListener.getInstance(myProject).waitForAsyncTaskCompletion();
        myUpdater.waitUntilRefreshed();
        waitUpdateAlarm();
        return true;
    }

    @Override
    public int getChangeListsNumber() {
        return executeUnderDataLock(() -> myWorker.getChangeListsNumber());
    }

    @Override
    public boolean areChangeListsEnabled() {
        return executeUnderDataLock(() -> myWorker.areChangeListsEnabled());
    }

    // only a light attempt to show that some dirty scope request is asynchronously coming
    // for users to see changes are not valid
    // (commit -> async sync VFS -> async vcs dirty scope)
    public void showLocalChangesInvalidated() {
        synchronized (myDataLock) {
            myShowLocalChangesInvalidated = true;
        }
    }

    @Override
    public void setIgnoreConflictModifications(boolean value) {
        myConflictTracker.setIgnoreModifications(value);
    }

    public ChangelistConflictTracker getConflictTracker() {
        return myConflictTracker;
    }

    private static class ChangesDeltaForwarder implements ChangeListDeltaListener {
        private final RemoteRevisionsCache myRevisionsCache;
        private final ProjectLevelVcsManager myVcsManager;
        private final Project myProject;
        private final ChangeListScheduler myScheduler;
        private boolean mySomethingChanged;

        public ChangesDeltaForwarder(Project project, ChangeListScheduler scheduler) {
            myProject = project;
            myScheduler = scheduler;
            myRevisionsCache = RemoteRevisionsCache.getInstance(project);
            myVcsManager = ProjectLevelVcsManager.getInstance(project);
        }

        /**
         * @return true if a path was added to, removed from or modified in the local changes
         */
        public boolean isSomethingChanged() {
            return mySomethingChanged;
        }

        @Override
        public void modified(BaseRevision was, BaseRevision become) {
            mySomethingChanged = true;
            doModify(was, become);
        }

        @Override
        public void added(BaseRevision baseRevision) {
            mySomethingChanged = true;
            doModify(baseRevision, baseRevision);
        }

        @Override
        public void removed(BaseRevision baseRevision) {
            mySomethingChanged = true;
            myScheduler.submit(() -> {
                AbstractVcs vcs = getVcs(baseRevision);
                if (vcs != null) {
                    myRevisionsCache.minus(Pair.create(baseRevision.getPath().getPath(), vcs));
                }
                myProject.getMessageBus().syncPublisher(VcsAnnotationRefresher.class).dirty(baseRevision.getPath().getPath());
            });
        }

        private void doModify(BaseRevision was, BaseRevision become) {
            myScheduler.submit(() -> {
                AbstractVcs vcs = getVcs(was);
                if (vcs != null) {
                    myRevisionsCache.plus(Pair.create(was.getPath().getPath(), vcs));
                }
                myProject.getMessageBus().syncPublisher(VcsAnnotationRefresher.class).dirty(become);
            });
        }

        private @Nullable AbstractVcs getVcs(BaseRevision baseRevision) {
            VcsKey vcsKey = baseRevision.getVcs();
            if (vcsKey == null) {
                FilePath path = baseRevision.getPath();
                vcsKey = findVcs(path);
                if (vcsKey == null) {
                    return null;
                }
            }
            return myVcsManager.findVcsByName(vcsKey.getName());
        }

        private @Nullable VcsKey findVcs(FilePath path) {
            // does not matter directory or not
            VirtualFile vf = path.getVirtualFile();
            Path nioPath = vf == null ? path.getNioPath() : null;
            if (nioPath != null) {
                vf = VirtualFileManager.getInstance().refreshAndFindFileByNioPath(nioPath);
            }
            if (vf == null) {
                return null;
            }
            AbstractVcs vcs = myVcsManager.getVcsFor(vf);
            return vcs == null ? null : vcs.getKeyInstanceMethod();
        }
    }

    @Override
    @RequiredUIAccess
    public boolean isFreezedWithNotification(String modalTitle) {
        String freezeReason = isFreezed();
        if (freezeReason != null) {
            if (modalTitle != null) {
                Messages.showErrorDialog(myProject, freezeReason, modalTitle);
            }
            else {
                VcsBalloonProblemNotifier.showOverChangesView(myProject, freezeReason, NotificationType.WARNING);
            }
        }
        return freezeReason != null;
    }
}
