package consulo.execution.coverage;

import consulo.execution.coverage.data.CoverageProjectData;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.application.Application;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;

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

    /**
     * Every extension a data file of this runner may have, for the files which come from outside of the ide.
     */
    public String[] getDataFileExtensions() {
        return new String[]{getDataFileExtension()};
    }

    /**
     * Looks into the file, for the extensions which are shared with files of other kinds.
     *
     * @param candidate a file with one of {@link #getDataFileExtensions()}
     */
    public boolean canBeLoaded(Path candidate) {
        return true;
    }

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