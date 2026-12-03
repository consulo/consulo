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
package consulo.externalService.impl.internal.update;

import consulo.application.AccessToken;
import consulo.application.Application;
import consulo.application.internal.plugin.DynamicPluginManager;
import consulo.application.internal.plugin.DynamicPluginSession;
import consulo.application.internal.plugin.DynamicPluginSessionResult;
import consulo.application.plugin.PluginActionListener;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.Task;
import consulo.container.plugin.PluginDescriptor;
import consulo.container.plugin.PluginId;
import consulo.container.plugin.PluginManager;
import consulo.externalService.impl.internal.plugin.InstalledPluginsState;
import consulo.externalService.impl.internal.plugin.PluginNode;
import consulo.externalService.impl.internal.pluginHistory.UpdateHistory;
import consulo.externalService.internal.PlatformOrPluginUpdateResultType;
import consulo.externalService.internal.UpdateSettingsEx;
import consulo.externalService.localize.ExternalServiceLocalize;
import consulo.externalService.update.UpdateSettings;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.*;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

/**
 * The download and install work behind the update and install dialogs, shared by the frontends - a dialog only
 * decides what to show, this one does what was confirmed.
 */
public final class PlatformOrPluginInstallProcess {
    private static final Logger LOG = Logger.getInstance(PlatformOrPluginInstallProcess.class);

    private PlatformOrPluginInstallProcess() {
    }

