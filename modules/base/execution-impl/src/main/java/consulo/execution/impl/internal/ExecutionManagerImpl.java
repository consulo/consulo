/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.execution.impl.internal;

import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.SaveAndSyncHandler;
import consulo.component.ProcessCanceledException;
import consulo.application.platform.PlatformTarget;
import consulo.application.platform.PlatformTargetManager;
import consulo.dataContext.DataContext;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.*;
import consulo.execution.configuration.*;
import consulo.execution.event.ExecutionListener;
import consulo.execution.executor.Executor;
import consulo.execution.executor.ExecutorRegistry;
import consulo.execution.impl.internal.configuration.RunManagerImpl;
import consulo.execution.internal.RunManagerConfig;
import consulo.execution.internal.RunManagerEx;
import consulo.execution.localize.ExecutionLocalize;
import consulo.execution.runner.ExecutionEnvironment;
import consulo.execution.runner.ExecutionEnvironmentBuilder;
import consulo.execution.runner.ProgramRunner;
import consulo.execution.runner.RunnerRegistry;
import consulo.execution.ui.RunContentDescriptor;
import consulo.execution.ui.RunContentManager;
import consulo.execution.ui.layout.RunnerLayoutUi;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.localize.CommonLocalize;
import consulo.process.ExecutionException;
import consulo.process.ProcessHandler;
import consulo.process.ProcessHandlerStopper;
import consulo.process.event.ProcessEvent;
import consulo.process.event.ProcessListener;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.DialogWrapper;
import consulo.ui.ex.awt.Messages;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.Lists;
import consulo.util.collection.SmartList;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.StringUtil;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;

@Singleton
@ServiceImpl
public class ExecutionManagerImpl implements ExecutionManager, Disposable {
    private record RunInfo(RunContentDescriptor descriptor, RunnerAndConfigurationSettings settings, ProgramRunner<?> runner,
                           Executor executor) {
    }

    private record InProgressEntry(String executorId, String runnerId) {
    }

    private static final Logger LOG = Logger.getInstance(ExecutionManagerImpl.class);
    private static final ProcessHandler[] EMPTY_PROCESS_HANDLERS = new ProcessHandler[0];

    private final Application myApplication;
    private final Project myProject;

    private final Provider<RunContentManager> myContentManager;
    private final List<RunInfo> myRunningConfigurations = Lists.newLockFreeCopyOnWriteList();
    private final Set<InProgressEntry> myInProgress = ConcurrentHashMap.newKeySet();

    @SuppressWarnings("MethodOverridesStaticMethodOfSuperclass")

    public static ExecutionManagerImpl getInstance(Project project) {
        return (ExecutionManagerImpl) project.getInstance(ExecutionManager.class);
    }

    @Inject
    ExecutionManagerImpl(Application application,
                         Project project,
                         Provider<RunContentManager> contentManager) {
        myApplication = application;
        myProject = project;
        myContentManager = contentManager;
    }

    public static void stopProcess(@Nullable RunContentDescriptor descriptor) {
        stopProcess(descriptor != null ? descriptor.getProcessHandler() : null);
    }

    public static void stopProcess(@Nullable ProcessHandler processHandler) {
        if (processHandler == null) {
            return;
        }

        ProcessHandlerStopper.stop(processHandler);
    }

    @Override
    public void dispose() {
        for (RunInfo trinity : myRunningConfigurations) {
            Disposer.dispose(trinity.descriptor());
        }
        myRunningConfigurations.clear();
    }


    @Override
    public RunContentManager getContentManager() {
        return myContentManager.get();
    }


    @Override
    public ProcessHandler[] getRunningProcesses() {
        List<ProcessHandler> handlers = null;
        for (RunContentDescriptor descriptor : getContentManager().getAllDescriptors()) {
            ProcessHandler processHandler = descriptor.getProcessHandler();
            if (processHandler != null) {
                if (handlers == null) {
                    handlers = new SmartList<>();
                }
                handlers.add(processHandler);
            }
        }
        return handlers == null ? EMPTY_PROCESS_HANDLERS : handlers.toArray(new ProcessHandler[handlers.size()]);
    }

