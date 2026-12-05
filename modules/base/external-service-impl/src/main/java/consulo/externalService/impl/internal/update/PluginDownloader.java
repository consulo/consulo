/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package consulo.externalService.impl.internal.update;

import consulo.application.internal.ApplicationInfo;
import consulo.application.internal.start.StartupActionScriptManager;
import consulo.application.progress.ProgressIndicator;
import consulo.application.util.ProgressStreamUtil;
import consulo.component.ProcessCanceledException;
import consulo.container.boot.ContainerPathManager;
import consulo.container.plugin.PluginDescriptor;
import consulo.container.plugin.PluginId;
import consulo.container.plugin.PluginManager;
import consulo.externalService.impl.internal.WebServiceApi;
import consulo.externalService.impl.internal.WebServiceApiFallback;
import consulo.externalService.impl.internal.plugin.PluginNode;
import consulo.externalService.impl.internal.repository.RepositoryHelper;
import consulo.externalService.internal.MacAppUpdate;
import consulo.externalService.localize.ExternalServiceLocalize;
import consulo.externalService.update.UpdateSettings;
import consulo.http.HttpRequest;
import consulo.http.HttpRequests;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.Platform;
import consulo.ui.Component;
import consulo.util.io.FilePermissionCopier;
import consulo.util.io.FileUtil;
import consulo.util.io.NioPathUtil;
import consulo.util.io.StreamUtil;
import consulo.util.io.zip.ZipUtil;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import consulo.util.lang.TimeoutUtil;
import org.apache.commons.codec.binary.Hex;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.jspecify.annotations.Nullable;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * @author anna
 * @since 2007-08-10
 */
public class PluginDownloader {
    private static final Logger LOG = Logger.getInstance(PluginDownloader.class);

    private static final String CHECKSUM_ALGORITHM = "SHA3-256";
    private static final int MAX_TRIES = 3;

    public static PluginDownloader createDownloader(PluginDescriptor descriptor, boolean viaUpdate) {
        return createDownloader(descriptor, null, viaUpdate);
    }

    public static PluginDownloader createDownloader(PluginDescriptor d, @Nullable String platformVersion, boolean viaUpdate) {
        return new PluginDownloader(d, platformVersion, (descriptor, tryIndex) -> {
            boolean noRedirect = tryIndex > 2;
            return RepositoryHelper.buildUrlForDownload(
                UpdateSettings.getInstance().getChannel(),
                descriptor.getPluginId().toString(),
                platformVersion,
                false,
                viaUpdate,
                noRedirect
            );
        });
    }

    private final PluginId myPluginId;
    private final PluginDownloadUrlBuilder myPluginDownloadUrlBuilder;

    private File myFile;
    private File myOldFile;

    private final PluginDescriptor myDescriptor;

    private boolean myIsPlatform;

    private final @Nullable String myTargetBuild;

    public PluginDownloader(PluginDescriptor pluginDescriptor, PluginDownloadUrlBuilder pluginDownloadUrlBuilder) {
        this(pluginDescriptor, null, pluginDownloadUrlBuilder);
    }

    public PluginDownloader(PluginDescriptor pluginDescriptor, @Nullable String targetBuild, PluginDownloadUrlBuilder pluginDownloadUrlBuilder) {
        myTargetBuild = targetBuild;
        myPluginId = pluginDescriptor.getPluginId();
        myDescriptor = pluginDescriptor;
        myPluginDownloadUrlBuilder = pluginDownloadUrlBuilder;
        // the LSP server is a platform too, published as its own distribution
        myIsPlatform = PlatformOrPluginUpdateChecker.getPlatformPluginId() == myPluginId
            || PlatformPluginId.LSP_SERVER.getPluginId() == myPluginId;
    }

    private String buildUrl(int tryIndex) {
        return myPluginDownloadUrlBuilder.buildUrl(myDescriptor, tryIndex);
    }

