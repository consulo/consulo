/*
 * Copyright 2013-2026 consulo.io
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
package consulo.externalService.impl.internal.lsp;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.application.progress.EmptyProgressIndicator;
import consulo.container.plugin.PluginDescriptor;
import consulo.externalService.impl.internal.update.PluginDownloader;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import consulo.util.io.FileUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Downloads the newer build of the server the last update check found, and unpacks it into a directory the client chose:
 * the client keeps its builds and starts the server from the new one.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspPlatformDownloadHandler implements LspMethodHandler<PlatformDownloadParams> {
    private final Application myApplication;

    @Inject
    public LspPlatformDownloadHandler(Application application) {
        myApplication = application;
    }

    @Override
    public String getMethod() {
        return "consulo/updates/downloadPlatform";
    }

    @Override
    public Class<PlatformDownloadParams> getParamsClass() {
        return PlatformDownloadParams.class;
    }

    @Override
    public CompletableFuture<PlatformDownloadResult> handle(LspRequestContext context, PlatformDownloadParams params) {
        LspPluginSession session = LspPluginSession.of(context, myApplication);
        return CompletableFuture.supplyAsync(() -> download(session, params), session.pooled());
    }

    private static PlatformDownloadResult download(LspPluginSession session, PlatformDownloadParams params) {
        PluginDescriptor platform = session.getPlatformUpdate();
        if (platform == null || !Objects.equals(platform.getVersion(), params.version)) {
            throw new LspResponseException(
                LspErrorCodes.REQUEST_FAILED,
                "No build " + params.version + " was found: check for updates first"
            );
        }

        Path directory = Path.of(params.directory).toAbsolutePath().normalize();
        try {
            if (Files.exists(directory)) {
                try (Stream<Path> children = Files.list(directory)) {
                    if (children.findAny().isPresent()) {
                        throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The directory is not empty: " + directory);
                    }
                }
            }

            PluginDownloader downloader = PluginDownloader.createDownloader(platform, platform.getVersion(), true);
            downloader.download(new EmptyProgressIndicator(), null);
            File archive = Objects.requireNonNull(downloader.getFile());
            try {
                unzip(archive, directory);
            }
            finally {
                FileUtil.delete(archive);
            }

            Path home = findHome(directory, 4);
            if (home == null) {
                throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The downloaded build has no server in it");
            }

            PlatformDownloadResult result = new PlatformDownloadResult();
            result.home = home.toString();
            result.version = Objects.requireNonNull(platform.getVersion());
            return result;
        }
        catch (LspResponseException e) {
            throw e;
        }
        catch (Exception e) {
            throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The build can't be downloaded: " + e.getMessage());
        }
    }

    private static void unzip(File archive, Path directory) throws IOException {
        try (ZipFile zip = new ZipFile(archive)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                Path target = directory.resolve(entry.getName()).normalize();
                if (!target.startsWith(directory)) {
                    throw new IOException("A ZIP entry escapes the directory: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                    continue;
                }
                Files.createDirectories(target.getParent());
                try (InputStream stream = zip.getInputStream(entry)) {
                    Files.copy(stream, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    /**
     * @return the directory with the boot jars in it, the home the server is started from
     */
    private static @Nullable Path findHome(Path directory, int depth) throws IOException {
        if (Files.isDirectory(directory.resolve("boot"))) {
            return directory;
        }
        if (depth == 0) {
            return null;
        }
        try (Stream<Path> children = Files.list(directory)) {
            for (Path child : children.filter(Files::isDirectory).toList()) {
                Path home = findHome(child, depth - 1);
                if (home != null) {
                    return home;
                }
            }
        }
        return null;
    }
}