    private void compileAndRun(UIAccess uiAccess,
                               Runnable runnable,
                               ExecutionEnvironment environment,
                               @Nullable Runnable onCancelRunnable) {
        Runnable startRunnable = () -> connectPlatformThenRun(uiAccess, runnable, environment, onCancelRunnable);
        long id = environment.getExecutionId();
        if (id == 0) {
            environment.assignNewExecutionId();
        }

        RunProfile profile = environment.getRunProfile();
        if (!(profile instanceof RunConfiguration)) {
            startRunnable.run();
            return;
        }

        RunConfiguration runConfiguration = (RunConfiguration) profile;
        List<BeforeRunTask> beforeRunTasks = RunManagerEx.getInstanceEx(myProject).getBeforeRunTasks(runConfiguration);
        if (beforeRunTasks.isEmpty()) {
            startRunnable.run();
        }
        else {
            DataContext context = environment.getDataContext();
            DataContext projectContext = context != null ? context : DataContext.builder().add(Project.KEY, myProject).build();

            CompletableFuture<Void> result = new CompletableFuture<>();

            runBeforeTask(beforeRunTasks, 0, environment, uiAccess, projectContext, runConfiguration, result);

            result.whenComplete((value, error) -> {
                if (error != null) {
                    if (onCancelRunnable != null) {
                        uiAccess.give(onCancelRunnable);
                    }
                    return;
                }

                uiAccess.give(() -> {
                    if (myProject.isDisposed()) {
                        return;
                    }

                    RunnerAndConfigurationSettings settings = environment.getRunnerAndConfigurationSettings();
                    ConfigurationType configurationType = settings == null ? null : settings.getType();

                    boolean canRunAnyway = configurationType == null
                        || configurationType.isDumbAware()
                        || !DumbService.isDumb(myProject);

                    if (canRunAnyway) {
                        startRunnable.run();
                    }
                    else {
                        // important! Do not use DumbService.smartInvokeLater here because it depends on modality state
                        // and execution of startRunnable could be skipped if modality state check fails
                        DumbService.getInstance(myProject).runWhenSmart(startRunnable);
                    }
                });
            });
        }
    }

    /**
     * Everything of a project runs on the machine the project lives on - a remote one which is not connected (any more)
     * connects first, starting a run is the user asking for that machine.
     */
    private void connectPlatformThenRun(UIAccess uiAccess,
                                        Runnable startRunnable,
                                        ExecutionEnvironment environment,
                                        @Nullable Runnable onCancelRunnable) {
        String platformTargetId = myProject.getPlatformTargetId();
        PlatformTarget target = platformTargetId == null
            ? null
            : myProject.getApplication().getInstance(PlatformTargetManager.class).findTarget(platformTargetId);
        if (target == null || target.getPlatform() != null) {
            startRunnable.run();
            return;
        }

        target.connect().whenCompleteAsync((platform, error) -> {
            if (myProject.isDisposed()) {
                return;
            }
            if (error != null) {
                Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                ExecutionUtil.handleExecutionError(environment, new ExecutionException(cause.getMessage(), cause));
                if (onCancelRunnable != null) {
                    onCancelRunnable.run();
                }
                return;
            }
            startRunnable.run();
        }, uiAccess);
    }

    private void runBeforeTask(List<BeforeRunTask> beforeRunTasks,
                               int index,
                               ExecutionEnvironment environment,
                               UIAccess uiAccess,
                               DataContext dataContext,
                               RunConfiguration runConfiguration,
                               CompletableFuture<Void> finishResult) {
        if (beforeRunTasks.size() == index) {
            finishResult.complete(null);
            return;
        }

        if (myProject.isDisposed()) {
            return;
        }

        BeforeRunTask task = beforeRunTasks.get(index);

        BeforeRunFragment<BeforeRunTask> fragment = BeforeRunFragments.find(myProject, task);
        if (fragment == null) {
            LOG.warn("Cannot find BeforeRunFragment for " + task.getClass().getName());
            runBeforeTask(beforeRunTasks, index + 1, environment, uiAccess, dataContext, runConfiguration, finishResult);
            return;
        }

        myApplication.executeOnPooledThread(
            () -> fragment.executeAsync(uiAccess, dataContext, runConfiguration, environment, task)
                .whenComplete((value, error) -> {
                    if (error == null) {
                        runBeforeTask(beforeRunTasks, index + 1, environment, uiAccess, dataContext, runConfiguration, finishResult);
                    }
                    else {
                        finishResult.completeExceptionally(error);
                    }
                })
        );
    }

