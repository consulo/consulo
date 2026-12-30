package consulo.execution.coverage.impl.internal.action;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ReadAction;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.action.Location;
import consulo.execution.configuration.RunConfigurationBase;
import consulo.execution.configuration.RunProfile;
import consulo.execution.coverage.CoverageDataManager;
import consulo.execution.coverage.CoverageEnabledConfiguration;
import consulo.execution.coverage.CoverageExecutor;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.icon.ExecutionCoverageIconGroup;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.execution.executor.Executor;
import consulo.execution.test.AbstractTestProxy;
import consulo.execution.test.TestConsoleProperties;
import consulo.execution.test.TestFrameworkRunningModel;
import consulo.execution.test.action.ToggleModelAction;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * @author anna
 * @since 2007-11-19
 */
public class TrackCoverageAction extends ToggleModelAction {
    private final TestConsoleProperties myProperties;
    private @Nullable TestFrameworkRunningModel myModel;
    private @Nullable Disposable myModelListenerDisposable;
    private @Nullable ScheduledFuture<?> mySelectionUpdate;

    public TrackCoverageAction(TestConsoleProperties properties) {
        super(
            ExecutionCoverageLocalize.showCoveragePerTestActionText(),
            ExecutionCoverageLocalize.showCoveragePerTestActionDescription(),
            ExecutionCoverageIconGroup.runwithcoverage(),
            properties,
            TestConsoleProperties.TRACK_CODE_COVERAGE
        );
        myProperties = properties;
    }

    @Override
    @RequiredUIAccess
    public void setSelected(AnActionEvent e, boolean state) {
        super.setSelected(e, state);
        if (!TestConsoleProperties.TRACK_CODE_COVERAGE.value(myProperties)) {
            restoreMergedCoverage();
        }
        else {
            selectSubCoverage();
        }
    }

    @Override
    public boolean isSelected(AnActionEvent e) {
        return super.isSelected(e) && CoverageDataManager.getInstance(myProperties.getProject()).isSubCoverageActive();
    }

    private void restoreMergedCoverage() {
        CoverageDataManager coverageDataManager = CoverageDataManager.getInstance(myProperties.getProject());
        if (coverageDataManager.isSubCoverageActive()) {
            CoverageSuitesBundle currentSuite = coverageDataManager.getCurrentSuitesBundle();
            if (currentSuite != null) {
                coverageDataManager.restoreMergedCoverage(currentSuite);
            }
        }
    }

    @Override
    public void setModel(TestFrameworkRunningModel model) {
        if (myModelListenerDisposable != null) {
            Disposer.dispose(myModelListenerDisposable);
            myModelListenerDisposable = null;
        }
        myModel = model;
        if (model != null) {
            Disposable listenerDisposable = Disposable.newDisposable();
            Disposer.register(model, listenerDisposable);
            myModelListenerDisposable = listenerDisposable;
            model.addSelectionListener(test -> selectionChanged(), listenerDisposable);
            Disposer.register(listenerDisposable, () -> {
                if (mySelectionUpdate != null) {
                    mySelectionUpdate.cancel(false);
                }
            });
            Disposer.register(model, this::restoreMergedCoverage);
        }
    }

    @Override
    protected boolean isEnabled() {
        CoverageSuitesBundle suite = getCurrentCoverageSuite();
        return suite != null && suite.isCoverageByTestApplicable() && suite.isCoverageByTestEnabled();
    }

    @Override
    protected boolean isVisible() {
        CoverageSuitesBundle suite = getCurrentCoverageSuite();
        return suite != null && suite.isCoverageByTestApplicable();
    }

    private @Nullable CoverageSuitesBundle getCurrentCoverageSuite() {
        if (myModel == null) {
            return null;
        }

        RunProfile configuration = myModel.getProperties().getConfiguration();
        Executor executor = myProperties.getExecutor();
        if (configuration instanceof RunConfigurationBase configurationBase
            && CoverageEnabledConfiguration.isApplicableTo(configurationBase)
            && executor != null
            && CoverageExecutor.EXECUTOR_ID.equals(executor.getId())) {
            return CoverageDataManager.getInstance(myProperties.getProject()).getCurrentSuitesBundle();
        }
        return null;
    }

    @RequiredUIAccess
    private void selectSubCoverage() {
        TestFrameworkRunningModel model = myModel;
        Project project = myProperties.getProject();
        CoverageSuitesBundle suite = CoverageDataManager.getInstance(project).getCurrentSuitesBundle();
        if (model == null || suite == null) {
            return;
        }

        AbstractTestProxy test = model.getSelectedTest();
        List<AbstractTestProxy> tests = test == null || test.isInProgress() ? List.of() : new ArrayList<>(test.getAllTests());
        ReadAction.nonBlocking(() -> findTestMethodNames(suite, tests))
            .expireWith(model)
            .coalesceBy(this)
            .submitDefault()
            .onSuccess(testMethods -> project.getUIAccess().giveIfNeed(() -> {
                CoverageDataManager coverageDataManager = CoverageDataManager.getInstance(project);
                if (coverageDataManager.getCurrentSuitesBundle() == suite && TestConsoleProperties.TRACK_CODE_COVERAGE.value(myProperties)) {
                    coverageDataManager.selectSubCoverage(suite, testMethods);
                }
            }));
    }

    @RequiredReadAction
    private List<String> findTestMethodNames(CoverageSuitesBundle suite, List<AbstractTestProxy> tests) {
        List<String> testMethods = new ArrayList<>();
        for (AbstractTestProxy proxy : tests) {
            Location location = proxy.getLocation(myProperties.getProject(), myProperties.getScope());
            if (location != null) {
                String name = suite.getCoverageEngine().getTestMethodName(location.getPsiElement(), proxy);
                if (name != null) {
                    testMethods.add(name);
                }
            }
        }
        return testMethods;
    }

    /**
     * Waits for the selection to settle, the coverage is shown again for every test it stops at.
     */
    @RequiredUIAccess
    private void selectionChanged() {
        if (mySelectionUpdate != null) {
            mySelectionUpdate.cancel(false);
            mySelectionUpdate = null;
        }
        if (TestConsoleProperties.TRACK_CODE_COVERAGE.value(myProperties) && isEnabled()) {
            mySelectionUpdate = UIAccess.current().getScheduler().schedule(this::selectSubCoverage, 300, TimeUnit.MILLISECONDS);
        }
    }
}
