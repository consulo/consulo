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
package consulo.desktop.awt.execution.test;

import consulo.execution.test.impl.internal.ui.TestToolbarActions;
import consulo.application.Application;
import consulo.application.ui.action.DumbAwareToggleBooleanProperty;
import consulo.application.ui.action.ToggleBooleanProperty;
import consulo.disposer.Disposable;
import consulo.execution.configuration.RunConfiguration;
import consulo.execution.configuration.RunProfile;
import consulo.execution.test.FailedTestsNavigator;
import consulo.execution.test.TestConsoleProperties;
import consulo.execution.test.TestFrameworkRunningModel;
import consulo.execution.test.action.*;
import consulo.execution.test.export.ExportTestResultsAction;
import consulo.execution.test.localize.ExecutionTestLocalize;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.ex.OccurenceNavigator;
import consulo.ui.ex.action.*;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * @author anna
 * @since 2007-05-25
 */
public class ToolbarPanel extends JPanel implements OccurenceNavigator, Disposable {
    protected final TestTreeExpander myTreeExpander;
    private final AWTTestResultsPanel myParent;
    protected final FailedTestsNavigator myOccurenceNavigator;
    protected final ScrollToTestSourceAction myScrollToSource;
    private @Nullable ExportTestResultsAction myExportAction;

    private final List<ToggleModelAction> myActions = new ArrayList<>();

    public ToolbarPanel(TestConsoleProperties properties, AWTTestResultsPanel parent) {
        super(new BorderLayout());
        myParent = parent;
        myTreeExpander = new TestTreeExpander(parent::getTreeView);
        DefaultActionGroup actionGroup = new DefaultActionGroup();
        TestToolbarActions.addFilterAndSortActions(actionGroup, properties, myActions);
        actionGroup.addSeparator();

        AnAction action = CommonActionsManager.getInstance().createExpandAllAction(myTreeExpander, parent);
        action.getTemplatePresentation().setDescription(ExecutionTestLocalize.actionExpandTestText());
        actionGroup.add(action);

        action = CommonActionsManager.getInstance().createCollapseAllAction(myTreeExpander, parent);
        action.getTemplatePresentation().setDescription(ExecutionTestLocalize.actionCollapseTestText());
        actionGroup.add(action);

        actionGroup.addSeparator();
        CommonActionsManager actionsManager = CommonActionsManager.getInstance();
        myOccurenceNavigator = new FailedTestsNavigator();
        actionGroup.add(actionsManager.createPrevOccurenceAction(myOccurenceNavigator));
        actionGroup.add(actionsManager.createNextOccurenceAction(myOccurenceNavigator));

        Application.get().getExtensionPoint(ToggleModelActionProvider.class).forEach(actionProvider -> {
            ToggleModelAction toggleModelAction = actionProvider.createToggleModelAction(properties);
            myActions.add(toggleModelAction);
            actionGroup.add(toggleModelAction);
        });

        RunProfile configuration = properties.getConfiguration();
        if (configuration instanceof RunConfiguration runConfiguration) {
            myExportAction = ExportTestResultsAction.create(properties.getExecutor().getToolWindowId(), runConfiguration);
            actionGroup.addAction(myExportAction);
        }

        AnAction importAction = properties.createImportAction();
        if (importAction != null) {
            actionGroup.addAction(importAction);
        }

        DefaultActionGroup secondaryGroup = new DefaultActionGroup();
        secondaryGroup.setPopup(true);
        secondaryGroup.getTemplatePresentation().setIcon(PlatformIconGroup.generalGearplain());
        TestToolbarActions.addTrackActions(secondaryGroup, properties);
        secondaryGroup.addSeparator();
        secondaryGroup.add(new DumbAwareToggleBooleanProperty(
            ExecutionTestLocalize.actionScrollToStacktraceText(),
            ExecutionTestLocalize.actionScrollToStacktraceDescription(),
            null,
            properties,
            TestConsoleProperties.SCROLL_TO_STACK_TRACE
        ));
        secondaryGroup.add(new ToggleBooleanProperty(
            ExecutionTestLocalize.actionOpenSourceAtExceptionText(),
            ExecutionTestLocalize.actionOpenSourceAtExceptionDescription(),
            null,
            properties,
            TestConsoleProperties.OPEN_FAILURE_LINE
        ));
        myScrollToSource = new ScrollToTestSourceAction(properties);
        secondaryGroup.add(myScrollToSource);

        secondaryGroup.add(new AdjustAutotestDelayActionGroup(parent));
        secondaryGroup.addSeparator();
        TestToolbarActions.addSelectFirstFailedAction(secondaryGroup, properties);
        properties.appendAdditionalActions(secondaryGroup, parent, properties);
        actionGroup.add(secondaryGroup);

        ActionToolbar toolbar = ActionManager.getInstance().createActionToolbar(ActionPlaces.TESTTREE_VIEW_TOOLBAR, actionGroup, true);
        toolbar.setTargetComponent(this);
        add(toolbar.getComponent(), BorderLayout.CENTER);
    }

    public void setModel(TestFrameworkRunningModel model) {
        TestFrameworkActions.installFilterAction(model);
        myScrollToSource.setModel(model);
        myTreeExpander.setModel(model);
        myOccurenceNavigator.setModel(model);
        if (myExportAction != null) {
            myExportAction.setModel(model);
        }
        for (ToggleModelAction action : myActions) {
            action.setModel(model);
        }
        TestFrameworkActions.addPropertyListener(
            TestConsoleProperties.SORT_ALPHABETICALLY,
            value -> {
                AbstractTestTreeBuilder builder = myParent.getTreeBuilder();
                if (builder != null) {
                    builder.setTestsComparator(value);
                }
            },
            model,
            true
        );
        TestFrameworkActions.addPropertyListener(
            TestConsoleProperties.SORT_BY_DURATION,
            value -> {
                AbstractTestTreeBuilder builder = myParent.getTreeBuilder();
                if (builder != null) {
                    builder.setStatisticsComparator(model.getProperties(), value);
                }
            },
            model,
            true
        );
    }

    @Override
    public boolean hasNextOccurence() {
        return myOccurenceNavigator.hasNextOccurence();
    }

    @Override
    public boolean hasPreviousOccurence() {
        return myOccurenceNavigator.hasPreviousOccurence();
    }

    @Override
    public OccurenceInfo goNextOccurence() {
        return myOccurenceNavigator.goNextOccurence();
    }

    @Override
    public OccurenceInfo goPreviousOccurence() {
        return myOccurenceNavigator.goPreviousOccurence();
    }

    @Override
    public String getNextOccurenceActionName() {
        return myOccurenceNavigator.getNextOccurenceActionName();
    }

    @Override
    public String getPreviousOccurenceActionName() {
        return myOccurenceNavigator.getPreviousOccurenceActionName();
    }

    @Override
    public void dispose() {
        myScrollToSource.setModel(null);
        if (myExportAction != null) {
            myExportAction.setModel(null);
        }
    }
}
