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
import consulo.application.progress.ProgressIndicator;
import consulo.container.plugin.PluginDescriptor;
import consulo.container.plugin.PluginId;
import consulo.externalService.impl.internal.plugin.PluginInstallUtil;
import consulo.externalService.impl.internal.update.PluginDownloader;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Downloads plugins of the repository with the dependencies they need, which are not installed yet. They are unpacked
 * and loaded when the server starts again.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspPluginInstallHandler implements LspMethodHandler<PluginIdsParams> {
    private final Application myApplication;

    @Inject
    public LspPluginInstallHandler(Application application) {
        myApplication = application;
    }

    @Override
    public String getMethod() {
        return "consulo/plugins/install";
    }

    @Override
    public Class<PluginIdsParams> getParamsClass() {
        return PluginIdsParams.class;
    }

    @Override
    public CompletableFuture<PluginChangeResult> handle(LspRequestContext context, PluginIdsParams params) {
        LspPluginSession session = LspPluginSession.of(context, myApplication);
        return session.repository(false).thenApplyAsync(repository -> install(session, repository, params.ids), session.pooled());
    }

    private static PluginChangeResult install(LspPluginSession session, List<PluginDescriptor> repository, List<String> ids) {
        List<PluginDescriptor> requested = new ArrayList<>();
        for (String id : ids) {
            PluginId pluginId = PluginId.getId(id);
            PluginDescriptor descriptor = repository.stream().filter(it -> it.getPluginId().equals(pluginId)).findFirst().orElse(null);
            if (descriptor == null) {
                throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The repository has no plugin " + id);
            }
            requested.add(descriptor);
        }

        Set<PluginDescriptor> toInstall = PluginInstallUtil.getPluginsForInstall(requested, repository);

        ProgressIndicator indicator = new EmptyProgressIndicator();
        List<PluginDescriptor> installed = new ArrayList<>();
        for (PluginDescriptor descriptor : toInstall) {
            try {
                PluginDownloader downloader = PluginDownloader.createDownloader(descriptor, false);
                downloader.download(indicator, null);
                downloader.install(indicator, true);
                installed.add(descriptor);
            }
            catch (Exception e) {
                session.installed(installed);
                PluginInstallUtil.markInstalled(installed);
                throw new LspResponseException(
                    LspErrorCodes.REQUEST_FAILED,
                    "The plugin " + descriptor.getName() + " can't be installed: " + e.getMessage()
                );
            }
        }

        session.installed(installed);
        PluginInstallUtil.markInstalled(installed);

        PluginChangeResult result = new PluginChangeResult();
        for (PluginDescriptor descriptor : installed) {
            result.changed.add(descriptor.getPluginId().getIdString());
        }
        result.restartRequired = !installed.isEmpty();
        return result;
    }
}
