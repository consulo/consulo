package consulo.sandboxPlugin.ide.coverage;

import consulo.annotation.component.ExtensionImpl;
import consulo.execution.coverage.CoverageEngine;
import consulo.execution.coverage.CoverageRunner;
import consulo.execution.coverage.CoverageSuite;
import consulo.execution.coverage.data.CoverageProjectData;
import consulo.execution.coverage.data.CoverageProjectDataImpl;
import consulo.logging.Logger;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;

/**
 * @author VISTALL
 * @since 2026-10-23
 */
@ExtensionImpl
public class SandCoverageRunner extends CoverageRunner {
    private static final Logger LOG = Logger.getInstance(SandCoverageRunner.class);

    @Override
    public CoverageProjectData loadCoverageData(File sessionDataFile, @Nullable CoverageSuite baseCoverageSuite) {
        try {
            return SandCoverageDataFile.read(sessionDataFile.toPath());
        }
        catch (IOException e) {
            LOG.warn("Cannot load " + sessionDataFile, e);
            return new CoverageProjectDataImpl();
        }
    }

    @Override
    public String getPresentableName() {
        return "Sand Coverage";
    }

    @Override
    public String getId() {
        return "sand";
    }

    @Override
    public String getDataFileExtension() {
        return "sandcov";
    }

    @Override
    public boolean acceptsCoverageEngine(CoverageEngine engine) {
        return engine instanceof SandCoverageEngine && !(engine instanceof SandExecutableCoverageEngine);
    }

    @Override
    public boolean isCoverageByTestApplicable() {
        return true;
    }
}