    @RequiredUIAccess
    @Override
    public void startRunProfile(RunProfileStarter starter,
                                RunProfileState state,
                                ExecutionEnvironment environment) {
        UIAccess.assertIsUIThread();

        Project project = environment.getProject();
        RunContentDescriptor reuseContent = getContentManager().getReuseContent(environment);
        if (reuseContent != null) {
            reuseContent.setExecutionId(environment.getExecutionId());
            environment.setContentToReuse(reuseContent);
        }

        Executor executor = environment.getExecutor();
        project.getMessageBus().syncPublisher(ExecutionListener.class).processStartScheduled(executor.getId(), environment);

        InProgressEntry entry = new InProgressEntry(executor.getId(), environment.getRunner().getRunnerId());

        myInProgress.add(entry);

        Runnable startRunnable;
        startRunnable = () -> {
            if (project.isDisposed()) {
                return;
            }

            RunProfile profile = environment.getRunProfile();
            project.getMessageBus().syncPublisher(ExecutionListener.class).processStarting(executor.getId(), environment);

            Consumer<Throwable> errorHandler = e -> {
                if (!(e instanceof ProcessCanceledException)) {
                    ExecutionException error = e instanceof ExecutionException ? (ExecutionException) e : new ExecutionException(e);
                    ExecutionUtil.handleExecutionError(
                        project,
                        ExecutionManager.getInstance(project)
                            .getContentManager()
                            .getToolWindowIdByEnvironment(environment),
                        profile,
                        error
                    );
                }
                LOG.info(e);
                processNotStarted(entry, executor, environment, e);
            };

            try {
                starter.executeAsync(state, environment).whenComplete((descriptor, throwable) -> project.getUIAccess().execute(() -> {
                    if (throwable != null) {
                        errorHandler.accept(throwable);
                    }
                    else if (descriptor != null) {
                        RunInfo info = new RunInfo(descriptor, environment.getRunnerAndConfigurationSettings(), environment.getRunner(), executor);
                        myRunningConfigurations.add(info);
                        Disposer.register(descriptor, () -> myRunningConfigurations.remove(info));

                        RunContentManager contentManager = getContentManager();

                        String toolWindowId = contentManager.getContentDescriptorToolWindowId(environment);
                        if (toolWindowId != null) {
                            descriptor.setContentToolWindowId(toolWindowId);
                        }

                        contentManager.showRunContent(executor, descriptor, environment.getContentToReuse());
                        ProcessHandler processHandler = descriptor.getProcessHandler();
                        if (processHandler != null) {
                            if (!processHandler.isStartNotified()) {
                                project.getMessageBus().syncPublisher(ExecutionListener.class)
                                    .processStarting(executor.getId(), environment, processHandler);
                                processHandler.startNotify();
                            }

                            myInProgress.remove(entry);

                            project.getMessageBus().syncPublisher(ExecutionListener.class).processStarted(executor.getId(), environment, processHandler);

                            ProcessExecutionListener listener =
                                new ProcessExecutionListener(project, executor.getId(), environment, processHandler, descriptor);
                            processHandler.addProcessListener(listener);

                            // Since we cannot guarantee that the listener is added before process handled is start notified,
                            // we have to make sure the process termination events are delivered to the clients.
                            // Here we check the current process state and manually deliver events, while
                            // the ProcessExecutionListener guarantees each such event is only delivered once
                            // either by this code, or by the ProcessHandler.

                            boolean terminating = processHandler.isProcessTerminating();
                            boolean terminated = processHandler.isProcessTerminated();
                            if (terminating || terminated) {
                                listener.processWillTerminate(new ProcessEvent(processHandler), false /*doesn't matter*/);

                                if (terminated) {
                                    //noinspection ConstantConditions
                                    listener.processTerminated(new ProcessEvent(
                                        processHandler,
                                        processHandler.isStartNotified() ? ObjectUtil.notNull(processHandler.getExitCode(), -1) : -1
                                    ));
                                }
                            }
                        }
                        environment.setContentToReuse(descriptor);
                    }
                    else {
                        processNotStarted(entry, executor, environment, null);
                    }
                }));
            }
            catch (Throwable e) {
                errorHandler.accept(e);
            }
        };

        compileAndRun(project.getUIAccess(), startRunnable, environment, () -> {
            if (!project.isDisposed()) {
                processNotStarted(entry, executor, environment, null);
            }
        });
    }

