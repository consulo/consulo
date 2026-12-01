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
package consulo.lsp.ide.impl.internal.startup;

import consulo.application.impl.internal.start.ApplicationStarter;
import consulo.application.impl.internal.start.StartupUtil;
import consulo.application.internal.start.StartupActionScriptManager;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.container.boot.ContainerPathManager;
import consulo.container.boot.ContainerStartup;
import consulo.container.util.StatCollector;
import consulo.logging.Logger;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;

/**
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspContainerStartup implements ContainerStartup {
    @Override
    public ContainerPathManager createPathManager(Map<String, Object> args) {
        return new LspContainerPathManager();
    }

    @Override
    public void run(Map<String, Object> map) {
        StatCollector stat = (StatCollector) Objects.requireNonNull(map.get(STAT_COLLECTOR));
        String[] args = (String[]) Objects.requireNonNull(map.get(ARGS));

        StartupUtil.initializeLogger();

        new Thread(() -> start(stat, args), "Consulo App Start").start();
    }

    @Override
    public void destroy() {
    }

    private static void start(StatCollector stat, String[] args) {
        ApplicationStarter.installExceptionHandler(() -> Logger.getInstance(LspContainerStartup.class));

        try {
            StartupActionScriptManager.executeActionScript();
        }
        catch (IOException e) {
            Logger.getInstance(LspContainerStartup.class).error(e);
            return;
        }

        Runnable appInitializeMark = stat.mark(StatCollector.APP_INITIALIZE);

        StartupUtil.prepareAndStart(args, stat, LspImportantFolderLocker::new, LspCommandLineArgs::new, (newConfigFolder, commandLineArgs) -> {
            ApplicationStarter starter = new LspApplicationStarter(commandLineArgs, stat);

            AppExecutorUtil.getAppExecutorService().execute(() -> starter.run(stat, appInitializeMark, newConfigFolder));
        });
    }
}