    public void download(ProgressIndicator pi, @Nullable Component uiOwner) throws PluginDownloadFailedException {
        PluginDescriptor descriptor;
        if (PluginManager.findPlugin(myPluginId) != null) {
            //store old plugins file
            descriptor = PluginManager.findPlugin(myPluginId);

            myOldFile = descriptor.getPath();
        }

        boolean checkChecksum = true;

        // if there no checksum at server, disable check
        String expectedChecksum = myDescriptor.getChecksumSHA3_256();
        if (expectedChecksum == null) {
            checkChecksum = false;
        }

        LocalizeValue errorMessage = ExternalServiceLocalize.unknownError();
        if (checkChecksum) {
            for (int i = 0; i < MAX_TRIES; i++) {
                try {
                    pi.checkCanceled();

                    Pair<File, String> info = downloadPlugin(pi, expectedChecksum, i, uiOwner);

                    if (StringUtil.equal(info.getSecond(), expectedChecksum, true)) {
                        myFile = info.getFirst();
                        break;
                    }
                    else {
                        errorMessage = ExternalServiceLocalize.checksumFailed();
                        LOG.warn(
                            "Checksum check failed. Plugin: " + myPluginId +
                                ", expected: " + expectedChecksum +
                                ", actual: " + info.getSecond()
                        );
                    }
                }
                catch (ProcessCanceledException e) {
                    throw e;
                }
                catch (Throwable e) {
                    LOG.warn("Failed to download plugin " + myPluginId, e);

                    myFile = null;
                    errorMessage = LocalizeValue.of(e);

                    TimeoutUtil.sleep(5000L);
                }
            }
        }
        else {
            try {
                myFile = downloadPlugin(pi, "<disabled>", -1, uiOwner).getFirst();
            }
            catch (ProcessCanceledException e) {
                throw e;
            }
            catch (Throwable e) {
                LOG.warn("Failed to download plugin " + myPluginId, e);

                myFile = null;
                errorMessage = LocalizeValue.of(e);
            }
        }

        if (myFile == null) {
            throw new PluginDownloadFailedException(myPluginId, getPluginName(), errorMessage);
        }
    }

    public void install(boolean deleteTempFile) throws IOException {
        install(null, deleteTempFile);
    }

    public void install(@Nullable ProgressIndicator indicator, boolean deleteTempFile) throws IOException {
        LOG.assertTrue(myFile != null);
        if (myOldFile != null) {
            // add command to delete the 'action script' file
            StartupActionScriptManager.ActionCommand deleteOld = new StartupActionScriptManager.DeleteCommand(myOldFile);
            StartupActionScriptManager.addActionCommand(deleteOld, getTargetBuild());
        }

        if (myIsPlatform) {
            if (indicator != null) {
                indicator.setText2(ExternalServiceLocalize.progressExtractingPlatform());
            }

            if (Platform.current().os().isMac()
                && PlatformOrPluginUpdateChecker.getPlatformPluginId() == myPluginId
                && MacAppUpdate.findInstalledApp() != null) {
                stageMacApp(myFile);

                FileUtil.delete(myFile);

                myFile = null;
                return;
            }

            String prefix = Platform.current().os().isMac() ? "Consulo.app/Contents/platform/" : "Consulo/platform/";

            Path platformDirectory = ContainerPathManager.get().getExternalPlatformDirectory().toPath().normalize();

            extractPlatform(myFile, prefix, platformDirectory);

            // at start - delete old version, after restart. On mac - we can't delete boot build
            String buildNumber = ApplicationInfo.getInstance().getBuild().asString();
            Path oldBuild = platformDirectory.resolve("build" + buildNumber);
            if (Files.exists(oldBuild)) {
                StartupActionScriptManager.addActionCommand(new StartupActionScriptManager.DeleteCommand(oldBuild.toFile()));
            }

            FileUtil.delete(myFile);

            myFile = null;
        }
        else {
            install(myFile, getPluginName(), deleteTempFile, getTargetBuild());
        }
    }

