package consulo.application.internal.start;

import consulo.component.util.BuildNumber;
import consulo.logging.Logger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author VISTALL
 * @since 2026-12-05
 */
public class StartupActionScriptManagerTest {
    private static final Logger LOG = Logger.getInstance(StartupActionScriptManagerTest.class);

    @TempDir
    Path myRoot;

    private File myTempDirectory;

    @BeforeEach
    public void setUp() {
        myTempDirectory = myRoot.resolve("temp").toFile();
    }

    @Test
    public void testUntaggedAndSameBuildRun() throws IOException {
        Path untagged = myRoot.resolve("untagged");
        Path sameBuild = myRoot.resolve("sameBuild");

        add(untagged, null);
        add(sameBuild, "4700");

        execute("4700");

        assertThat(untagged).exists();
        assertThat(sameBuild).exists();
        assertThat(startXml()).doesNotContain("createFile");
    }

    @Test
    public void testNewerBuildKeptUntilItStarts() throws IOException {
        Path newer = myRoot.resolve("newer");

        add(newer, "4701");

        execute("4700");

        assertThat(newer).doesNotExist();
        assertThat(startXml()).contains("build=\"4701\"");

        execute("4701");

        assertThat(newer).exists();
        assertThat(startXml()).doesNotContain("createFile");
    }

    @Test
    public void testOlderBuildDropped() throws IOException {
        Path older = myRoot.resolve("older");

        add(older, "4699");

        execute("4700");

        assertThat(older).doesNotExist();
        assertThat(startXml()).doesNotContain("createFile");

        execute("4699");

        assertThat(older).doesNotExist();
    }

    @Test
    public void testMixedQueue() throws IOException {
        Path older = myRoot.resolve("older");
        Path current = myRoot.resolve("current");
        Path newer = myRoot.resolve("newer");

        add(older, "4699");
        add(current, "4700");
        add(newer, "4701");

        execute("4700");

        assertThat(older).doesNotExist();
        assertThat(current).exists();
        assertThat(newer).doesNotExist();

        String xml = startXml();
        assertThat(xml).contains("build=\"4701\"");
        assertThat(xml).doesNotContain("4699");
        assertThat(xml).doesNotContain("current");
    }

    @Test
    public void testSnapshotRunsEverything() throws IOException {
        Path older = myRoot.resolve("older");
        Path newer = myRoot.resolve("newer");

        add(older, "4699");
        add(newer, "4701");

        execute("SNAPSHOT");

        assertThat(older).exists();
        assertThat(newer).exists();
    }

    @Test
    public void testDeleteCommandKeepsBuild() throws IOException {
        Path file = Files.createFile(myRoot.resolve("toDelete"));

        StartupActionScriptManager.addActionCommand(LOG, myTempDirectory, new StartupActionScriptManager.DeleteCommand(file.toFile()), "4701");

        execute("4700");

        assertThat(file).exists();
        assertThat(startXml()).contains("<delete").contains("build=\"4701\"");

        execute("4701");

        assertThat(file).doesNotExist();
    }

    @Test
    public void testInvalidBuildDropped() throws IOException {
        Path current = myRoot.resolve("current");

        add(current, "4700");

        Path startXml = new File(myTempDirectory, "start.xml").toPath();
        Files.writeString(startXml, Files.readString(startXml).replace("build=\"4700\"", "build=\"garbage\""));

        execute("4700");

        assertThat(current).doesNotExist();
        assertThat(startXml()).doesNotContain("createFile");
    }

    @Test
    public void testNoScript() throws IOException {
        execute("4700");

        assertThat(startXml()).doesNotContain("createFile");
    }

    private void add(Path target, @Nullable String build) throws IOException {
        StartupActionScriptManager.addActionCommand(LOG, myTempDirectory, new StartupActionScriptManager.CreateFileCommand(target.toFile()), build);
    }

    private void execute(String runningBuild) throws IOException {
        BuildNumber buildNumber = BuildNumber.fromString(runningBuild);
        assertThat(buildNumber).isNotNull();

        StartupActionScriptManager.executeActionScript(LOG, myTempDirectory, buildNumber);
    }

    private String startXml() throws IOException {
        return Files.readString(new File(myTempDirectory, "start.xml").toPath(), StandardCharsets.UTF_8);
    }
}
