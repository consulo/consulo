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
import consulo.container.plugin.PluginDescriptor;
import consulo.container.plugin.PluginId;
import consulo.container.plugin.PluginIds;
import consulo.container.plugin.PluginManager;
import consulo.externalService.impl.internal.plugin.ui.action.UninstallPluginAction;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;

import java.util.concurrent.CompletableFuture;

/**
 * Uninstalls plugins: they are removed when the server starts again.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspPluginUninstallHandler implements LspMethodHandler<PluginIdsParams> {
    @Override
    public String getMethod() {
        return "consulo/plugins/uninstall";
    }

    @Override
    public Class<PluginIdsParams> getParamsClass() {
        return PluginIdsParams.class;
    }

    @Override
    public CompletableFuture<PluginChangeResult> handle(LspRequestContext context, PluginIdsParams params) {
        PluginChangeResult result = new PluginChangeResult();
        for (String id : params.ids) {
            PluginId pluginId = PluginId.getId(id);
            PluginDescriptor descriptor = PluginManager.findPlugin(pluginId);
            if (descriptor == null) {
                return CompletableFuture.failedFuture(
                    new LspResponseException(LspErrorCodes.REQUEST_FAILED, "No plugin " + id + " is installed")
                );
            }
            if (PluginIds.isPlatformPlugin(pluginId)) {
                return CompletableFuture.failedFuture(
                    new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The plugin " + id + " is part of the platform")
                );
            }
            if (descriptor.isDeleted() || UninstallPluginAction.uninstallPlugin(descriptor)) {
                result.changed.add(id);
            }
        }
        result.restartRequired = !result.changed.isEmpty();
        return CompletableFuture.completedFuture(result);
    }
}
