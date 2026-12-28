// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.codeStyle.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.util.CachedValueProvider;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.component.util.ModificationTracker;
import consulo.component.util.SimpleModificationTracker;
import consulo.language.codeStyle.CodeStyleFileLayer;
import consulo.language.codeStyle.CodeStyleSettingsModifier;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.LanguageCachedValueUtil;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.collection.ArrayUtil;
import consulo.util.concurrent.CancellablePromise;
import consulo.util.lang.ObjectUtil;

import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

class CodeStyleCachedValueProvider implements CachedValueProvider<CodeStyleSettings> {
    private final static Logger LOG = Logger.getInstance(CodeStyleCachedValueProvider.class);

    private final static int MAX_COMPUTATION_THREADS = 10;

    private final WeakReference<PsiFile> myFileRef;
    private final AsyncComputation myComputation;
    private final Lock myComputationLock = new ReentrantLock();

    private final static ExecutorService ourExecutorService =
        AppExecutorUtil.createBoundedApplicationPoolExecutor("CodeStyleCachedValueProvider", MAX_COMPUTATION_THREADS);

    CodeStyleCachedValueProvider(PsiFile file) {
        myFileRef = new WeakReference<>(file);
        myComputation = new AsyncComputation();
    }

    boolean isExpired() {
        return myFileRef.get() == null || myComputation.isExpired();
    }

    CodeStyleSettings tryGetSettings() {
        try {
            PsiFile file = getReferencedPsi();
            myComputation.finishInWriteAction();
            if (myComputationLock.tryLock()) {
                try {
                    return LanguageCachedValueUtil.getCachedValue(file, this);
                }
                finally {
                    myComputationLock.unlock();
                }
            }
            else {
                return null;
            }
        }
        catch (OutdatedFileReferenceException e) {
            LOG.error(e);
            return null;
        }
    }

    void scheduleWhenComputed(Runnable runnable) {
        myComputation.schedule(runnable);
    }

    @Override
    @RequiredReadAction
    public @Nullable Result<CodeStyleSettings> compute() {
        CodeStyleSettings settings = myComputation.getCurrResult();
        if (settings != null) {
            logCached(getReferencedPsi(), settings);
            return new Result<>(settings, getDependencies(myComputation));
        }
        return null;
    }

    public void cancelComputation() {
        myComputation.cancel();
    }

    Object[] getDependencies(AsyncComputation computation) {
        // the ones of the modifiers count also when nothing was changed, a file which was missing may appear
        List<Object> dependencies = new ArrayList<>();
        Dependencies computed = computation.myDependencies;
        for (Dependency dependency : computed.list()) {
            dependencies.add(dependency.tracker());
        }
        // the cache looks at the trackers only from now on, this one knows what was changed during the computation
        dependencies.add(computed);
        dependencies.add(computation.getTracker());
        return ArrayUtil.toObjectArray(dependencies);
    }

    @RequiredReadAction
    private static void logCached(PsiFile file, CodeStyleSettings settings) {
        LOG.debug(String.format(
            "File: %s (%s), cached: %s, tracker: %d",
            file.getName(),
            Integer.toHexString(file.hashCode()),
            settings,
            settings.getModificationTracker().getModificationCount()
        ));
    }

    /**
     * @param stamp the modification count the result was computed with
     */
    private record Dependency(ModificationTracker tracker, long stamp) {
        static Dependency of(ModificationTracker tracker) {
            return new Dependency(tracker, tracker.getModificationCount());
        }

        boolean isChanged() {
            return tracker.getModificationCount() != stamp;
        }
    }

    private record Dependencies(List<Dependency> list) implements ModificationTracker {
        boolean isChanged() {
            for (Dependency dependency : list) {
                if (dependency.isChanged()) {
                    return true;
                }
            }
            return false;
        }

        /**
         * @return a negative value, which is never up to date, as soon as something is changed
         */
        @Override
        public long getModificationCount() {
            return isChanged() ? -1 : 0;
        }
    }

