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
import consulo.container.plugin.PluginManager;
import consulo.externalService.impl.internal.plugin.InstalledPluginsState;
import consulo.externalService.impl.internal.plugin.PluginInstallUtil;
import consulo.externalService.impl.internal.update.PluginDownloader;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Downloads the updates the last check found: an updated plugin replaces the installed one at the next start, a plugin an
 * update needs is installed with it.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspUpdateApplyHandler implements LspMethodHandler<UpdateApplyParams> {
    private final Application myApplication;

    @Inject
    public LspUpdateApplyHandler(Application application) {
        myApplication = application;
    }

    @Override
    public String getMethod() {
        return "consulo/updates/apply";
    }

    @Override
    public Class<UpdateApplyParams> getParamsClass() {
        return UpdateApplyParams.class;
    }

    @Override
    public CompletableFuture<PluginChangeResult> handle(LspRequestContext context, UpdateApplyParams params) {
        LspPluginSession session = LspPluginSession.of(context, myApplication);
        return CompletableFuture.supplyAsync(() -> apply(session, params), session.pooled());
    }

    private static PluginChangeResult apply(LspPluginSession session, UpdateApplyParams params) {
        List<PluginDescriptor> toDownload = new ArrayList<>();
        for (String id : params.ids) {
            PluginDescriptor update = session.findUpdate(PluginId.getId(id));
            if (update == null) {
                throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "No update of " + id + " was found: check for updates first");
            }
            toDownload.add(update);
        }

        ProgressIndicator indicator = new EmptyProgressIndicator();
        InstalledPluginsState state = InstalledPluginsState.getInstance();
        List<PluginDescriptor> updated = new ArrayList<>();
        List<PluginDescriptor> installed = new ArrayList<>();
        PluginChangeResult result = new PluginChangeResult();
        try {
            for (PluginDescriptor descriptor : toDownload) {
                PluginDownloader downloader = PluginDownloader.createDownloader(descriptor, params.platformVersion, true);
                downloader.download(indicator, null);
                downloader.install(indicator, true);

                state.getUpdatedPlugins().add(descriptor.getPluginId());
                if (PluginManager.findPlugin(descriptor.getPluginId()) != null) {
                    updated.add(descriptor);
                }
                else {
                    installed.add(descriptor);
                }
                result.changed.add(descriptor.getPluginId().getIdString());
            }
        }
        catch (Exception e) {
            throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The update failed: " + e.getMessage());
        }
        finally {
            session.updated(updated);
            session.installed(installed);
            PluginInstallUtil.markInstalled(installed);
        }

        result.restartRequired = !result.changed.isEmpty();
        return result;
    }
}
