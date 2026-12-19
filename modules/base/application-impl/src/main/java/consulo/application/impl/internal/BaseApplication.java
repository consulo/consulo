/*
 * Copyright 2013-2018 consulo.io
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
package consulo.application.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ComponentScope;
import consulo.application.AccessToken;
import consulo.application.Application;
import consulo.application.ApplicationProperties;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.application.event.ApplicationListener;
import consulo.application.event.ApplicationLoadListener;
import consulo.application.impl.internal.concurent.AppScheduledExecutorService;
import consulo.application.impl.internal.performance.ActivityTracker;
import consulo.application.impl.internal.performance.PerformanceWatcher;
import consulo.application.impl.internal.progress.ProgressResult;
import consulo.application.impl.internal.progress.ProgressRunner;
import consulo.application.impl.internal.progress.ProgressWindow;
import consulo.application.impl.internal.store.IApplicationStore;
import consulo.application.internal.ApplicationEx;
import consulo.application.internal.ApplicationInfo;
import consulo.application.internal.ApplicationWithIntentWriteLock;
import consulo.application.internal.InputDelayListener;
import consulo.application.internal.StartupProgress;
import consulo.application.progress.*;
import consulo.application.util.ApplicationUtil;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.component.ComponentManager;
import consulo.component.ProcessCanceledException;
import consulo.component.internal.ComponentBinding;
import consulo.component.internal.inject.InjectingContainerBuilder;
import consulo.component.store.internal.IComponentStore;
import consulo.component.store.internal.StateStorageException;
import consulo.component.store.internal.StorableComponent;
import consulo.component.store.internal.StoreUtil;
import consulo.component.util.BuildNumber;
import consulo.container.boot.ContainerPathManager;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.FileDocumentManager;
import consulo.language.file.FileTypeManager;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.project.internal.ProjectEx;
import consulo.project.internal.ProjectManagerEx;
import consulo.proxy.EventDispatcher;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import consulo.util.collection.Stack;
import consulo.util.concurrent.coroutine.*;
import consulo.util.concurrent.coroutine.step.CallSubroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.util.io.FileUtil;
import consulo.util.lang.ControlFlowException;
import consulo.util.lang.ExceptionUtil;
import consulo.util.lang.SemVer;
import consulo.util.lang.ShutDownTracker;
import consulo.util.lang.StringUtil;
import consulo.util.lang.function.ThrowingSupplier;
import consulo.util.lang.lazy.LazyValue;
import consulo.util.lang.ref.SimpleReference;
import consulo.util.lang.reflect.ReflectionUtil;
import consulo.virtualFileSystem.encoding.ApplicationEncodingManager;
import consulo.virtualFileSystem.encoding.EncodingRegistry;
import consulo.virtualFileSystem.fileType.FileTypeRegistry;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * @author VISTALL
 * @since 2018-05-12
 */
public abstract class BaseApplication extends PlatformComponentManagerImpl implements ApplicationEx, ApplicationWithIntentWriteLock, StorableComponent {
    private class WriteAccessToken extends AccessToken {

        private final Class<?> clazz;
        private final boolean acquiredWriteIntent;

        WriteAccessToken(Class<?> clazz) {
            this.clazz = clazz;
            this.acquiredWriteIntent = !myLock.isWriteThread();
            if (acquiredWriteIntent) {
                myLock.writeIntentLock();
            }
            startWrite(clazz);
            markThreadNameInStackTrace();
        }

        @Override
        public void finish() {
            try {
                endWrite(clazz);
                if (acquiredWriteIntent) {
                    myLock.writeIntentUnlock();
                }
            }
            finally {
                unmarkThreadNameInStackTrace();
            }
        }

        private void markThreadNameInStackTrace() {
            String id = id();

            if (id != null) {
                Thread thread = Thread.currentThread();
                thread.setName(thread.getName() + id);
            }
        }

        private void unmarkThreadNameInStackTrace() {
            String id = id();

            if (id != null) {
                Thread thread = Thread.currentThread();
                String name = thread.getName();
                name = StringUtil.replace(name, id, "");
                thread.setName(name);
            }
        }

        private @Nullable String id() {
            Class<?> aClass = getClass();
            String name = aClass.getName();
            name = name.substring(name.lastIndexOf('.') + 1);
            name = name.substring(name.lastIndexOf('$') + 1);
            if (!name.equals("AccessToken")) {
                return " [" + name + "]";
            }
            return null;
        }
    }

    private static final Logger LOG = Logger.getInstance(BaseApplication.class);

    private static final int ourDumpThreadsOnLongWriteActionWaiting = Integer.getInteger("dump.threads.on.long.write.action.waiting", 0);

    private static final long INPUT_LEASE_NANOS = TimeUnit.MILLISECONDS.toNanos(700);

    private static final long INPUT_DELAY_NOTICE_MILLIS = 500;

    
    protected final SimpleReference<? extends StartupProgress> mySplashRef;