    /**
     * Always contains some result which can be obtained by {@code getCurrResult()} method. Listeners are notified after
     * the computation is finished and {@code getCurrResult()} contains a stable computed value.
     */
    private final class AsyncComputation {
        // for the three fields below
        private final Object myStateLock = new Object();
        // from the start of a computation until everybody is told about its result, which happens later on the ui thread
        private boolean myIsActive;
        // number of the last started computation, only that one tells about the result
        private int myLastRun;
        private List<Runnable> myScheduledRunnables = new ArrayList<>();
        private volatile CodeStyleSettings myCurrResult;
        private volatile Dependencies myDependencies;
        // the result is being computed, or will be in background
        private volatile boolean myIsRunning;
        // the last computation was cancelled, the result is the one before it
        private volatile boolean myIsCancelled;
        // started in background and not done yet
        private volatile boolean myIsPending;
        private final CodeStyleSettingsManager mySettingsManager;
        private final SimpleModificationTracker myTracker = new SimpleModificationTracker();
        private final Project myProject;
        private CancellablePromise<Void> myPromise;

        private AsyncComputation() {
            myProject = getReferencedPsi().getProject();
            mySettingsManager = CodeStyleSettingsManager.getInstance(myProject);
            //noinspection deprecation
            myCurrResult = mySettingsManager.getCurrentSettings();
            myDependencies = new Dependencies(getSettingsDependencies(myCurrResult));
        }

        private List<Dependency> getSettingsDependencies(CodeStyleSettings settings) {
            return List.of(Dependency.of(settings.getModificationTracker()), Dependency.of(mySettingsManager.getModificationTracker()));
        }

        /**
         * Who changes a file, a formatter for example, can't wait for the background and must not take the settings of the project.
         */
        private void finishInWriteAction() {
            if (myIsPending && Application.get().isWriteAccessAllowed()) {
                computeSettings();
            }
        }

        private void start(int run) {
            myIsCancelled = false;
            myIsRunning = true;
            if (isRunOnBackground()) {
                myIsPending = true;
                myPromise = ReadAction.nonBlocking(this::computeSettings)
                    .expireWith(myProject)
                    .expireWhen(() -> myFileRef.get() == null)
                    .finishOnUiThread(Application::getNoneModalityState, val -> notifyCachedValueComputed(run))
                    .submit(ourExecutorService);
            }
            else {
                boolean finished = false;
                try {
                    ReadAction.run(this::computeSettings);
                    finished = true;
                }
                finally {
                    if (!finished) {
                        // the next one who asks starts again, and somebody may still wait for the computation before this one
                        myIsCancelled = true;
                        myIsRunning = false;
                        notifyLater(run);
                    }
                }
                notifyOnEdt(run);
            }
        }

        public void cancel() {
            if (myPromise != null && !myPromise.isDone()) {
                myPromise.cancel();
            }
            myCurrResult = null;
        }

        public boolean isExpired() {
            return myCurrResult == null;
        }

        private void schedule(Runnable runnable) {
            synchronized (myStateLock) {
                if (myIsActive) {
                    myScheduledRunnables.add(runnable);
                    return;
                }
            }
            runnable.run();
        }

        private boolean isRunOnBackground() {
            Application application = Application.get();
            return !application.isUnitTestMode() && !application.isHeadlessEnvironment()
                && application.isDispatchThread() && !application.isWriteAccessAllowed();
        }

        private void notifyOnEdt(int run) {
            Application application = Application.get();
            if (application.isDispatchThread() && !application.isWriteAccessAllowed()) {
                notifyCachedValueComputed(run);
            }
            else {
                notifyLater(run);
            }
        }

        private void notifyLater(int run) {
            Application application = Application.get();
            application.invokeLater(() -> notifyCachedValueComputed(run), application.getAnyModalityState());
        }

