package consulo.execution.coverage;

import consulo.execution.coverage.data.CoverageProjectData;
import consulo.container.boot.ContainerPathManager;
import consulo.execution.configuration.RunConfigurationBase;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.io.FileUtil;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.lang.ref.SoftReference;

/**
 * @author ven
 */
public abstract class BaseCoverageSuite implements CoverageSuite {
    private static final Logger LOG = Logger.getInstance(BaseCoverageSuite.class);

    private SoftReference<CoverageProjectData> myCoverageData = new SoftReference<>(null);

    private String myName;
    private long myLastCoverageTimeStamp;
    private boolean myCoverageByTestEnabled;
    private CoverageRunner myRunner;
    private CoverageFileProvider myCoverageDataFileProvider;
    private boolean myTrackTestFolders;
    private boolean myTracingEnabled;
    private Project myProject;

    private RunConfigurationBase myConfiguration;

    protected BaseCoverageSuite() {
    }

    public BaseCoverageSuite(
        String name,
        @Nullable CoverageFileProvider fileProvider,
        long lastCoverageTimeStamp,
        boolean coverageByTestEnabled,
        boolean tracingEnabled,
        boolean trackTestFolders,
        CoverageRunner coverageRunner
    ) {
        this(name, fileProvider, lastCoverageTimeStamp, coverageByTestEnabled, tracingEnabled, trackTestFolders, coverageRunner, null);
    }

    public BaseCoverageSuite(
        String name,
        @Nullable CoverageFileProvider fileProvider,
        long lastCoverageTimeStamp,
        boolean coverageByTestEnabled,
        boolean tracingEnabled,
        boolean trackTestFolders,
        CoverageRunner coverageRunner,
        Project project
    ) {
        myCoverageDataFileProvider = fileProvider;
        myName = name;
        myLastCoverageTimeStamp = lastCoverageTimeStamp;
        myCoverageByTestEnabled = coverageByTestEnabled;
        myTrackTestFolders = trackTestFolders;
        myTracingEnabled = tracingEnabled;
        myRunner = coverageRunner;
        myProject = project;
    }

    @Override
    public boolean isValid() {
        return myCoverageDataFileProvider.isValid();
    }

    @Override
    public String getCoverageDataFileName() {
        return myCoverageDataFileProvider.getCoverageDataFilePath();
    }

    @Override
    public CoverageFileProvider getCoverageDataFileProvider() {
        return myCoverageDataFileProvider;
    }

    @Override
    public String getPresentableName() {
        return myName;
    }

    @Override
    public long getLastCoverageTimeStamp() {
        return myLastCoverageTimeStamp;
    }

    @Override
    public boolean isTrackTestFolders() {
        return myTrackTestFolders;
    }

    @Override
    public boolean isTracingEnabled() {
        return myTracingEnabled;
    }

    @Override
    public void loadState(CoverageSuiteState state) {
        String path = FileUtil.toSystemDependentName(StringUtil.notNullize(state.filePath));
        File file = new File(path);
        myCoverageDataFileProvider = new DefaultCoverageFileProvider(
            file.exists() ? file : new File(ContainerPathManager.get().getSystemPath(), path),
            state.sourceProvider != null ? state.sourceProvider : DefaultCoverageFileProvider.class.getName()
        );
        myName = state.name != null ? state.name : generateName();
        myLastCoverageTimeStamp = state.modified;
        myRunner = CoverageRunner.findById(state.runner);
        myCoverageByTestEnabled = state.coverageByTestEnabled;
        myTracingEnabled = state.tracingEnabled;
    }

    @Override
    public void saveState(CoverageSuiteState state) {
        String path = myCoverageDataFileProvider.getCoverageDataFilePath();
        File systemDirectory = new File(ContainerPathManager.get().getSystemPath());
        String relativePath = FileUtil.isAncestor(systemDirectory, new File(path), true)
            ? FileUtil.getRelativePath(systemDirectory, new File(path))
            : null;
        state.filePath = FileUtil.toSystemIndependentName(relativePath != null ? relativePath : path);
        state.name = myName;
        state.modified = myLastCoverageTimeStamp;
        state.sourceProvider = myCoverageDataFileProvider instanceof DefaultCoverageFileProvider defaultCoverageFileProvider
            ? defaultCoverageFileProvider.getSourceProvider()
            : myCoverageDataFileProvider.getClass().getName();
        state.runner = myRunner == null ? null : myRunner.getId();
        state.coverageByTestEnabled = myCoverageByTestEnabled;
        state.tracingEnabled = myTracingEnabled;
    }

    @Override
    public void setCoverageData(CoverageProjectData projectData) {
        myCoverageData = new SoftReference<>(projectData);
    }

    /**
     * Reads the data again, after the file they are in was written from outside.
     *
     * @param timeStamp when the file was written
     */
    public void reloadCoverageData(long timeStamp) {
        myLastCoverageTimeStamp = timeStamp;
        restoreCoverageData();
    }

    public CoverageProjectData getCoverageData() {
        return myCoverageData.get();
    }

    @Override
    public void restoreCoverageData() {
        setCoverageData(loadProjectInfo());
    }

    @Override
    public boolean isCoverageByTestApplicable() {
        return getRunner().isCoverageByTestApplicable();
    }

    @Override
    public boolean isCoverageByTestEnabled() {
        return myCoverageByTestEnabled;
    }

    @Override
    public @Nullable CoverageProjectData getCoverageData(CoverageDataManager coverageDataManager) {
        CoverageProjectData data = getCoverageData();
        if (data != null) {
            return data;
        }
        CoverageProjectData map = loadProjectInfo();
        setCoverageData(map);
        return map;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        BaseCoverageSuite that = (BaseCoverageSuite) o;
        return myCoverageDataFileProvider.getCoverageDataFilePath().equals(that.myCoverageDataFileProvider.getCoverageDataFilePath());
    }

    @Override
    public int hashCode() {
        return myCoverageDataFileProvider.getCoverageDataFilePath().hashCode();
    }

    protected @Nullable CoverageProjectData loadProjectInfo() {
        String sessionDataFileName = getCoverageDataFileName();
        File sessionDataFile = new File(sessionDataFileName);
        if (!sessionDataFile.exists()) {
            if (LOG.isDebugEnabled()) {
                LOG.debug("Nonexistent file given +" + sessionDataFileName);
            }
            return null;
        }
        return myRunner.loadCoverageData(sessionDataFile, this);
    }

    @Override
    public CoverageRunner getRunner() {
        return myRunner;
    }

    protected void setRunner(CoverageRunner runner) {
        myRunner = runner;
    }

    private String generateName() {
        String text = myCoverageDataFileProvider.getCoverageDataFilePath();
        int i = text.lastIndexOf(File.separatorChar);
        if (i >= 0) {
            text = text.substring(i + 1);
        }
        i = text.lastIndexOf('.');
        if (i >= 0) {
            text = text.substring(0, i);
        }
        return text;
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    /**
     * For a suite which is read from the project settings.
     */
    public void setProject(Project project) {
        myProject = project;
    }

    public void setConfiguration(RunConfigurationBase configuration) {
        myConfiguration = configuration;
    }

    public @Nullable RunConfigurationBase getConfiguration() {
        return myConfiguration;
    }
}
