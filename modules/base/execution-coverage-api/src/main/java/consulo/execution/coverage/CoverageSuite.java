package consulo.execution.coverage;

import consulo.project.Project;
import consulo.execution.coverage.data.CoverageProjectData;
import org.jspecify.annotations.Nullable;

/**
 * @author Roman.Chernyatchik
 */
public interface CoverageSuite {
    boolean isValid();

    
    String getCoverageDataFileName();

    String getPresentableName();

    long getLastCoverageTimeStamp();

    
    CoverageFileProvider getCoverageDataFileProvider();

    boolean isCoverageByTestApplicable();

    boolean isCoverageByTestEnabled();

    @Nullable CoverageProjectData getCoverageData(CoverageDataManager coverageDataManager);

    void setCoverageData(CoverageProjectData projectData);

    void restoreCoverageData();

    boolean isTrackTestFolders();

    boolean isTracingEnabled();

    CoverageRunner getRunner();

    
    CoverageEngine getCoverageEngine();

    Project getProject();

    /**
     * Called instead of a constructor with parameters, for a suite which was saved with {@link #saveState}.
     */
    void loadState(CoverageSuiteState state);

    void saveState(CoverageSuiteState state);
}