    /**
     * A run which never produced a process leaves nothing to answer for it, so what marked it as starting has to
     * be taken back - an executor still counted as starting refuses every later run of the same configuration.
     */
    private void processNotStarted(
        InProgressEntry entry,
        Executor executor,
        ExecutionEnvironment environment,
        @Nullable Throwable cause
    ) {
        myInProgress.remove(entry);

        myProject.getMessageBus().syncPublisher(ExecutionListener.class).processNotStarted(executor.getId(), environment, cause);
    }

    @Override
    public void restartRunProfile(
        Project project,
        Executor executor,
        ExecutionTarget target,
        @Nullable RunnerAndConfigurationSettings configuration,
        @Nullable ProcessHandler processHandler,
        Consumer<ExecutionEnvironment> envCustomizer
    ) {
        ExecutionEnvironmentBuilder builder = createEnvironmentBuilder(project, executor, configuration);
        if (processHandler != null) {
            for (RunContentDescriptor descriptor : getContentManager().getAllDescriptors()) {
                if (descriptor.getProcessHandler() == processHandler) {
                    builder.contentToReuse(descriptor);
                    break;
                }
            }
        }

        ExecutionEnvironment executionEnvironment = builder.target(target).build();
        envCustomizer.accept(executionEnvironment);
        restartRunProfile(executionEnvironment);
    }


    private static ExecutionEnvironmentBuilder createEnvironmentBuilder(
        Project project,
        Executor executor,
        @Nullable RunnerAndConfigurationSettings configuration
    ) {
        ExecutionEnvironmentBuilder builder = new ExecutionEnvironmentBuilder(project, executor);

        ProgramRunner runner = RunnerRegistry.getInstance().getRunner(
            executor.getId(),
            configuration != null ? configuration.getConfiguration() : null
        );
        if (runner == null && configuration != null) {
            LOG.error("Cannot find runner for " + configuration.getName());
        }
        else if (runner != null) {
            assert configuration != null;
            builder.runnerAndSettings(runner, configuration);
        }
        return builder;
    }

    public static boolean isProcessRunning(@Nullable RunContentDescriptor descriptor) {
        ProcessHandler processHandler = descriptor == null ? null : descriptor.getProcessHandler();
        return processHandler != null && !processHandler.isProcessTerminated();
    }

    @Override
    public boolean isStarting(String executorId, String runnerId) {
        return myInProgress.contains(new InProgressEntry(executorId, runnerId));
    }

    @Override
    public void restartRunProfile(final ExecutionEnvironment environment) {
        RunnerAndConfigurationSettings configuration = environment.getRunnerAndConfigurationSettings();

        List<RunContentDescriptor> runningIncompatible =
            configuration == null ? Collections.emptyList() : getIncompatibleRunningDescriptors(configuration);

        RunContentDescriptor contentToReuse = environment.getContentToReuse();
        final List<RunContentDescriptor> runningOfTheSameType = new SmartList<>();
        if (configuration != null && configuration.isSingleton()) {
            runningOfTheSameType.addAll(getRunningDescriptorsOfTheSameConfigType(configuration));
        }
        else if (isProcessRunning(contentToReuse)) {
            runningOfTheSameType.add(contentToReuse);
        }

        List<RunContentDescriptor> runningToStop = ContainerUtil.concat(runningOfTheSameType, runningIncompatible);
        if (!runningToStop.isEmpty()) {
            if (configuration != null) {
                if (!runningOfTheSameType.isEmpty() &&
                    (runningOfTheSameType.size() > 1 || contentToReuse == null || runningOfTheSameType.get(0) != contentToReuse) &&
                    !userApprovesStopForSameTypeConfigurations(environment.getProject(), configuration.getName(), runningOfTheSameType.size())) {
                    return;
                }
                if (!runningIncompatible.isEmpty() && !userApprovesStopForIncompatibleConfigurations(
                    myProject,
                    configuration.getName(),
                    runningIncompatible
                )) {
                    return;
                }
            }

            for (RunContentDescriptor descriptor : runningToStop) {
                stopProcess(descriptor);
            }
        }

        scheduleOnUI(new Runnable() {
            @Override
            public void run() {
                if (ExecutorRegistry.getInstance().isStarting(environment)) {
                    scheduleOnUI(this, 100);
                    return;
                }

                for (RunContentDescriptor descriptor : runningOfTheSameType) {
                    ProcessHandler processHandler = descriptor.getProcessHandler();
                    if (processHandler != null && !processHandler.isProcessTerminated()) {
                        scheduleOnUI(this, 100);
                        return;
                    }
                }

                start(environment);
            }
        }, 50);
    }