    private static void stageMacApp(File archive) throws IOException {
        Path updateDirectory = MacAppUpdate.getUpdateDirectory().toPath().normalize();
        Path stagedApp = updateDirectory.resolve(MacAppUpdate.APP_NAME);
        Path partApp = updateDirectory.resolve(MacAppUpdate.APP_NAME + ".part");

        FileUtil.delete(updateDirectory.toFile());
        FileUtil.delete(MacAppUpdate.getErrorFile());

        extractApp(archive, MacAppUpdate.APP_NAME + "/", partApp);

        Files.move(partApp, stagedApp, StandardCopyOption.ATOMIC_MOVE);
    }

    /**
     * Unpacks the whole application bundle of a platform archive, keeping the mode of every entry and every symlink as it is,
     * since the bundle signature covers both.
     */
    public static void extractApp(File archive, String prefix, Path appDirectory) throws IOException {
        Files.createDirectories(appDirectory);

        List<Pair<Path, Integer>> directoryModes = new ArrayList<>();

        try (TarArchiveInputStream ais = new TarArchiveInputStream(new GzipCompressorInputStream(new FileInputStream(archive)))) {
            TarArchiveEntry entry;
            while ((entry = ais.getNextEntry()) != null) {
                String name = entry.getName();
                if (!name.startsWith(prefix) || name.length() == prefix.length()) {
                    continue;
                }

                Path targetFile = appDirectory.resolve(name.substring(prefix.length())).normalize();
                if (!targetFile.startsWith(appDirectory)) {
                    throw new IOException("TAR entry escapes the application directory: " + name);
                }

                if (entry.isDirectory()) {
                    Files.createDirectories(targetFile);
                    directoryModes.add(Pair.create(targetFile, entry.getMode()));
                }
                else if (entry.isSymbolicLink()) {
                    Path linkTarget = targetFile.getParent().resolve(entry.getLinkName()).normalize();
                    if (!linkTarget.startsWith(appDirectory)) {
                        throw new IOException("TAR symlink escapes the application directory: " + name);
                    }

                    Files.createDirectories(targetFile.getParent());
                    Files.createSymbolicLink(targetFile, Path.of(entry.getLinkName()));
                }
                else if (entry.isFile()) {
                    Files.createDirectories(targetFile.getParent());
                    try (OutputStream stream = Files.newOutputStream(targetFile)) {
                        StreamUtil.copyStreamContent(ais, stream);
                    }

                    Files.setLastModifiedTime(targetFile, FileTime.fromMillis(entry.getLastModifiedDate().getTime()));

                    NioPathUtil.setPosixFilePermissions(targetFile, NioPathUtil.convertModeToFilePermissions(entry.getMode()));
                }
            }
        }

        for (int i = directoryModes.size() - 1; i >= 0; i--) {
            Pair<Path, Integer> directoryMode = directoryModes.get(i);
            NioPathUtil.setPosixFilePermissions(directoryMode.getFirst(), NioPathUtil.convertModeToFilePermissions(directoryMode.getSecond()));
        }
    }

