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
import consulo.container.plugin.PluginDescriptor;
import consulo.container.plugin.PluginIds;
import consulo.container.plugin.PluginManager;
import consulo.externalService.impl.internal.update.PlatformOrPluginUpdateChecker;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import jakarta.inject.Inject;

import java.util.concurrent.CompletableFuture;

/**
 * Lists the plugins of the repository which can be installed, with whether each is installed already.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspPluginAvailableHandler implements LspMethodHandler<PluginAvailableParams> {
    private final Application myApplication;

    @Inject
    public LspPluginAvailableHandler(Application application) {
        myApplication = application;
    }

    @Override
    public String getMethod() {
        return "consulo/plugins/available";
    }

    @Override
    public Class<PluginAvailableParams> getParamsClass() {
        return PluginAvailableParams.class;
    }

    @Override
    public CompletableFuture<PluginListResult> handle(LspRequestContext context, PluginAvailableParams params) {
        LspPluginSession session = LspPluginSession.of(context, myApplication);
        return session.repository(params.refresh).thenApply(plugins -> {
            PluginListResult result = new PluginListResult();
            for (PluginDescriptor plugin : plugins) {
                // the distributions of the platform are updated, not installed
                if (PlatformOrPluginUpdateChecker.isPlatform(plugin.getPluginId()) || PluginIds.isPlatformPlugin(plugin.getPluginId())) {
                    continue;
                }
                PluginInfo info = LspPluginListHandler.toInfo(plugin);
                info.installed = PluginManager.findPlugin(plugin.getPluginId()) != null || session.isInstalled(plugin.getPluginId());
                info.loaded = false;
                info.status = "";
                result.plugins.add(info);
            }
            LspPluginListHandler.sort(result.plugins);
            return result;
        });
    }
}
