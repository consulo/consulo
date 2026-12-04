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
import consulo.application.progress.ProgressBuilderFactory;
import consulo.application.progress.ProgressIndicator;
import consulo.container.plugin.PluginDescriptor;
import consulo.externalService.impl.internal.update.PluginDownloader;
import consulo.externalService.localize.ExternalServiceLocalize;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import consulo.project.Project;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.util.io.FileUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * Downloads the newer build of the server the last update check found, and unpacks it into a directory the client chose:
 * the client keeps its builds and starts the server from the new one.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspPlatformDownloadHandler implements LspMethodHandler<PlatformDownloadParams> {
    // the layout of the server's archive - the same on every OS, unlike the desktop builds
    private static final String PLATFORM_PREFIX = "Consulo/platform/";

    private final Application myApplication;
    private final ProgressBuilderFactory myProgressBuilderFactory;

    @Inject
    public LspPlatformDownloadHandler(Application application, ProgressBuilderFactory progressBuilderFactory) {
        myApplication = application;
        myProgressBuilderFactory = progressBuilderFactory;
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
        Project project = context.findProject(null);
        if (project == null) {
            // no project to show the progress in
            return CompletableFuture.supplyAsync(() -> download(session, params, new EmptyProgressIndicator()), session.pooled());
        }

        // a task of the platform, so the client shows its progress like any other
        return myProgressBuilderFactory.newProgressBuilder(project, ExternalServiceLocalize.progressDownloadingPlatform())
            .cancelable()
            .execute(project.getUIAccess(), () -> Coroutine.first(CodeExecution.<Object, PlatformDownloadResult>supply(continuation -> {
                ProgressIndicator indicator = continuation.getConfiguration(ProgressIndicator.KEY);
                return download(session, params, indicator == null ? new EmptyProgressIndicator() : indicator);
            })));
    }

    private static PlatformDownloadResult download(LspPluginSession session, PlatformDownloadParams params, ProgressIndicator indicator) {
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
            downloader.download(indicator, null);
            File archive = Objects.requireNonNull(downloader.getFile());
            try {
                indicator.setText2(ExternalServiceLocalize.progressExtractingPlatform());
                PluginDownloader.extractPlatform(archive, PLATFORM_PREFIX, directory);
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
