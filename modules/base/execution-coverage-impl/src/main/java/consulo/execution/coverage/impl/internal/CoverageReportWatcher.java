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
package consulo.execution.coverage.impl.internal;

import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.coverage.BaseCoverageSuite;
import consulo.execution.coverage.CoverageSuite;
import consulo.execution.coverage.CoverageSuiteListener;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.DefaultCoverageFileProvider;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.io.FileUtil;
import consulo.virtualFileSystem.FileWatchService;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.event.BulkFileListener;
import consulo.virtualFileSystem.event.VFileContentChangeEvent;
import consulo.virtualFileSystem.event.VFileCreateEvent;
import consulo.virtualFileSystem.event.VFileEvent;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Follows the files of the shown suites which are not written by the ide, so a report shows the last run of an external tool.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
final class CoverageReportWatcher implements CoverageSuiteListener, BulkFileListener, Disposable {
    private static final Logger LOG = Logger.getInstance(CoverageReportWatcher.class);

    private static final int RELOAD_DELAY_MILLIS = 300;

    private final CoverageDataManagerImpl myDataManager;
    private final Project myProject;

    private volatile Set<String> myPaths = Set.of();
    private Set<FileWatchService.WatchRequest> myWatchRequests = Set.of();
    private @Nullable Future<?> myReload;

    CoverageReportWatcher(CoverageDataManagerImpl dataManager, Project project) {
        myDataManager = dataManager;
        myProject = project;
        Disposer.register(project, this);
        project.getMessageBus().connect(this).subscribe(BulkFileListener.class, this);
    }

    @Override
    public void beforeSuiteChosen() {
        watch(Set.of());
    }

    @Override
    public void afterSuiteChosen() {
        CoverageSuitesBundle bundle = myDataManager.getCurrentSuitesBundle();
        Set<String> paths = new HashSet<>();
        for (CoverageSuite suite : bundle == null ? new CoverageSuite[0] : bundle.getSuites()) {
            if (isExternal(suite)) {
                paths.add(getPath(suite));
            }
        }
        watch(paths);
    }

    private static boolean isExternal(CoverageSuite suite) {
        return suite instanceof BaseCoverageSuite
            && suite.getCoverageDataFileProvider() instanceof DefaultCoverageFileProvider
            && !CoverageDataManagerImpl.isCachedData(suite.getCoverageDataFileName());
    }

    private static String getPath(CoverageSuite suite) {
        return FileUtil.toSystemIndependentName(suite.getCoverageDataFileName());
    }

    private synchronized void watch(Set<String> paths) {
        FileWatchService watchService = FileWatchService.getInstance();
        watchService.removeWatchedRoots(myWatchRequests);
        myPaths = paths;
        myWatchRequests = watchService.addRootsToWatch(paths.stream().map(Path::of).toList(), false);
        if (!paths.isEmpty()) {
            // there are no events about a file nobody asked for
            AppExecutorUtil.getAppExecutorService().execute(() -> paths.forEach(LocalFileSystem.getInstance()::refreshAndFindFileByPath));
        }
    }

    @Override
    public void after(List<? extends VFileEvent> events) {
        Set<String> paths = myPaths;
        if (paths.isEmpty()) {
            return;
        }
        for (VFileEvent event : events) {
            if ((event instanceof VFileContentChangeEvent || event instanceof VFileCreateEvent) && paths.contains(event.getPath())) {
                scheduleReload();
                return;
            }
        }
    }

    private synchronized void scheduleReload() {
        if (myReload != null) {
            myReload.cancel(false);
        }
        myReload = AppExecutorUtil.getAppScheduledExecutorService().schedule(this::reload, RELOAD_DELAY_MILLIS, TimeUnit.MILLISECONDS);
    }

    private void reload() {
        CoverageSuitesBundle bundle = myDataManager.getCurrentSuitesBundle();
        if (bundle == null || myProject.isDisposed()) {
            return;
        }

        boolean reloaded = false;
        for (CoverageSuite suite : bundle.getSuites()) {
            if (!isExternal(suite)) {
                continue;
            }
            try {
                long timeStamp = Files.getLastModifiedTime(Path.of(suite.getCoverageDataFileName())).toMillis();
                if (timeStamp != suite.getLastCoverageTimeStamp()) {
                    ((BaseCoverageSuite) suite).reloadCoverageData(timeStamp);
                    reloaded = true;
                }
            }
            catch (IOException e) {
                // the tool may be about to write the file again
                LOG.info("Cannot read " + suite.getCoverageDataFileName(), e);
            }
        }
        if (reloaded) {
            myProject.getUIAccess().give(() -> {
                if (!myProject.isDisposed()) {
                    myDataManager.suitesReloaded(bundle);
                }
            });
        }
    }

    @Override
    public void dispose() {
        synchronized (this) {
            if (myReload != null) {
                myReload.cancel(false);
            }
        }
        FileWatchService.getInstance().removeWatchedRoots(myWatchRequests);
    }
}