    /**
     * Unpacks the builds of a platform archive into a platform directory: the entries under the prefix - the platform
     * directory of the archive's layout - land in it, the rest of the archive is skipped.
     */
    public static void extractPlatform(File archive, String prefix, Path platformDirectory) throws IOException {
        try (TarArchiveInputStream ais = new TarArchiveInputStream(new GzipCompressorInputStream(new FileInputStream(archive)))) {
            TarArchiveEntry tempEntry;
            while ((tempEntry = ais.getNextEntry()) != null) {
                String name = tempEntry.getName();
                if (!name.startsWith(prefix) || name.length() == prefix.length()) {
                    // we're interested only in the new build
                    continue;
                }
                Path targetFile = platformDirectory.resolve(name.substring(prefix.length())).normalize();
                if (!targetFile.startsWith(platformDirectory)) {
                    throw new IOException("TAR entry escapes the platform directory: " + name);
                }

                if (tempEntry.isDirectory()) {
                    Files.createDirectories(targetFile);
                }
                else if (tempEntry.isSymbolicLink()) {
                    Path linkTarget = targetFile.resolveSibling(tempEntry.getLinkName()).normalize();
                    if (!linkTarget.startsWith(platformDirectory)) {
                        throw new IOException("TAR symlink escapes the platform directory: " + name);
                    }

                    Files.createDirectories(targetFile.getParent());
                    Files.createSymbolicLink(targetFile, Path.of(tempEntry.getLinkName()));
                }
                else {
                    Files.createDirectories(targetFile.getParent());
                    try (OutputStream stream = Files.newOutputStream(targetFile)) {
                        StreamUtil.copyStreamContent(ais, stream);
                    }

                    try {
                        Files.setLastModifiedTime(targetFile, FileTime.fromMillis(tempEntry.getLastModifiedDate().getTime()));
                    }
                    catch (IOException e) {
                        LOG.warn("Failed to set last modified time of " + targetFile, e);
                    }

                    // it's a fix for TarArchiveEntry.DEFAULT_FILE_MODE
                    if (tempEntry.getMode() == 0b111_101_101) {
                        NioPathUtil.setPosixFilePermissions(
                            targetFile,
                            NioPathUtil.convertModeToFilePermissions(tempEntry.getMode())
                        );
                    }
                }
            }
        }
    }

    /**
     * Unpacks the downloaded plugin into the directory plugins are installed to right away, instead of leaving it to the
     * next start - for a plugin loaded without restart. A plugin which can't be loaded so, is loaded at the next start.
     *
     * @return the directory of the unpacked plugin
     */
    public Path installNow() throws IOException {
        File file = Objects.requireNonNull(myFile, "Plugin is not downloaded");

        Path path = installNow(file, getPluginName());

        FileUtil.delete(file);
        myFile = null;

        return path;
    }

    /**
     * Unpacks a plugin archive into the directory plugins are installed to right away.
     *
     * @return the directory of the unpacked plugin
     */
    public static Path installNow(File fromFile, String pluginName) throws IOException {
        Path installPath = Path.of(ContainerPathManager.get().getInstallPluginsPath());
        String folder = topFolder(fromFile);
        Path target = folder != null ? installPath : installPath.resolve(pluginName);

        new StartupActionScriptManager.UnzipCommand(fromFile, target.toFile()).execute(LOG);

        return folder != null ? installPath.resolve(folder) : target;
    }