    private void scheduleOnUI(Runnable runnable, long delayInMillis) {
        UIAccess uiAccess = myProject.getUIAccess();
        if (uiAccess.isValid()) {
            uiAccess.getScheduler().schedule(runnable, delayInMillis, TimeUnit.MILLISECONDS);
        }
    }

    private static void start(ExecutionEnvironment environment) {
        RunnerAndConfigurationSettings settings = environment.getRunnerAndConfigurationSettings();
        ProgramRunnerUtil.executeConfiguration(environment, settings != null && settings.isEditBeforeRun(), true);
    }

    private static boolean userApprovesStopForSameTypeConfigurations(Project project, String configName, int instancesCount) {
        RunManagerImpl runManager = RunManagerImpl.getInstanceImpl(project);
        final RunManagerConfig config = runManager.getConfig();
        if (!config.isRestartRequiresConfirmation()) {
            return true;
        }

        DialogWrapper.DoNotAskOption option = new DialogWrapper.DoNotAskOption() {
            @Override
            public boolean isToBeShown() {
                return config.isRestartRequiresConfirmation();
            }

            @Override
            public void setToBeShown(boolean value, int exitCode) {
                config.setRestartRequiresConfirmation(value);
            }

            @Override
            public boolean canBeHidden() {
                return true;
            }

            @Override
            public boolean shouldSaveOptionsOnCancel() {
                return false;
            }
        };
        return Messages.showOkCancelDialog(
            project,
            ExecutionLocalize.rerunSingletonConfirmationMessage(configName, instancesCount).get(),
            ExecutionLocalize.processIsRunningDialogTitle(configName).get(),
            ExecutionLocalize.rerunConfirmationButtonText().get(),
            CommonLocalize.buttonCancel().get(),
            Messages.getQuestionIcon(),
            option) == Messages.OK;
    }

    private static boolean userApprovesStopForIncompatibleConfigurations(
        Project project,
        String configName,
        List<RunContentDescriptor> runningIncompatibleDescriptors
    ) {
        RunManagerImpl runManager = RunManagerImpl.getInstanceImpl(project);
        final RunManagerConfig config = runManager.getConfig();
        if (!config.isRestartRequiresConfirmation()) {
            return true;
        }

        DialogWrapper.DoNotAskOption option = new DialogWrapper.DoNotAskOption() {
            @Override
            public boolean isToBeShown() {
                return config.isRestartRequiresConfirmation();
            }

            @Override
            public void setToBeShown(boolean value, int exitCode) {
                config.setRestartRequiresConfirmation(value);
            }

            @Override
            public boolean canBeHidden() {
                return true;
            }

            @Override
            public boolean shouldSaveOptionsOnCancel() {
                return false;
            }


            @Override
            public LocalizeValue getDoNotShowMessage() {
                return CommonLocalize.dialogOptionsDoNotShow();
            }
        };

        StringBuilder names = new StringBuilder();
        for (RunContentDescriptor descriptor : runningIncompatibleDescriptors) {
            String name = descriptor.getDisplayName();
            if (names.length() > 0) {
                names.append(", ");
            }
            names.append(
                StringUtil.isEmpty(name) ? ExecutionLocalize.runConfigurationNoName().get()
                    : String.format("'%s'", name)
            );
        }

        //noinspection DialogTitleCapitalization
        return Messages.showOkCancelDialog(
            project,
            ExecutionLocalize.stopIncompatibleConfirmationMessage(
                configName,
                names.toString(),
                runningIncompatibleDescriptors.size()
            ).get(),
            ExecutionLocalize.incompatibleConfigurationIsRunningDialogTitle(runningIncompatibleDescriptors.size()).get(),
            ExecutionLocalize.stopIncompatibleConfirmationButtonText().get(),
            CommonLocalize.buttonCancel().get(),
            Messages.getQuestionIcon(),
            option
        ) == Messages.OK;
    }


    private List<RunContentDescriptor> getRunningDescriptorsOfTheSameConfigType(RunnerAndConfigurationSettings configurationAndSettings) {
        return getRunningDescriptors(runningConfigurationAndSettings -> configurationAndSettings == runningConfigurationAndSettings);
    }