        @RequiredReadAction
        private void computeSettings() {
            PsiFile file = myFileRef.get();
            if (file == null) {
                LOG.warn("PSI file has expired, cancelling computation");
                cancel();
                myIsRunning = false;
                return;
            }
            try {
                myComputationLock.lock();
                if (LOG.isDebugEnabled()) {
                    LOG.debug("Computation started for " + file.getName());
                }
                @SuppressWarnings("deprecation") CodeStyleSettings currSettings = mySettingsManager.getCurrentSettings();
                List<Dependency> dependencies = new ArrayList<>(getSettingsDependencies(currSettings));
                if (currSettings != mySettingsManager.getTemporarySettings()) {
                    CodeStyleFileLayer layer = createLayer(currSettings, file, dependencies);
                    if (layer != null) {
                        currSettings = currSettings.withFileLayer(layer);
                    }
                }
                myDependencies = new Dependencies(dependencies);
                myCurrResult = currSettings;
                myIsPending = false;
                myIsRunning = false;
                myTracker.incModificationCount();
                if (LOG.isDebugEnabled()) {
                    LOG.debug("Computation ended for " + file.getName());
                }
            }
            finally {
                myComputationLock.unlock();
            }
        }

        @RequiredReadAction
        private static @Nullable CodeStyleFileLayer createLayer(
            CodeStyleSettings settings,
            PsiFile file,
            List<Dependency> dependencies
        ) {
            return file.getProject()
                .getApplication()
                .getExtensionPoint(CodeStyleSettingsModifier.class)
                .computeSafeIfAny(modifier -> {
                    CodeStyleFileLayer layer = new CodeStyleFileLayer(modifier);
                    modifier.modifySettings(layer, settings, file);
                    for (ModificationTracker dependency : layer.getDependencies()) {
                        dependencies.add(Dependency.of(dependency));
                    }
                    return layer.isEmpty() ? null : layer;
                });
        }

        /**
         * While the computation is active its result is given without a new one. But the ui thread may need long to end it, and what the
         * result depends on may be changed meanwhile. The old result must not be given then, it would be cached as an up to date one.
         */
        public @Nullable CodeStyleSettings getCurrResult() {
            boolean outdated = !myIsRunning && (myIsCancelled || myDependencies.isChanged());
            int run;
            synchronized (myStateLock) {
                if (myIsActive && !outdated) {
                    return myCurrResult;
                }
                myIsActive = true;
                run = ++myLastRun;
            }
            start(run);
            return myCurrResult;
        }

        private SimpleModificationTracker getTracker() {
            return myTracker;
        }

        private void reset(int run) {
            List<Runnable> runnables;
            synchronized (myStateLock) {
                if (run != myLastRun) {
                    return;
                }
                myIsActive = false;
                runnables = takeScheduledRunnables();
            }
            runnables.forEach(Runnable::run);
        }

        private List<Runnable> takeScheduledRunnables() {
            List<Runnable> runnables = myScheduledRunnables;
            myScheduledRunnables = new ArrayList<>();
            return runnables;
        }

        private void notifyCachedValueComputed(int run) {
            List<Runnable> runnables;
            synchronized (myStateLock) {
                if (run != myLastRun) {
                    return;
                }
                runnables = takeScheduledRunnables();
            }
            runnables.forEach(Runnable::run);
            if (!myProject.isDisposed()) {
                ObjectUtil.consumeIfNotNull(myFileRef.get(), file -> {
                    CodeStyleSettingsManager settingsManager = CodeStyleSettingsManager.getInstance(myProject);
                    settingsManager.fireCodeStyleSettingsChanged(file);
                });
            }
            reset(run);
        }
    }

    private PsiFile getReferencedPsi() {
        PsiFile file = myFileRef.get();
        if (file == null) {
            throw new OutdatedFileReferenceException();
        }
        return file;
    }

    //
    // Check provider equivalence by file ref. Other fields make no sense since AsyncComputation is a stateful object
    // whose state (active=true->false) changes over time due to long computation.
    //
    @Override
    @SuppressWarnings("EqualsHashCode")
    public boolean equals(@Nullable Object obj) {
        return obj == this
            || obj instanceof CodeStyleCachedValueProvider that && Objects.equals(this.myFileRef.get(), that.myFileRef.get());
    }

    static class OutdatedFileReferenceException extends RuntimeException {
        OutdatedFileReferenceException() {
            super("Outdated file reference used to obtain settings");
        }
    }
}