    private static @Nullable String topFolder(File zipFile) throws IOException {
        try (ZipFile zip = new ZipFile(zipFile)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                int slash = name.indexOf('/');
                if (slash > 0) {
                    return name.substring(0, slash);
                }
            }
        }
        return null;
    }

    private String getTargetBuild() {
        return myTargetBuild != null ? myTargetBuild : ApplicationInfo.getInstance().getBuild().asString();
    }

    public static void install(File fromFile, String pluginName, boolean deleteFromFile) throws IOException {
        install(fromFile, pluginName, deleteFromFile, ApplicationInfo.getInstance().getBuild().asString());
    }

    /**
     * @param build the platform build the plugin is for, see {@link StartupActionScriptManager#addActionCommand(StartupActionScriptManager.ActionCommand, String)}
     */
    public static void install(File fromFile, String pluginName, boolean deleteFromFile, String build) throws IOException {
        // add command to unzip file to the plugins path
        String unzipPath;
        if (ZipUtil.isZipContainsFolder(fromFile)) {
            unzipPath = ContainerPathManager.get().getInstallPluginsPath();
        }
        else {
            unzipPath = ContainerPathManager.get().getInstallPluginsPath() + File.separator + pluginName;
        }

        StartupActionScriptManager.ActionCommand unzip = new StartupActionScriptManager.UnzipCommand(fromFile, new File(unzipPath));

        StartupActionScriptManager.addActionCommand(unzip, build);

        // add command to remove temp plugin file
        if (deleteFromFile) {
            StartupActionScriptManager.ActionCommand deleteTemp = new StartupActionScriptManager.DeleteCommand(fromFile);
            StartupActionScriptManager.addActionCommand(deleteTemp, build);
        }
    }

    private Pair<File, String> downloadPlugin(ProgressIndicator indicator, String expectedChecksum, int tryIndex, @Nullable Component uiOwner)
        throws IOException {
        File pluginsTemp = new File(ContainerPathManager.get().getPluginTempPath());
        if (!pluginsTemp.exists() && !pluginsTemp.mkdirs()) {
            throw new IOException(ExternalServiceLocalize.errorCannotCreateTempDir(pluginsTemp).get());
        }
        File file = FileUtil.createTempFile(pluginsTemp, "plugin_", "_download", true, false);

        indicator.checkCanceled();
        indicator.setText2(
            myIsPlatform
                ? ExternalServiceLocalize.progressDownloadingPlatform()
                : ExternalServiceLocalize.progressDownloadingPlugin(getPluginName())
        );

        LOG.info("Downloading plugin: " + myPluginId + ", try: " + tryIndex + ", checksum: " + expectedChecksum);

        String downloadUrl = buildUrl(tryIndex);
        try {
            return WebServiceApiFallback.request(
                WebServiceApi.REPOSITORY_API,
                downloadUrl,
                requestUrl -> HttpRequests.request(requestUrl).uiOwner(uiOwner).gzip(false).connect(request -> {
                    MessageDigest digest;
                    try {
                        digest = MessageDigest.getInstance(CHECKSUM_ALGORITHM);
                    }
                    catch (NoSuchAlgorithmException e) {
                        throw new IOException(e);
                    }

                    int expectedLength = expectedContentLength(request);
                    boolean saved = false;
                    try (OutputStream out = Files.newOutputStream(file.toPath())) {
                        ProgressStreamUtil.copyStreamContent(indicator, digest, request.getInputStream(), out, expectedLength);
                        saved = true;
                    }
                    finally {
                        if (!saved) {
                            FileUtil.delete(file);
                        }
                    }

                    String checksum = Hex.encodeHexString(digest.digest()).toUpperCase(Locale.ROOT);

                    String fileName = getFileName();
                    File newFile = new File(file.getParentFile(), fileName);
                    FileUtil.rename(file, newFile, FilePermissionCopier.BY_NIO2);
                    return Pair.create(newFile, checksum);
                })
            );
        }
        catch (IOException e) {
            throw new IOException(ExternalServiceLocalize.messageFailedToReadDataFromUrl(downloadUrl).get(), e);
        }
    }

    /**
     * The length the server tells, or the one the repository told, if the server streams it without one - so the
     * progress still follows the downloaded bytes.
     */
    private int expectedContentLength(HttpRequest request) throws IOException {
        long length = -1;
        for (Map.Entry<String, List<String>> entry : request.responseHeaders().entrySet()) {
            if ("Content-Length".equalsIgnoreCase(entry.getKey()) && !entry.getValue().isEmpty()) {
                length = StringUtil.parseLong(entry.getValue().getFirst(), -1);
                break;
            }
        }

        if (length <= 0) {
            length = getExpectedLength(myDescriptor);
        }
        return length > 0 && length <= Integer.MAX_VALUE ? (int) length : -1;
    }

    /**
     * @return the size of the archive of the plugin in bytes as the repository told it, or {@code -1} if not known
     */
    public static long getExpectedLength(PluginDescriptor descriptor) {
        return descriptor instanceof PluginNode node ? node.getDownloadLength() : -1;
    }

    /**
     * @return the downloaded archive, until it is installed
     */
    public @Nullable File getFile() {
        return myFile;
    }

    public PluginId getPluginId() {
        return myPluginId;
    }

    private String getFileName() {
        return myPluginId + "_" + myDescriptor.getVersion() + (myIsPlatform ? ".tar.gz" : ".zip");
    }

    public String getPluginName() {
        return ObjectUtil.notNull(myDescriptor.getName(), myPluginId.toString());
    }

    public PluginDescriptor getPluginDescriptor() {
        return myDescriptor;
    }
}
