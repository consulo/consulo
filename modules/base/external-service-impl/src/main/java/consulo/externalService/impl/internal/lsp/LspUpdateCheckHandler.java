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
import consulo.application.internal.ApplicationInfo;
import consulo.application.progress.EmptyProgressIndicator;
import consulo.application.progress.ProgressIndicator;
import consulo.container.plugin.PluginDescriptor;
import consulo.container.plugin.PluginId;
import consulo.container.plugin.PluginIds;
import consulo.container.plugin.PluginManager;
import consulo.externalService.impl.internal.repository.RepositoryHelper;
import consulo.externalService.impl.internal.update.PlatformPluginId;
import consulo.externalService.update.UpdateChannel;
import consulo.externalService.update.UpdateSettings;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.util.lang.StringUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Asks the repository whether there is a newer build of the server, and newer versions of the installed plugins: for the
 * newer build when there is one, since the plugins of the running build may not load on it.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspUpdateCheckHandler implements LspMethodHandler<UpdateCheckParams> {
    private final Application myApplication;

    @Inject
    public LspUpdateCheckHandler(Application application) {
        myApplication = application;
    }

    @Override
    public String getMethod() {
        return "consulo/updates/check";
    }

    @Override
    public Class<UpdateCheckParams> getParamsClass() {
        return UpdateCheckParams.class;
    }

    @Override
    public CompletableFuture<UpdateCheckResult> handle(LspRequestContext context, UpdateCheckParams params) {
        LspPluginSession session = LspPluginSession.of(context, myApplication);
        return CompletableFuture.supplyAsync(() -> check(session), session.pooled());
    }

    private UpdateCheckResult check(LspPluginSession session) {
        ProgressIndicator indicator = new EmptyProgressIndicator();
        UpdateChannel channel = myApplication.getInstance(UpdateSettings.class).getChannel();
        String currentBuild = ApplicationInfo.getInstance().getBuild().asString();

        List<PluginDescriptor> remote = load(indicator, channel, null);

        PluginId platformId = PlatformPluginId.LSP_SERVER.getPluginId();
        PluginDescriptor platform = remote.stream()
            .filter(it -> platformId.equals(it.getPluginId()))
            .filter(it -> StringUtil.compareVersionNumbers(it.getVersion(), currentBuild) > 0)
            .findFirst()
            .orElse(null);
        if (platform != null) {
            remote = load(indicator, channel, platform.getVersion());
        }

        Map<PluginId, PluginDescriptor> updates = new LinkedHashMap<>();
        for (PluginDescriptor installed : PluginManager.getPlugins()) {
            PluginId pluginId = installed.getPluginId();
            if (PluginIds.isPlatformPlugin(pluginId) || installed.isDeleted() || session.getUpdatedVersion(pluginId) != null) {
                continue;
            }
            PluginDescriptor newer = find(remote, pluginId);
            if (newer != null && isNewer(newer.getVersion(), installed.getVersion())) {
                updates.put(pluginId, newer);
                collectMissing(newer, remote, updates);
            }
        }
        session.checked(updates, platform);

        UpdateCheckResult result = new UpdateCheckResult();
        if (platform != null) {
            PlatformUpdate update = new PlatformUpdate();
            update.currentVersion = currentBuild;
            update.version = StringUtil.notNullize(platform.getVersion());
            update.name = StringUtil.notNullize(platform.getName(), "Consulo");
            result.platform = update;
        }
        for (PluginDescriptor newer : updates.values()) {
            PluginDescriptor installed = PluginManager.findPlugin(newer.getPluginId());
            PluginInfo info = LspPluginListHandler.toInfo(newer);
            PluginUpdate update = new PluginUpdate();
            update.id = info.id;
            update.name = info.name;
            update.currentVersion = installed == null ? null : installed.getVersion();
            update.version = newer.getVersion();
            update.iconLight = info.iconLight;
            update.iconDark = info.iconDark;
            result.plugins.add(update);
        }
        return result;
    }

    private static List<PluginDescriptor> load(ProgressIndicator indicator, UpdateChannel channel, @Nullable String build) {
        try {
            return RepositoryHelper.loadPluginsFromRepository(indicator, channel, build, false, null);
        }
        catch (Exception e) {
            throw new IllegalStateException("The plugin repository can't be loaded: " + e.getMessage(), e);
        }
    }

    /**
     * A plugin built locally is not replaced by the one of the repository
     */
    private static boolean isNewer(@Nullable String remoteVersion, @Nullable String installedVersion) {
        if (remoteVersion == null || installedVersion == null || installedVersion.contains("SNAPSHOT")) {
            return false;
        }
        return StringUtil.compareVersionNumbers(remoteVersion, installedVersion) > 0;
    }

    private static void collectMissing(PluginDescriptor plugin, List<PluginDescriptor> remote, Map<PluginId, PluginDescriptor> updates) {
        PluginId[] optional = plugin.getOptionalDependentPluginIds();
        for (PluginId dependency : plugin.getDependentPluginIds()) {
            if (updates.containsKey(dependency) || PluginManager.findPlugin(dependency) != null || contains(optional, dependency)) {
                continue;
            }
            PluginDescriptor missing = find(remote, dependency);
            if (missing != null) {
                updates.put(dependency, missing);
                collectMissing(missing, remote, updates);
            }
        }
    }

    private static boolean contains(PluginId[] ids, PluginId id) {
        for (PluginId each : ids) {
            if (each.equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static @Nullable PluginDescriptor find(List<PluginDescriptor> plugins, PluginId pluginId) {
        for (PluginDescriptor plugin : plugins) {
            if (plugin.getPluginId().equals(pluginId)) {
                return plugin;
            }
        }
        return null;
    }
}
