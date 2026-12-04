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
import consulo.container.plugin.PluginId;
import consulo.container.plugin.PluginIds;
import consulo.container.plugin.PluginManager;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;

/**
 * Lists the installed plugins: whether each is loaded, and why not when it is not, with the ones installed or
 * uninstalled since the start, which wait for the next one.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspPluginListHandler implements LspMethodHandler<PluginListParams> {
    private final Application myApplication;

    @Inject
    public LspPluginListHandler(Application application) {
        myApplication = application;
    }

    @Override
    public String getMethod() {
        return "consulo/plugins/list";
    }

    @Override
    public Class<PluginListParams> getParamsClass() {
        return PluginListParams.class;
    }

    @Override
    public CompletableFuture<PluginListResult> handle(LspRequestContext context, PluginListParams params) {
        LspPluginSession session = LspPluginSession.of(context, myApplication);

        PluginListResult result = new PluginListResult();
        for (PluginDescriptor plugin : PluginManager.getPlugins()) {
            PluginInfo info = toInfo(plugin);
            info.installed = true;
            info.pendingUninstall = plugin.isDeleted();
            info.pendingUpdateVersion = session.getUpdatedVersion(plugin.getPluginId());
            result.restartRequired |= info.pendingUninstall || info.pendingUpdateVersion != null;
            result.plugins.add(info);
        }
        for (PluginDescriptor plugin : session.getInstalled()) {
            if (PluginManager.findPlugin(plugin.getPluginId()) != null) {
                continue;
            }
            PluginInfo info = toInfo(plugin);
            info.installed = true;
            info.pendingInstall = true;
            info.loaded = false;
            info.status = "";
            result.restartRequired = true;
            result.plugins.add(info);
        }
        sort(result.plugins);
        return CompletableFuture.completedFuture(result);
    }

    static void sort(List<PluginInfo> plugins) {
        plugins.sort(Comparator.comparing((PluginInfo it) -> it.name, String.CASE_INSENSITIVE_ORDER));
    }

    static PluginInfo toInfo(PluginDescriptor plugin) {
        PluginId pluginId = plugin.getPluginId();

        PluginInfo info = new PluginInfo();
        info.id = pluginId.getIdString();
        String name = plugin.getName();
        info.name = name == null || name.isEmpty() ? info.id : name;
        info.version = plugin.getVersion();
        info.vendor = plugin.getVendor();
        info.description = plugin.getDescription();
        info.status = plugin.getStatus().name();
        info.loaded = plugin.isLoaded();
        info.platform = PluginIds.isPlatformPlugin(pluginId);
        info.experimental = plugin.isExperimental();
        info.downloads = plugin.getDownloads();
        info.tags.addAll(new TreeSet<>(plugin.getTags()));
        for (PluginId dependency : plugin.getOptionalDependentPluginIds()) {
            info.optionalDependencies.add(dependency.getIdString());
        }
        for (PluginId dependency : plugin.getDependentPluginIds()) {
            if (!info.optionalDependencies.contains(dependency.getIdString())) {
                info.dependencies.add(dependency.getIdString());
            }
        }
        info.iconLight = encode(plugin.getIconBytes(false));
        info.iconDark = encode(plugin.getIconBytes(true));
        return info;
    }

    private static @Nullable String encode(byte[] icon) {
        return icon.length == 0 ? null : Base64.getEncoder().encodeToString(icon);
    }
}