    private List<RunContentDescriptor> getIncompatibleRunningDescriptors(RunnerAndConfigurationSettings configurationAndSettings) {
        RunConfiguration configurationToCheckCompatibility = configurationAndSettings.getConfiguration();
        return getRunningDescriptors(runningConfigurationAndSettings -> {
            RunConfiguration runningConfiguration =
                runningConfigurationAndSettings == null ? null : runningConfigurationAndSettings.getConfiguration();
            if (runningConfiguration == null || !(runningConfiguration instanceof CompatibilityAwareRunProfile)) {
                return false;
            }
            return ((CompatibilityAwareRunProfile) runningConfiguration).mustBeStoppedToRun(configurationToCheckCompatibility);
        });
    }

    @Override

    public List<RunContentDescriptor> getRunningDescriptors(Predicate<? super RunnerAndConfigurationSettings> condition) {
        List<RunContentDescriptor> result = new SmartList<>();
        for (RunInfo runInfo : myRunningConfigurations) {
            if (condition.test(runInfo.settings())) {
                ProcessHandler processHandler = runInfo.descriptor().getProcessHandler();
                if (processHandler != null /*&& !processHandler.isProcessTerminating()*/ && !processHandler.isProcessTerminated()) {
                    result.add(runInfo.descriptor());
                }
            }
        }
        return result;
    }

    @Override

    public List<RunContentDescriptor> getDescriptors(Predicate<? super RunnerAndConfigurationSettings> condition) {
        List<RunContentDescriptor> result = new SmartList<>();
        for (RunInfo runInfo : myRunningConfigurations) {
            if (runInfo.settings() != null && condition.test(runInfo.settings())) {
                result.add(runInfo.descriptor());
            }
        }
        return result;
    }


    public Set<Executor> getExecutors(RunContentDescriptor descriptor) {
        Set<Executor> result = new HashSet<>();
        for (RunInfo runInfo : myRunningConfigurations) {
            if (descriptor == runInfo.descriptor()) {
                result.add(runInfo.executor());
            }
        }
        return result;
    }


    public Set<RunnerAndConfigurationSettings> getConfigurations(RunContentDescriptor descriptor) {
        Set<RunnerAndConfigurationSettings> result = new HashSet<>();
        for (RunInfo trinity : myRunningConfigurations) {
            if (descriptor == trinity.descriptor()) {
                result.add(trinity.settings());
            }
        }
        return result;
    }

    public static RunProfile getDelegatedRunProfile(RunConfiguration runConfiguration) {
        // TODO this is not implemented - return as is
        return runConfiguration;
    }

    private static class ProcessExecutionListener implements ProcessListener {

        private final Project myProject;

        private final String myExecutorId;

        private final ExecutionEnvironment myEnvironment;

        private final ProcessHandler myProcessHandler;

        private final RunContentDescriptor myDescriptor;

        private final AtomicBoolean myWillTerminateNotified = new AtomicBoolean();

        private final AtomicBoolean myTerminateNotified = new AtomicBoolean();

        public ProcessExecutionListener(Project project,
                                        String executorId,
                                        ExecutionEnvironment environment,
                                        ProcessHandler processHandler,
                                        RunContentDescriptor descriptor) {
            myProject = project;
            myExecutorId = executorId;
            myEnvironment = environment;
            myProcessHandler = processHandler;
            myDescriptor = descriptor;
        }

        @Override
        public void processTerminated(ProcessEvent event) {
            if (myProject.isDisposed()) {
                return;
            }
            if (!myTerminateNotified.compareAndSet(false, true)) {
                return;
            }

            myProject.getUIAccess().give(() -> {
                RunnerLayoutUi ui = myDescriptor.getRunnerLayoutUi();
                if (ui != null && !ui.isDisposed()) {
                    ui.updateActionsNow(myProject.getUIAccess());
                }
            });

            myProject.getMessageBus()
                .syncPublisher(ExecutionListener.class)
                .processTerminated(myExecutorId, myEnvironment, myProcessHandler, event.getExitCode());

            SaveAndSyncHandler saveAndSyncHandler = SaveAndSyncHandler.getInstance();
            saveAndSyncHandler.scheduleRefresh();
        }

        @Override
        public void processWillTerminate(ProcessEvent event, boolean shouldNotBeUsed) {
            if (myProject.isDisposed()) {
                return;
            }
            if (!myWillTerminateNotified.compareAndSet(false, true)) {
                return;
            }

            myProject.getMessageBus().syncPublisher(ExecutionListener.class).processTerminating(myExecutorId, myEnvironment, myProcessHandler);
        }
    }
}
