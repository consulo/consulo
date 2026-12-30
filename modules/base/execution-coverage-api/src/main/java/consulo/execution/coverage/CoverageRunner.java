package consulo.execution.coverage;

import consulo.execution.coverage.data.CoverageProjectData;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.application.Application;
import org.jspecify.annotations.Nullable;

import java.io.File;

/**
 * @author anna
 * @since 2008-02-13
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public abstract class CoverageRunner {
    public abstract CoverageProjectData loadCoverageData(File sessionDataFile, @Nullable CoverageSuite baseCoverageSuite);

    public abstract String getPresentableName();

    public abstract String getId();

    public abstract String getDataFileExtension();

    public abstract boolean acceptsCoverageEngine(CoverageEngine engine);

    public static <T extends CoverageRunner> T getInstance(Class<T> coverageRunnerClass) {
        return Application.get().getExtensionPoint(CoverageRunner.class).findExtensionOrFail(coverageRunnerClass);
    }

    public static @Nullable CoverageRunner findById(@Nullable String id) {
        return id == null
            ? null
            : Application.get().getExtensionPoint(CoverageRunner.class).findFirstSafe(runner -> id.equals(runner.getId()));
    }

    public boolean isCoverageByTestApplicable() {
        return false;
    }
}