    @RequiredUIAccess
    public static void run(
        Application application,
        @Nullable Project project,
        List<PlatformOrPluginNode> nodes,
        PlatformOrPluginUpdateResultType type,
        @Nullable String platformVersion,
        @Nullable Component component,
        @Nullable Consumer<Collection<PluginDescriptor>> afterCallback,
        boolean modalProgress
    ) {
        if (UpdateBusyLocker.isBusy()) {
            return;
        }

        UIAccess uiAccess = UIAccess.current();

        Consumer<ProgressIndicator> processor = indicator -> {
            List<PluginDescriptor> installed = new ArrayList<>(nodes.size());

            // update list contains broken plugins
            List<PluginDescriptor> toDownload = nodes.stream()
                .map(PlatformOrPluginNode::getFutureDescriptor)
                .filter(Objects::nonNull)
                .toList();

            double[] shares = CompositePluginInstallIndicator.shares(
                toDownload.stream().mapToLong(PluginDownloader::getExpectedLength).toArray()
            );

            indicator.setIndeterminate(false);
            indicator.setFraction(0);

            List<PluginDownloader> forInstall = new ArrayList<>(toDownload.size());
            double start = 0;
            for (int i = 0; i < toDownload.size(); i++) {
                PluginDescriptor pluginDescriptor = toDownload.get(i);

                try {
                    PluginDownloader downloader = PluginDownloader.createDownloader(
                        pluginDescriptor,
                        platformVersion,
                        type != PlatformOrPluginUpdateResultType.PLUGIN_INSTALL
                    );

                    forInstall.add(downloader);

                    downloader.download(new CompositePluginInstallIndicator(indicator, start, shares[i]), component);

                    start += shares[i];
                }
                catch (PluginDownloadFailedException e) {
                    LOG.warn("Download failed", e);
                    uiAccess.give(() -> MessageBoxes.okError(e).showAsync());
                    return;
                }
            }

            indicator.setText(ExternalServiceLocalize.progressInstallingPlugins());

            UpdateHistory updateHistory = application.getInstance(UpdateHistory.class);

            DynamicPluginManager dynamicPluginManager = application.getInstance(DynamicPluginManager.class);
            boolean loadWithoutRestart = type == PlatformOrPluginUpdateResultType.PLUGIN_INSTALL && dynamicPluginManager.isEnabled();

            InstalledPluginsState installedPluginsState = InstalledPluginsState.getInstance();
            Map<PluginDescriptor, Path> toLoad = new LinkedHashMap<>();
            for (PluginDownloader downloader : forInstall) {
                try {
                    // already was installed
                    if (installedPluginsState.wasUpdated(downloader.getPluginId())) {
                        continue;
                    }

                    installedPluginsState.getUpdatedPlugins().add(downloader.getPluginId());

                    PluginDescriptor pluginDescriptor = downloader.getPluginDescriptor();
                    if (loadWithoutRestart && PluginManager.findPlugin(downloader.getPluginId()) == null) {
                        toLoad.put(pluginDescriptor, downloader.installNow());
                    }
                    else {
                        downloader.install(indicator, true);
                    }

                    if (pluginDescriptor instanceof PluginNode pluginNode) {
                        pluginNode.setInstallStatus(PluginNode.STATUS_DOWNLOADED);

                        if (type == PlatformOrPluginUpdateResultType.PLUGIN_INSTALL && pluginDescriptor.isExperimental()) {
                            updateHistory.setShowExperimentalWarning(true);
                        }
                    }

                    installed.add(pluginDescriptor);
                }
                catch (IOException e) {
                    LOG.warn("Installation failed", e);
                    uiAccess.give(() -> MessageBoxes.okError(e).showAsync());
                    return;
                }
            }

            if (!toLoad.isEmpty()) {
                DynamicPluginSession session = dynamicPluginManager.createSession();
                toLoad.values().forEach(session::install);
                DynamicPluginSessionResult result = session.apply();
                for (PluginDescriptor pluginDescriptor : toLoad.keySet()) {
                    if (pluginDescriptor instanceof PluginNode pluginNode
                        && PluginManager.findPlugin(pluginDescriptor.getPluginId()) != null
                        && !result.getRestartRequired().contains(pluginDescriptor.getPluginId())) {
                        pluginNode.setInstallStatus(PluginNode.STATUS_INSTALLED);
                    }
                }
            }

            application.getMessageBus().syncPublisher(PluginActionListener.class).pluginsInstalled(
                installed.stream()
                    .filter(it -> it instanceof PluginNode)
                    .map(PluginDescriptor::getPluginId)
                    .toArray(PluginId[]::new)
            );


            if (afterCallback != null) {
                afterCallback.accept(installed);
            }

            if (type != PlatformOrPluginUpdateResultType.PLUGIN_INSTALL) {
                uiAccess.give(() -> {
                    UpdateSettingsEx updateSettings = (UpdateSettingsEx) UpdateSettings.getInstance();
                    updateSettings.setLastCheckResult(PlatformOrPluginUpdateResultType.RESTART_REQUIRED);

                    askRestart(application, component);
                });
            }
        };

        if (modalProgress) {
            Task.Modal.queue(
                project,
                ExternalServiceLocalize.progressDownloadPlugins(),
                true,
                progressIndicator -> {
                    try (AccessToken ignored = UpdateBusyLocker.block()) {
                        processor.accept(progressIndicator);
                    }
                }
            );
        }
        else {
            Task.Backgroundable.queue(
                project,
                ExternalServiceLocalize.progressDownloadPlugins(),
                true,
                progressIndicator -> {
                    try (AccessToken ignored = UpdateBusyLocker.block()) {
                        processor.accept(progressIndicator);
                    }
                }
            );
        }
    }

    /**
     * The unified counterpart of {@code PluginInstallUtil#showRestartDialog} - asks and, when agreed, restarts
     * or exits depending on what the platform is capable of.
     */
    @RequiredUIAccess
    public static void askRestart(Application application, Component component) {
        boolean restartCapable = application.isRestartCapable();

        MessageBoxBuilder<Boolean> alert = MessageBoxBuilder.create();
        alert.asQuestion();
        alert.title(ExternalServiceLocalize.titlePluginsChanged());
        alert.text(
            restartCapable
                ? ExternalServiceLocalize.messageIdeaRestartRequired(application.getName())
                : ExternalServiceLocalize.messageIdeaShutdownRequired(application.getName())
        );

        alert.button(
            MessageButtonRole.YES,
            restartCapable ? ExternalServiceLocalize.actionRestartText() : ExternalServiceLocalize.actionShutdownText(),
            Boolean.TRUE
        );
        alert.asDefaultButton();

        alert.button(MessageButtonRole.NO, ExternalServiceLocalize.actionPostponeText(), Boolean.FALSE);
        alert.asExitButton();

        alert.showAsync(component).whenComplete((agreed, error) -> {
            if (Boolean.TRUE.equals(agreed)) {
                application.restart(true);
            }
        });
    }
}