    protected final Disposable myLastDisposable = Disposable.newDisposable(); // will be disposed last
    private final EventDispatcher<ApplicationListener> myDispatcher = EventDispatcher.create(ApplicationListener.class);

    // FIXME [VISTALL] we need this?
    protected final Stack<Class> myWriteActionsStack = new Stack<>();

    private final long myStartTime;

    protected RWLock myLock;

    /**
     * Single platform thread, see {@link ApplicationEx#getWriteExecutor()} - write ownership is tracked by
     * thread identity, so it has to stay on one thread that is never mounted or unmounted.
     */
    private final ExecutorService myWriteExecutor =
        Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "Consulo Write Thread"));

    protected boolean myDoNotSave;
    private boolean myLoaded;
    private final AtomicInteger myWriteActionFollowups = new AtomicInteger();
    private final AtomicLong myWriteEpoch = new AtomicLong();
    private final ThreadLocal<Boolean> myInsideInput = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private final AtomicInteger myDelayedInputs = new AtomicInteger();
    private final AtomicBoolean myInputDelayNoticed = new AtomicBoolean();

    protected int myWriteStackBase;

    protected boolean myGatherStatistics;

    private final AtomicBoolean mySaveSettingsIsInProgress = new AtomicBoolean(false);

    private ProgressManager myProgressManager;

    private final Supplier<SemVer> myVersionValue = LazyValue.notNull(() -> {
        ApplicationInfo instance = ApplicationInfo.getInstance();
        String majorVersion = instance.getMajorVersion();
        String minorVersion = instance.getMinorVersion();

        String version = majorVersion + "." + minorVersion + ".0";
        return SemVer.parseFromText(version);
    });

    public BaseApplication(ComponentBinding componentBinding, SimpleReference<? extends StartupProgress> splashRef) {
        super(null, "Application", ComponentScope.APPLICATION, componentBinding);
        mySplashRef = splashRef;
        myStartTime = System.currentTimeMillis();
    }

    @Override
    public void initNotLazyServices() {
        // reinit progress manager since, it can try call getInstance while application is disposed
        myProgressManager = getInjectingContainer().getInstance(ProgressManager.class);

        super.initNotLazyServices();
    }

    
    @Override
    @SuppressWarnings("deprecation")
    public CoroutineContext coroutineContext() {
        return getInstance(ApplicationConcurrency.class).coroutineContext();
    }

    
    @Override
    public ProgressManager getProgressManager() {
        return myProgressManager;
    }

    @Override
    public void executeNonCancelableSection(Runnable runnable) {
        if (myProgressManager != null) {
            myProgressManager.executeNonCancelableSection(runnable);
        }
        else {
            runnable.run();
        }
    }

    @Override
    public @Nullable ProgressIndicatorProvider getProgressIndicatorProvider() {
        return myProgressManager;
    }

    @Override
    protected void bootstrapInjectingContainer(InjectingContainerBuilder builder) {
        super.bootstrapInjectingContainer(builder);

        builder.bind(Application.class).to(this);
        builder.bind(ApplicationEx.class).to(this);
        builder.bind(ApplicationInfo.class).to(ApplicationInfo::getInstance);
        builder.bind(ContainerPathManager.class).to(ContainerPathManager::get);

        builder.bind(FileTypeRegistry.class).to(FileTypeManager::getInstance);
        builder.bind(ProgressIndicatorProvider.class).to(this::getProgressManager);
        builder.bind(EncodingRegistry.class).to(ApplicationEncodingManager::getInstance);
    }

    protected void fireApplicationExiting() {
        myDispatcher.getMulticaster().applicationExiting();
    }

    protected void fireBeforeWriteActionStart(Class action) {
        myDispatcher.getMulticaster().beforeWriteActionStart(action);
    }

    protected void fireWriteActionStarted(Class action) {
        myDispatcher.getMulticaster().writeActionStarted(action);
    }

    protected void fireWriteActionFinished(Class action) {
        myDispatcher.getMulticaster().writeActionFinished(action);
    }

    protected void fireAfterWriteActionFinished(Class action) {
        myDispatcher.getMulticaster().afterWriteActionFinished(action);
    }

    @Override
    public void load(@Nullable String optionsPath) throws IOException {
        load(ContainerPathManager.get().getConfigPath(), optionsPath == null ? ContainerPathManager.get().getOptionsPath() : optionsPath);
    }

    public void load(String configPath, String optionsPath) throws IOException {
        IApplicationStore store = getStateStore();
        store.setOptionsPath(optionsPath);
        store.setConfigPath(configPath);

        fireBeforeApplicationLoaded();

        try {
            store.load();
        }
        catch (StateStorageException e) {
            throw new IOException(e.getMessage());
        }

        myLoaded = true;

        createLocatorFile();
    }

    private static void createLocatorFile() {
        ContainerPathManager containerPathManager = ContainerPathManager.get();
        File locatorFile = new File(containerPathManager.getSystemPath() + "/" + ApplicationEx.LOCATOR_FILE_NAME);
        try {
            byte[] data = containerPathManager.getHomePath().getBytes(StandardCharsets.UTF_8);
            FileUtil.writeToFile(locatorFile, data);
        }
        catch (IOException e) {
            LOG.warn("can't store a location in '" + locatorFile + "'", e);
        }
    }

    private void fireBeforeApplicationLoaded() {
        getExtensionPoint(ApplicationLoadListener.class).forEachExtensionSafe(ApplicationLoadListener::beforeApplicationLoaded);
    }

    @Override
    public void saveSettings() {
        if (myDoNotSave) {
            return;
        }
        _saveSettings();
    }

    // public for testing purposes
    public void _saveSettings() {
        if (mySaveSettingsIsInProgress.compareAndSet(false, true)) {
            try {
                CoroutineScope scope = CoroutineScope.of(coroutineContext());
                scope.putCopyableUserData(UIAccess.KEY, getLastUIAccess());
                getStateStore().createSaveCoroutine(new ArrayList<>()).runBlocking(scope, null);
            }
            catch (Throwable e) {
                StoreUtil.handleSaveError(getLastUIAccess(), null, e);
            }
            finally {
                mySaveSettingsIsInProgress.set(false);
            }
        }
    }

    @Override
    public Coroutine<Object, Object> saveSettingsAsync() {
        if (myDoNotSave) {
            return Coroutine.empty();
        }
        return getStateStore().createSaveCoroutine(new ArrayList<>());
    }

    @RequiredUIAccess
    @Override
    public Continuation<Void> saveAll() {
        if (myDoNotSave) {
            return null;
        }

        UIAccess uiAccess = UIAccess.current();

        CoroutineScope scope = CoroutineScope.of(coroutineContext());
        scope.putCopyableUserData(UIAccess.KEY, uiAccess);

        // documents are saved on the EDT (the trailing-spaces stripper reads the focus owner); settings run off the EDT
        return Coroutine.<Void, Object>first(UIAction.<Void, Object>apply(input -> {
                FileDocumentManager.getInstance().saveAllDocuments();
                return null;
            }))
            .then(callSubroutine(saveOpenProjectsAndSettings(uiAccess)))
            .then(CodeExecution.<Object, Void>apply(input -> null))
            .runAsync(scope, null)
            .onError(StoreUtil.onSaveError(uiAccess, null));
    }

    private final Object mySaveAllLock = new Object();
    private @Nullable CompletableFuture<Void> myRunningSaveAll;
    private @Nullable CompletableFuture<Void> myQueuedSaveAll;
    private @Nullable UIAccess myQueuedSaveAllUIAccess;

    /**
     * One "Save All" runs at a time. A request made while one is running does not start a second one next to it - with the
     * write lock busy they would pile up, one per switch away from the window - it asks for one more run after the running
     * one, which saves what changed meanwhile. All the requests made during a run share that one.
     */
    @Override
    public CompletableFuture<Void> saveAllWithProgress(UIAccess uiAccess) {
        if (myDoNotSave) {
            return CompletableFuture.completedFuture(null);
        }

        synchronized (mySaveAllLock) {
            if (myRunningSaveAll != null) {
                if (myQueuedSaveAll == null) {
                    myQueuedSaveAll = new CompletableFuture<>();
                    myQueuedSaveAllUIAccess = uiAccess;
                }
                return myQueuedSaveAll;
            }
            return startSaveAll(uiAccess);
        }
    }

    // under mySaveAllLock
    private CompletableFuture<Void> startSaveAll(UIAccess uiAccess) {
        CompletableFuture<Void> running;
        try {
            running = doSaveAllWithProgress(uiAccess);
        }
        catch (Throwable e) {
            running = CompletableFuture.failedFuture(e);
        }
        myRunningSaveAll = running;
        CompletableFuture<Void> started = running;
        running.whenComplete((result, error) -> saveAllFinished(started));
        return running;
    }

    private void saveAllFinished(CompletableFuture<Void> finished) {
        CompletableFuture<Void> queued;
        CompletableFuture<Void> next;
        synchronized (mySaveAllLock) {
            if (myRunningSaveAll != finished) {
                return;
            }
            myRunningSaveAll = null;

            queued = myQueuedSaveAll;
            UIAccess uiAccess = myQueuedSaveAllUIAccess;
            myQueuedSaveAll = null;
            myQueuedSaveAllUIAccess = null;
            if (queued == null || uiAccess == null) {
                return;
            }
            if (myDoNotSave || isDisposed()) {
                next = CompletableFuture.completedFuture(null);
            }
            else {
                next = startSaveAll(uiAccess);
            }
        }

        next.whenComplete((result, error) -> {
            if (error != null) {
                queued.completeExceptionally(error);
            }
            else {
                queued.complete(null);
            }
        });
    }

    private CompletableFuture<Void> doSaveAllWithProgress(UIAccess uiAccess) {
        ProgressBuilderFactory progressBuilderFactory = getInstance(ProgressBuilderFactory.class);

        return progressBuilderFactory
            .newProgressBuilder(null, LocalizeValue.localizeTODO("Save All"))
            .execute(uiAccess, () -> Coroutine
                .<Void, Object>first(UIAction.<Void, Object>apply(input -> {
                    FileDocumentManager.getInstance().saveAllDocuments();
                    return null;
                }))
                .then(callSubroutine(saveOpenProjectsAndSettings(uiAccess)))
                .then(CodeExecution.<Object, Void>apply(input -> null)));
    }

    /**
     * Saves the open projects and the settings, but no document.
     */
    protected CompletableFuture<?> saveProjectsAndSettings(UIAccess uiAccess) {
        if (myDoNotSave) {
            return CompletableFuture.completedFuture(null);
        }

        CoroutineScope scope = CoroutineScope.of(coroutineContext());
        scope.putCopyableUserData(UIAccess.KEY, uiAccess);
        return saveOpenProjectsAndSettings(uiAccess).runAsync(scope, null).toFuture();
    }

    private Coroutine<Object, Object> saveOpenProjectsAndSettings(UIAccess uiAccess) {
        Coroutine<Object, Object> chain = Coroutine.first(CodeExecution.<Object, Object>apply(input -> input));

        for (Project openProject : ProjectManager.getInstance().getOpenProjects()) {
            if (openProject.isDisposed()) {
                // debug for https://github.com/consulo/consulo/issues/296
                LOG.error("Project is disposed: " + openProject.getName() + ", isInitialized: " + openProject.isInitialized());
                continue;
            }

            ProjectEx project = (ProjectEx)openProject;
            if (project.isInitialized()) {
                // saves the project store off the EDT; UI-state components hop back to the UI thread internally
                chain = chain.then(CodeExecution.<Object, Object>apply(input -> null))
                    .then(callSubroutine(project.saveAsync(uiAccess)));
            }
        }

        return chain.then(CodeExecution.<Object, Object>apply(input -> null))
            .then(callSubroutine(getStateStore().createSaveCoroutine(new ArrayList<>())));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static CoroutineStep<Object, Object> callSubroutine(Coroutine<?, ?> coroutine) {
        return CallSubroutine.call((Coroutine) coroutine);
    }

    @Override
    public void doNotSave(boolean value) {
        myDoNotSave = value;
    }

    @Override
    public boolean isDoNotSave() {
        return myDoNotSave;
    }

    @Override
    public boolean isLoaded() {
        return myLoaded;
    }

    
    @Override
    public Future<?> executeOnPooledThread(Runnable action) {
        return getInstance(ApplicationConcurrency.class).getExecutorService().submit(new RunnableAsCallable(action, LOG));
    }

    
    @Override
    public <T> Future<T> executeOnPooledThread(final Callable<T> action) {
        return getInstance(ApplicationConcurrency.class).getExecutorService().submit(new Callable<T>() {
            @Override
            public T call() {
                try {
                    return action.call();
                }
                catch (ProcessCanceledException e) {
                    // ignore
                }
                catch (Throwable t) {
                    if (!(t instanceof ProcessCanceledException)) {
                        LOG.error(t);
                    }
                }
                finally {
                    Thread.interrupted(); // reset interrupted status
                }
                return null;
            }

            @Override
            public String toString() {
                return action.toString();
            }
        });
    }

    @Override
    public long getStartTime() {
        return myStartTime;
    }

    @Override
    public void addApplicationListener(ApplicationListener l) {
        myDispatcher.addListener(l);
    }

    @Override
    public void addApplicationListener(ApplicationListener l, Disposable parent) {
        myDispatcher.addListener(l, parent);
    }

    @Override
    public void removeApplicationListener(ApplicationListener l) {
        myDispatcher.removeListener(l);
    }

    protected boolean canExit() {
        ProjectManagerEx projectManager = (ProjectManagerEx)ProjectManager.getInstance();
        Project[] projects = projectManager.getOpenProjects();
        for (Project project : projects) {
            if (!projectManager.canClose(project)) {
                return false;
            }
        }

        return true;
    }

    @Override
    public boolean isWriteThread() {
        return myLock.isWriteThread();
    }

    @Override
    public Executor getWriteExecutor() {
        return myWriteExecutor;
    }

    @Override
    public void dispose() {
        myWriteExecutor.shutdownNow();

        fireApplicationExiting();

        ShutDownTracker.getInstance().ensureStopperThreadsFinished();

        ApplicationConcurrency concurrency = getInstance(ApplicationConcurrency.class);

        super.dispose();

        AppScheduledExecutorService service = (AppScheduledExecutorService)concurrency.getScheduledExecutorService();
        service.shutdownAppScheduledExecutorService();

        Disposer.dispose(myLastDisposable); // dispose it last
    }

    @Override
    protected void notifyAboutInitialization(float percentOfLoad, Object component) {
        StartupProgress progress = mySplashRef.get();
        if (progress != null) {
            float progress1 = 0.65f + percentOfLoad * 0.35f;
            progress.showProgress("", progress1);
        }
    }

    @Override
    public IApplicationStore getStateStore() {
        return (IApplicationStore)super.getStateStore();
    }

    @Override
    
    public IComponentStore getStateStoreImpl() {
        return getInstance(IApplicationStore.class);
    }

    
    @Override
    public Image getIcon() {
        return ApplicationProperties.isInSandbox() ? PlatformIconGroup.icon16_sandbox() : PlatformIconGroup.icon16();
    }

    
    @Override
    public Image getBigIcon() {
        return ApplicationProperties.isInSandbox() ? PlatformIconGroup.icon32_sandbox() : PlatformIconGroup.icon32();
    }

    
    @Override
    public SemVer getVersion() {
        return myVersionValue.get();
    }

    
    @Override
    public BuildNumber getBuildNumber() {
        return ApplicationInfo.getInstance().getBuild();
    }

    @Override
    public void runReadAction(Runnable action) {
        RWLock.ReadToken status = myLock.startRead();
        try {
            action.run();
        }
        finally {
            if (status != null) {
                myLock.endRead(status);
            }
        }
    }

    @Override
    public <T> T runReadAction(Supplier<T> computation) {
        RWLock.ReadToken status = myLock.startRead();
        try {
            return computation.get();
        }
        finally {
            if (status != null) {
                myLock.endRead(status);
            }
        }
    }

    @Override
    public <T, E extends Throwable> T runReadAction(ThrowingSupplier<T, E> computation) throws E {
        RWLock.ReadToken status = myLock.startRead();
        try {
            return computation.getWithException();
        }
        finally {
            if (status != null) {
                myLock.endRead(status);
            }
        }
    }

    @Override
    public boolean tryRunReadAction(Runnable action) {
        //if we are inside read action, do not try to acquire read lock again since it will deadlock if there is a pending writeAction
        RWLock.ReadToken status = myLock.startTryRead();
        if (status != null && !status.readRequested()) {
            return false;
        }
        try {
            action.run();
        }
        finally {
            if (status != null) {
                myLock.endRead(status);
            }
        }
        return true;
    }

    @Override
    public <T, E extends Throwable> boolean tryRunReadAction(SimpleReference<T> ref,
                                                             ThrowingSupplier<T, E> computation) throws E {
        //if we are inside read action, do not try to acquire read lock again since it will deadlock if there is a pending writeAction
        RWLock.ReadToken status = myLock.startTryRead();
        if (status != null && !status.readRequested()) {
            return false;
        }
        try {
            T t = computation.getWithException();
            ref.set(t);
        }
        finally {
            if (status != null) {
                myLock.endRead(status);
            }
        }
        return true;
    }

    @RequiredUIAccess
    @Override
    public void executeSuspendingWriteAction(@Nullable ComponentManager project, String title, Runnable runnable) {
        if (!myLock.isWriteThread()) {
            throw new IllegalStateException("Access is allowed from write thread only");
        }
        if (!myLock.isWriteLocked()) {
            runModalProgress(project, title, runnable);
            return;
        }

        int prevBase = myWriteStackBase;
        myWriteStackBase = myWriteActionsStack.size();
        try {
            AccessToken suspension = myLock.writeSuspend();
            try {
                runModalProgress(project, title, runnable);
            }
            finally {
                suspension.finish();
            }
        }
        finally {
            myWriteStackBase = prevBase;
        }
    }

    private static void runModalProgress(@Nullable ComponentManager project, String title, Runnable runnable) {
        new Task.Modal(project, title, false) {
            @Override
            public void run(ProgressIndicator indicator) {
                runnable.run();
            }
        }.queue();
    }

    @Override
    public boolean isReadAccessAllowed() {
        return myLock.isWriteThread() || myLock.isReadLockedByThisThread() || isDispatchThread();
    }

    @Override
    public boolean isInImpatientReader() {
        return myLock.isInImpatientReader();
    }

    @Override
    public boolean isWriteActionPending() {
        return myLock.isWriteRequested() && !myLock.isWriteLocked();
    }

    /**
     * Each write the lock grants has its own gate, raised when the write is requested and completed when it is released (or
     * suspended), so the action waits for exactly the write requested or held when it was given. A write which ends before the
     * action is attached to its gate runs the action right away.
     */
    @Override
    public void runWhenWriteActionIsCompleted(Runnable action) {
        CompletionStage<?> writeFinished = myLock.whenWriteFinished();
        if (writeFinished == null) {
            action.run();
            return;
        }

        myWriteActionFollowups.incrementAndGet();
        writeFinished.whenComplete((result, error) -> {
            myWriteActionFollowups.decrementAndGet();
            try {
                action.run();
            }
            catch (Throwable e) {
                if (!(e instanceof ControlFlowException)) {
                    LOG.error(e);
                }
            }
        });
    }

    @Override
    public int writeActionFollowupsSize() {
        return myWriteActionFollowups.get();
    }

    @Override
    public CompletableFuture<?> runInput(UIAccess uiAccess, Runnable input) {
        CompletableFuture<Object> done = new CompletableFuture<>();
        CompletableFuture<?> previous = myLock.queueInput(done);
        if (previous.isDone()) {
            attemptInput(uiAccess, input, done);
        }
        else {
            previous.handle((result, error) -> null)
                .thenRunAsync(() -> attemptInput(uiAccess, input, done), uiAccess)
                .exceptionally(error -> {
                    done.completeExceptionally(error);
                    return null;
                });
        }
        trackDelayedInput(uiAccess, done);
        return done;
    }

    @Override
    public boolean isInsideInput() {
        return myInsideInput.get();
    }

    @Override
    public boolean isInputPending() {
        return myLock.isInputQueued();
    }

    private void trackDelayedInput(UIAccess uiAccess, CompletableFuture<?> done) {
        if (done.isDone()) {
            return;
        }

        if (myDelayedInputs.getAndIncrement() == 0) {
            AppExecutorUtil.getAppScheduledExecutorService().schedule(
                () -> uiAccess.give(() -> {
                    if (myDelayedInputs.get() > 0 && myInputDelayNoticed.compareAndSet(false, true)) {
                        getMessageBus().syncPublisher(InputDelayListener.class).inputDelayed(uiAccess);
                    }
                }),
                INPUT_DELAY_NOTICE_MILLIS,
                TimeUnit.MILLISECONDS
            );
        }

        done.whenComplete((result, error) -> {
            if (myDelayedInputs.decrementAndGet() == 0) {
                uiAccess.give(() -> {
                    if (myDelayedInputs.get() == 0 && myInputDelayNoticed.compareAndSet(true, false)) {
                        getMessageBus().syncPublisher(InputDelayListener.class).inputResumed(uiAccess);
                    }
                });
            }
        });
    }

    @Override
    public <T> CompletableFuture<T> runInputAsync(UIAccess uiAccess, Supplier<CompletableFuture<T>> input) {
        CompletableFuture<CompletableFuture<T>> started = new CompletableFuture<>();
        runInput(uiAccess, () -> started.complete(input.get())).whenComplete((result, error) -> {
            if (error != null) {
                started.completeExceptionally(error);
            }
        });
        return started.thenCompose(future -> future);
    }

    private void attemptInput(UIAccess uiAccess, Runnable input, CompletableFuture<Object> done) {
        boolean ran;
        boolean insideInput = myInsideInput.get();
        myInsideInput.set(Boolean.TRUE);
        try {
            ran = tryRunInput(input);
        }
        catch (Throwable e) {
            if (!(e instanceof ControlFlowException)) {
                LOG.error(e);
            }
            done.completeExceptionally(e);
            return;
        }
        finally {
            myInsideInput.set(insideInput);
        }

        if (ran) {
            done.complete(null);
            return;
        }

        myLock.whenWriteIntentFree()
            .thenRunAsync(() -> attemptInput(uiAccess, input, done), uiAccess)
            .exceptionally(error -> {
                done.completeExceptionally(error);
                return null;
            });
    }

    private boolean tryRunInput(Runnable input) {
        if (!myLock.tryStartInput(INPUT_LEASE_NANOS)) {
            if (!myLock.isReadLockedByThisThread()) {
                return false;
            }
            input.run();
            return true;
        }

        try {
            input.run();
        }
        finally {
            releaseWriteIntentLock();
        }
        return true;
    }

    @RequiredWriteAction
    @Override
    public void assertWriteAccessAllowed() {
        LOG.assertTrue(
            isWriteAccessAllowed(),
            "Write access is allowed inside write-action only (see consulo.ide.impl.idea.openapi.application.Application.runWriteAction())"
        );
    }

    @Override
    public boolean holdsReadLock() {
        return myLock.isReadLockedByThisThread();
    }

    /**
     * Executes a {@code runnable} in an "impatient" mode.
     * In this mode any attempt to call {@link #runReadAction(Runnable)}
     * would fail (i.e. throw {@link ApplicationUtil.CannotRunReadActionException})
     * if there is a pending write action.
     */
    @Override
    public void executeByImpatientReader(@RequiredReadAction Runnable runnable) throws ApplicationUtil.CannotRunReadActionException {
        if (isDispatchThread()) {
            runnable.run();
        }
        else {
            myLock.executeByImpatientReader(runnable);
        }
    }

    @Override
    public boolean isWriteActionInProgress() {
        return myLock.isWriteLocked();
    }

    @RequiredUIAccess
    @Override
    public boolean runProcessWithProgressSynchronously(
        Runnable process,
        String progressTitle,
        boolean canBeCanceled,
        boolean shouldShowModalWindow,
        @Nullable ComponentManager project,
        JComponent parentComponent,
        LocalizeValue cancelText
    ) {
        if (isDispatchThread() && isWriteAccessAllowed()
            // Disallow running process in separate thread from under write action.
            // The thread will deadlock trying to get read action otherwise.
        ) {
            LOG.debug("Starting process with progress from within write action makes no sense");
            try {
                ProgressManager.getInstance().runProcess(process, new EmptyProgressIndicator());
            }
            catch (ProcessCanceledException e) {
                // ok to ignore.
                return false;
            }
            return true;
        }

        CompletableFuture<ProgressWindow> progress = createProgressWindowAsyncIfNeeded(
            progressTitle,
            canBeCanceled,
            shouldShowModalWindow,
            project,
            parentComponent,
            cancelText
        );

        ProgressRunner<?> progressRunner = new ProgressRunner<>(process)
            .sync()
            .modal()
            .withProgress(progress);

        ProgressResult<?> result = wrapWithWriteIntent(progressRunner::submitAndGet);

        Throwable exception = result.getThrowable();
        if (!(exception instanceof ProcessCanceledException)) {
            ExceptionUtil.rethrowUnchecked(exception);
        }
        return !result.isCanceled();
    }

    public final CompletableFuture<ProgressWindow> createProgressWindowAsyncIfNeeded(
        String progressTitle,
        boolean canBeCanceled,
        boolean shouldShowModalWindow,
        @Nullable ComponentManager project,
        @Nullable JComponent parentComponent,
        LocalizeValue cancelText
    ) {
        if (UIAccess.isUIThread()) {
            return CompletableFuture.completedFuture(createProgressWindow(
                progressTitle,
                canBeCanceled,
                shouldShowModalWindow,
                project,
                parentComponent,
                cancelText
            ));
        }
        return CompletableFuture.supplyAsync(
            () -> createProgressWindow(
                progressTitle,
                canBeCanceled,
                shouldShowModalWindow,
                project,
                parentComponent,
                cancelText
            ),
            this::invokeLater
        );
    }

    public ProgressWindow createProgressWindow(
        String progressTitle,
        boolean canBeCanceled,
        boolean shouldShowModalWindow,
        @Nullable ComponentManager project,
        @Nullable JComponent parentComponent,
        LocalizeValue cancelText
    ) {
        ProgressWindow progress = new ProgressWindow(canBeCanceled, !shouldShowModalWindow, (Project) project, parentComponent, cancelText);
        // in case of abrupt application exit when 'ProgressManager.getInstance().runProcess(process, progress)' below
        // does not have a chance to run, and as a result the progress won't be disposed
        Disposer.register(this, progress);
        progress.setTitle(LocalizeValue.ofNullable(progressTitle));
        return progress;
    }

    protected void startWrite(Class clazz) {
        if (!myLock.isWriteThread()) {
            throw new IllegalStateException("Access is allowed from write thread only");
        }
        boolean nested = myLock.isWriteLocked();
        if (!nested) {
            myLock.requestWrite();
        }
        boolean locked = false;
        try {
            ActivityTracker.getInstance().inc();
            fireBeforeWriteActionStart(clazz);

            if (!nested) {
                int delay = ourDumpThreadsOnLongWriteActionWaiting;
                Future<?> reportSlowWrite = delay <= 0
                    ? null
                    : AppExecutorUtil.getAppScheduledExecutorService().scheduleWithFixedDelay(
                        () -> PerformanceWatcher.getInstance().dumpThreads("waiting", true),
                        delay,
                        delay,
                        TimeUnit.MILLISECONDS
                    );
                long t = LOG.isDebugEnabled() ? System.currentTimeMillis() : 0;
                myLock.writeLock();
                if (LOG.isDebugEnabled()) {
                    long elapsed = System.currentTimeMillis() - t;
                    if (elapsed != 0) {
                        LOG.debug("Write action wait time: " + elapsed);
                    }
                }
                if (reportSlowWrite != null) {
                    reportSlowWrite.cancel(false);
                }
            }
            locked = true;
        }
        finally {
            if (!nested && !locked) {
                myLock.cancelWriteRequest();
            }
        }

        myWriteActionsStack.push(clazz);
        myWriteEpoch.incrementAndGet();
        fireWriteActionStarted(clazz);
    }

    protected void endWrite(Class clazz) {
        try {
            fireWriteActionFinished(clazz);
            // fire listeners before popping stack because if somebody starts write action in a listener,
            // there is a danger of unlocking the write lock before other listeners have been run (since write lock became non-reentrant).
        }
        finally {
            myWriteActionsStack.pop();
            if (myWriteActionsStack.size() == myWriteStackBase) {
                myLock.writeUnlock();
            }
            if (myWriteActionsStack.isEmpty()) {
                fireAfterWriteActionFinished(clazz);
            }
        }
    }

    @Override
    public void runWriteAction(Runnable action) {
        runWriteActionWithClass(action.getClass(), () -> {
            action.run();
            return null;
        });
    }

    @Override
    public <T> T runWriteAction(Supplier<T> computation) {
        return runWriteActionWithClass(computation.getClass(), computation::get);
    }

    @Override
    public <T, E extends Throwable> T runWriteAction(ThrowingSupplier<T, E> computation) throws E {
        return runWriteActionWithClass(computation.getClass(), computation);
    }

    @Override
    @RequiredReadAction
    public boolean hasWriteAction(Class<?> actionClass) {
        assertReadAccessAllowed();

        for (int i = myWriteActionsStack.size() - 1; i >= 0; i--) {
            Class<?> action = myWriteActionsStack.get(i);
            if (actionClass == action || ReflectionUtil.isAssignable(actionClass, action)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Runs a write action transferred to the calling thread, if one waits for it - a thread the transfer targets has to call it
     * while it waits for something itself.
     */
    public void pollTransferredWriteAction() {
        myLock.pollTransferredWriteAction();
    }

    @Override
    public long getWriteEpoch() {
        return myWriteEpoch.get();
    }

    @Override
    public <T extends @Nullable Object> T runAheadOfInput(Supplier<T> action) {
        return myLock.computeAheadOfInput(action);
    }

    @Override
    public <R, O> O runReadAndWriteAction(Class<?> actionClass, Supplier<R> read, Function<R, O> write) {
        if (myLock.isReadLockedByThisThread()) {
            throw new IllegalStateException("A write action can't start inside a read action: " + Thread.currentThread());
        }
        if (myLock.isWriteThread()) {
            R result = read.get();
            return runWriteActionWithClass(actionClass, () -> write.apply(result));
        }

        R result;
        long epoch;
        boolean upgraded = false;
        RWLock.ReadToken status = myLock.startRead();
        try {
            epoch = myWriteEpoch.get();
            result = read.get();
            upgraded = status != null && myLock.tryUpgradeToWriteIntent();
        }
        finally {
            if (status != null) {
                myLock.endRead(status);
            }
        }

        if (!upgraded) {
            myLock.writeIntentLock();
        }
        try {
            if (!upgraded && myWriteEpoch.get() != epoch) {
                result = read.get();
            }
            R value = result;
            return runWriteActionWithClass(actionClass, () -> write.apply(value));
        }
        finally {
            myLock.writeIntentUnlock();
        }
    }

    protected <T, E extends Throwable> T runWriteActionWithClass(
        Class<?> clazz,
        ThrowingSupplier<T, E> computable
    ) throws E {
        if (myLock.isWriteThread()) {
            startWrite(clazz);
            try {
                return computable.getWithException();
            }
            finally {
                endWrite(clazz);
            }
        }
        // acquire the write-intent lock first: this thread becomes the transient write thread,
        // then escalates to the full write lock in startWrite
        myLock.writeIntentLock();
        try {
            startWrite(clazz);
            try {
                return computable.getWithException();
            }
            finally {
                endWrite(clazz);
            }
        }
        finally {
            myLock.writeIntentUnlock();
        }
    }

    @Override
    public void acquireWriteIntentLock(String invokedClassFqn) {
        myLock.writeIntentLock();
    }

    @Override
    public void releaseWriteIntentLock() {
        myLock.writeIntentUnlock();
    }

    @Override
    public <T, E extends Throwable> T runUnlockingIntendedWrite(ThrowingSupplier<T, E> action) throws E {
        if (!myLock.isWriteThread()) {
            // a UI thread waiting inside its read action - a nested event loop, a modal progress - lets the read lock go
            // meanwhile: the task it waits for may need a write action
            if (!isDispatchThread() || !myLock.suspendRead()) {
                return action.getWithException();
            }
            try {
                return action.getWithException();
            }
            finally {
                myLock.resumeRead();
            }
        }
        if (myLock.isWriteLocked()) {
            return action.getWithException();
        }

        int holds = 0;
        while (myLock.isWriteThread()) {
            myLock.writeIntentUnlock();
            holds++;
        }
        // write-intent taken inside a read action of a UI thread gives the read lock back when released: it is let go as well
        boolean readSuspended = isDispatchThread() && myLock.suspendRead();
        myLock.suspendInputPriority();
        try {
            return action.getWithException();
        }
        finally {
            myLock.resumeInputPriority();
            if (readSuspended) {
                myLock.resumeRead();
            }
            for (int i = 0; i < holds; i++) {
                myLock.writeIntentLock();
            }
        }
    }

    @Override
    public void runIntendedWriteActionOnCurrentThread(Runnable action) {
        if (myLock.isWriteThread()) {
            action.run();
        }
        else {
            acquireWriteIntentLock(action.getClass().getName());
            try {
                action.run();
            }
            finally {
                releaseWriteIntentLock();
            }
        }
    }

    protected <T> T wrapWithWriteIntent(Supplier<T> action) {
        if (myLock.isWriteThread()) {
            return action.get();
        }
        acquireWriteIntentLock(action.getClass().getName());
        try {
            return action.get();
        }
        finally {
            releaseWriteIntentLock();
        }
    }

    @Override
    public boolean isWriteAccessAllowed() {
        return myLock.isWriteThread() && myLock.isWriteLocked();
    }

    @Override
    public boolean isCurrentWriteOnUIThread() {
        return false;
    }

    @Override
    public String toString() {
        return "Application" +
            (isDisposed() ? " (Disposed)" : "") +
            (ApplicationProperties.isInSandbox() ? " (Sandbox)" : "") +
            (isHeadlessEnvironment() ? " (Headless)" : "") +
            (isCommandLine() ? " (Command line)" : "");
    }
}
