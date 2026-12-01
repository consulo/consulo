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

import consulo.application.Application;
import consulo.application.eap.EarlyAccessProgramManager;
import consulo.application.progress.EmptyProgressIndicator;
import consulo.container.plugin.PluginDescriptor;
import consulo.container.plugin.PluginId;
import consulo.externalService.impl.internal.repository.RepositoryHelper;
import consulo.externalService.update.UpdateSettings;
import consulo.lsp.server.LspRequestContext;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * What the plugin methods of one client share: the plugins of the repository, loaded once for a while, and the plugins
 * installed since the start, which are loaded at the next one.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public final class LspPluginSession {
    private static final Key<LspPluginSession> KEY = Key.create(LspPluginSession.class);
    private static final Object LOCK = new Object();
    private static final long REPOSITORY_TTL_MILLIS = TimeUnit.MINUTES.toMillis(10);

    private final Application myApplication;
    private final Map<PluginId, PluginDescriptor> myInstalled = new ConcurrentHashMap<>();
    private final Map<PluginId, PluginDescriptor> myUpdates = new ConcurrentHashMap<>();
    private final Map<PluginId, PluginDescriptor> myUpdated = new ConcurrentHashMap<>();
    private volatile @Nullable PluginDescriptor myPlatformUpdate;

    private @Nullable CompletableFuture<List<PluginDescriptor>> myRepository;
    private long myRepositoryLoadedAt;

    private LspPluginSession(Application application) {
        myApplication = application;
    }

    public static LspPluginSession of(LspRequestContext context, Application application) {
        LspPluginSession session = context.getUserData(KEY);
        if (session != null) {
            return session;
        }
        synchronized (LOCK) {
            session = context.getUserData(KEY);
            if (session == null) {
                session = new LspPluginSession(application);
                context.putUserData(KEY, session);
            }
            return session;
        }
    }

    /**
     * @return runs the work off the thread of the request, on a pooled thread of the application
     */
    public Executor pooled() {
        return command -> myApplication.executeOnPooledThread(command);
    }

    /**
     * @param refresh load again even when the plugins loaded a while ago are still fresh
     */
    public CompletableFuture<List<PluginDescriptor>> repository(boolean refresh) {
        synchronized (this) {
            CompletableFuture<List<PluginDescriptor>> repository = myRepository;
            boolean fresh = System.currentTimeMillis() - myRepositoryLoadedAt < REPOSITORY_TTL_MILLIS;
            if (repository != null && !refresh && (fresh || !repository.isDone()) && !repository.isCompletedExceptionally()) {
                return repository;
            }

            CompletableFuture<List<PluginDescriptor>> loading = CompletableFuture.supplyAsync(() -> {
                try {
                    return RepositoryHelper.loadOnlyPluginsFromRepository(
                        new EmptyProgressIndicator(),
                        myApplication.getInstance(UpdateSettings.class).getChannel(),
                        myApplication.getInstance(EarlyAccessProgramManager.class),
                        null
                    );
                }
                catch (Exception e) {
                    throw new IllegalStateException("The plugin repository can't be loaded: " + e.getMessage(), e);
                }
            }, pooled());
            myRepository = loading;
            myRepositoryLoadedAt = System.currentTimeMillis();
            return loading;
        }
    }

    /**
     * The plugins loaded from the repository, and what the last update check found, were for another channel
     */
    public void channelChanged() {
        synchronized (this) {
            myRepository = null;
        }
        checked(Map.of(), null);
    }

    public void installed(Collection<PluginDescriptor> descriptors) {
        for (PluginDescriptor descriptor : descriptors) {
            myInstalled.put(descriptor.getPluginId(), descriptor);
        }
    }

    /**
     * @return the plugins installed since the start, loaded at the next one
     */
    public Collection<PluginDescriptor> getInstalled() {
        return myInstalled.values();
    }

    public boolean isInstalled(PluginId pluginId) {
        return myInstalled.containsKey(pluginId);
    }

    /**
     * Keeps what the last update check found, which an update applies
     */
    public void checked(Map<PluginId, PluginDescriptor> updates, @Nullable PluginDescriptor platform) {
        myUpdates.clear();
        myUpdates.putAll(updates);
        myPlatformUpdate = platform;
    }

    public @Nullable PluginDescriptor findUpdate(PluginId pluginId) {
        return myUpdates.get(pluginId);
    }

    public @Nullable PluginDescriptor getPlatformUpdate() {
        return myPlatformUpdate;
    }

    public void updated(Collection<PluginDescriptor> descriptors) {
        for (PluginDescriptor descriptor : descriptors) {
            myUpdated.put(descriptor.getPluginId(), descriptor);
        }
    }

    /**
     * @return the version an installed plugin is updated to at the next start, or null when it is not updated
     */
    public @Nullable String getUpdatedVersion(PluginId pluginId) {
        PluginDescriptor descriptor = myUpdated.get(pluginId);
        return descriptor == null ? null : descriptor.getVersion();
    }

    public boolean hasUpdated() {
        return !myUpdated.isEmpty();
    }
}
