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

package consulo.execution.unscramble;

import consulo.application.Application;
import consulo.execution.ExecutionManager;
import consulo.execution.executor.DefaultRunExecutor;
import consulo.execution.executor.Executor;
import consulo.execution.internal.AnalyzeStacktraceService;
import consulo.execution.ui.RunContentDescriptor;
import consulo.execution.ui.console.AnalyzeStackTraceFilter;
import consulo.execution.ui.console.ConsoleView;
import consulo.execution.ui.console.ConsoleViewContentType;
import consulo.execution.ui.console.ConsoleViewUtil;
import consulo.execution.ui.console.TextConsoleBuilder;
import consulo.execution.ui.console.TextConsoleBuilderFactory;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.clipboard.DataTransferType;
import consulo.ui.ex.CopyPasteManager;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import org.jspecify.annotations.Nullable;

import javax.swing.JComponent;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * @author yole
 */
public class AnalyzeStacktraceUtil {
    private AnalyzeStacktraceUtil() {
    }

    public static void printStacktrace(ConsoleView consoleView, String unscrambledTrace) {
        consoleView.clear();
        consoleView.print(unscrambledTrace + "\n", ConsoleViewContentType.ERROR_OUTPUT);
        consoleView.scrollTo(0);
    }

    @RequiredUIAccess
    public static CompletableFuture<@Nullable String> getTextInClipboard() {
        return CopyPasteManager.getInstance().getContentsAsync(DataTransferType.TEXT);
    }

    public interface ConsoleFactory {
        JComponent createConsoleComponent(ConsoleView consoleView, DefaultActionGroup toolbarActions);
    }

    @RequiredUIAccess
    public static void addConsole(Project project, @Nullable ConsoleFactory consoleFactory, String tabTitle, String text) {
        addConsole(project, consoleFactory, tabTitle, text, null);
    }

    /**
     * @param consoleFactory null to print the text. It is printed too where the swing component of a factory can not be shown
     */
    @RequiredUIAccess
    public static RunContentDescriptor addConsole(
        Project project,
        @Nullable ConsoleFactory consoleFactory,
        String tabTitle,
        String text,
        @Nullable Image icon
    ) {
        TextConsoleBuilder builder = TextConsoleBuilderFactory.getInstance().createBuilder(project);
        builder.filters(project.getExtensionList(AnalyzeStackTraceFilter.class));
        ConsoleView consoleView = builder.getConsole();

        ConsoleFactory swingFactory = Application.get().isUnifiedApplication() ? null : consoleFactory;
        DefaultActionGroup toolbarActions = new DefaultActionGroup();
        JComponent swingComponent = swingFactory == null ? null : swingFactory.createConsoleComponent(consoleView, toolbarActions);
        RunContentDescriptor descriptor = new RunContentDescriptor(consoleView, null, swingComponent, tabTitle, icon) {
            @Override
            public boolean isContentReuseProhibited() {
                return true;
            }
        };
        if (swingComponent == null) {
            descriptor.setUIComponent(createConsoleComponent(consoleView, toolbarActions));
        }

        for (AnAction action : consoleView.createConsoleActions()) {
            toolbarActions.add(action);
        }
        ConsoleViewUtil.enableReplaceActionForConsoleViewEditor(consoleView.getEditor());
        consoleView.getEditor().getSettings().setCaretRowShown(true);
        AnAction annotateAction =
            Application.get().getInstance(AnalyzeStacktraceService.class).createAnnotateStackTraceAction(consoleView);
        if (annotateAction != null) {
            toolbarActions.add(annotateAction);
        }

        Executor executor = DefaultRunExecutor.getRunExecutorInstance();
        ExecutionManager.getInstance(project).getContentManager().showRunContent(executor, descriptor);
        consoleView.allowHeavyFilters();
        if (swingComponent == null) {
            printStacktrace(consoleView, text);
        }
        return descriptor;
    }

    @RequiredUIAccess
    private static Component createConsoleComponent(ConsoleView consoleView, DefaultActionGroup toolbarActions) {
        Component consoleComponent = Objects.requireNonNull(consoleView.getUIComponent());

        ActionToolbar toolbar =
            ActionToolbarFactory.getInstance().createActionToolbar(ActionPlaces.UNKNOWN, toolbarActions, ActionToolbar.Style.VERTICAL);
        toolbar.setTargetUIComponent(consoleComponent);

        DockLayout layout = DockLayout.create(Space.NONE);
        layout.left(toolbar.getUIComponent());
        layout.center(consoleComponent);
        return layout;
    }
}
