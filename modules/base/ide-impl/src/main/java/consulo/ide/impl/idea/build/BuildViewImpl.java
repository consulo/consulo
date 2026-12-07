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
package consulo.ide.impl.idea.build;

import consulo.build.ui.BuildDescriptor;
import consulo.build.ui.BuildView;
import consulo.build.ui.BuildViewSettingsProvider;
import consulo.build.ui.event.BuildEvent;
import consulo.build.ui.event.OutputBuildEvent;
import consulo.build.ui.event.StartBuildEvent;
import consulo.build.ui.impl.internal.event.StartBuildEventImpl;
import consulo.build.ui.process.BuildProcessHandler;
import consulo.codeEditor.Editor;
import consulo.dataContext.DataSink;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.configuration.RunProfile;
import consulo.execution.runner.ExecutionEnvironment;
import consulo.execution.ui.console.ConsoleView;
import consulo.execution.ui.console.ConsoleViewContentType;
import consulo.execution.ui.console.Filter;
import consulo.execution.ui.console.HyperlinkInfo;
import consulo.execution.ui.console.ObservableConsoleView;
import consulo.process.ProcessHandler;
import consulo.process.event.ProcessEvent;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.layout.WrappedLayout;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import javax.swing.JComponent;
import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * The view of one build: its tree, whose root shows the console of the process. It is shown by the Build tool window, and by
 * a run configuration which builds in place of its console.
 *
 * @author VISTALL
 * @since 2026-12-07
 */
public class BuildViewImpl extends BuildTreeConsoleView implements BuildView, ObservableConsoleView {
    private final ConsoleView myConsole;
    private final WrappedLayout myRoot;

    private volatile boolean myTreeHidden;

    @RequiredUIAccess
    public BuildViewImpl(Project project, ConsoleView console, BuildDescriptor buildDescriptor) {
        super(project, buildDescriptor, console);
        myConsole = console;
        Disposer.register(this, console);

        myRoot = WrappedLayout.create();
        myRoot.set(super.getUIComponent());
    }

    @Override
    public void onEvent(Object buildId, BuildEvent event) {
        if (event instanceof OutputBuildEvent
            && (event.getParentId() == null || Objects.equals(event.getParentId(), myBuildDescriptor.getId()))) {
            // a console attached to the process has the output of the build itself already, and takes nothing here
            getConsoleHandler().addOutput(getBuildProgressRootNode(), buildId, event);
            return;
        }

        super.onEvent(buildId, event);

        if (event instanceof StartBuildEvent startBuildEvent) {
            myProject.getUIAccess().giveIfNeed(() -> onStartBuild(startBuildEvent));
        }
    }

    @RequiredUIAccess
    private void onStartBuild(StartBuildEvent event) {
        BuildViewSettingsProvider settings =
            event instanceof StartBuildEventImpl startBuildEvent ? startBuildEvent.getBuildViewSettingsProvider() : null;
        if (settings != null && settings.isExecutionViewHidden()) {
            myTreeHidden = true;
            myRoot.set(myConsole.getUIComponent());
        }

        if (!(myConsole instanceof BuildTextConsole)) {
            myBuildDescriptor.getExecutionFilters().forEach(myConsole::addMessageFilter);
        }

        BuildProcessHandler processHandler = myBuildDescriptor.getProcessHandler();
        if (processHandler == null) {
            return;
        }

        myConsole.attachToProcess(processHandler);
        Consumer<? super ConsoleView> attachedConsoleConsumer = myBuildDescriptor.getAttachedConsoleConsumer();
        if (attachedConsoleConsumer != null) {
            attachedConsoleConsumer.accept(myConsole);
        }
        if (!processHandler.isStartNotified()) {
            processHandler.startNotify();
        }
    }

    @Override
    protected void fillData(DataSink sink) {
        super.fillData(sink);
        sink.set(ConsoleView.KEY, myConsole);
        ExecutionEnvironment environment = myBuildDescriptor.getExecutionEnvironment();
        if (environment != null) {
            sink.set(RunProfile.KEY, environment.getRunProfile());
            sink.set(ExecutionEnvironment.KEY, environment);
        }
    }

    @Override
    public @Nullable Component getUIComponent() {
        return myRoot;
    }

    @Override
    public boolean isFilteringEnabled() {
        return !myTreeHidden;
    }

    @Override
    public ActionGroup createFilteringActions() {
        return BuildTreeFilters.createFilteringActionsGroup(this);
    }

    @Override
    public void addChangeListener(ChangeListener listener, Disposable parent) {
        if (myConsole instanceof ObservableConsoleView observableConsole) {
            observableConsole.addChangeListener(listener, parent);
        }
    }

    @Override
    public void print(String text, ConsoleViewContentType contentType) {
        myConsole.print(text, contentType);
    }

    @Override
    public void clear() {
        myConsole.clear();
    }

    @Override
    public void scrollTo(int offset) {
        myConsole.scrollTo(offset);
    }

    @Override
    public void attachToProcess(ProcessHandler processHandler) {
        myConsole.attachToProcess(processHandler);
    }

    @Override
    public boolean isOutputPaused() {
        return myConsole.isOutputPaused();
    }

    @Override
    public void setOutputPaused(boolean value) {
        myConsole.setOutputPaused(value);
    }

    @Override
    public boolean hasDeferredOutput() {
        return myConsole.hasDeferredOutput();
    }

    @Override
    public void performWhenNoDeferredOutput(Runnable runnable) {
        myConsole.performWhenNoDeferredOutput(runnable);
    }

    @Override
    public void setHelpId(String helpId) {
        myConsole.setHelpId(helpId);
    }

    @Override
    public void addMessageFilter(Filter filter) {
        myConsole.addMessageFilter(filter);
    }

    @Override
    public void printHyperlink(String hyperlinkText, @Nullable HyperlinkInfo info) {
        myConsole.printHyperlink(hyperlinkText, info);
    }

    @Override
    public int getContentSize() {
        return myConsole.getContentSize();
    }

    @Override
    public boolean canPause() {
        return myConsole.canPause();
    }

    @Override
    public void allowHeavyFilters() {
        myConsole.allowHeavyFilters();
    }

    @Override
    public void requestScrollingToEnd() {
        myConsole.requestScrollingToEnd();
    }

    @Override
    public void setProcessTextFilter(@Nullable BiPredicate<ProcessEvent, Key> filter) {
        myConsole.setProcessTextFilter(filter);
    }

    @Override
    public @Nullable BiPredicate<ProcessEvent, Key> getProcessTextFilter() {
        return myConsole.getProcessTextFilter();
    }

    @Override
    public @Nullable Editor getEditor() {
        return myConsole.getEditor();
    }

    @Override
    @RequiredUIAccess
    public JComponent getComponent() {
        return (JComponent) TargetAWT.to(getUIComponent());
    }

    @Override
    @RequiredUIAccess
    public JComponent getPreferredFocusableComponent() {
        return (JComponent) TargetAWT.to(getUIPreferredFocusableComponent());
    }
}
