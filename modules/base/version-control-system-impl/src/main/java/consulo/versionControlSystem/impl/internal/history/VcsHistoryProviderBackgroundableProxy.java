/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.versionControlSystem.impl.internal.history;

import consulo.application.Application;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.progress.Task;
import consulo.component.ProcessCanceledException;
import consulo.project.Project;
import consulo.ui.ModalityState;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.function.ThrowingSupplier;
import consulo.versionControlSystem.*;
import consulo.versionControlSystem.diff.DiffProvider;
import consulo.versionControlSystem.diff.ItemLatestState;
import consulo.versionControlSystem.history.*;
import consulo.versionControlSystem.impl.internal.ProjectLevelVcsManagerImpl;
import consulo.versionControlSystem.impl.internal.VcsBackgroundableComputable;
import consulo.versionControlSystem.internal.BackgroundableActionEnabledHandler;
import consulo.versionControlSystem.internal.VcsBackgroundableActions;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.util.VcsUtil;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * also uses memory cache
 */
public class VcsHistoryProviderBackgroundableProxy {
    private final Project myProject;
    private final DiffProvider myDiffProvider;
    private final VcsHistoryProvider myDelegate;
    private VcsHistoryCache myVcsHistoryCache;
    private boolean myCachesHistory;
    private final HistoryComputerFactory myHistoryComputerFactory;
    private final VcsType myType;
    private VcsConfiguration myConfiguration;

    public VcsHistoryProviderBackgroundableProxy(AbstractVcs vcs, VcsHistoryProvider delegate, DiffProvider diffProvider) {
        myDelegate = delegate;
        myProject = vcs.getProject();
        myConfiguration = VcsConfiguration.getInstance(myProject);
        myCachesHistory = myDelegate instanceof VcsCacheableHistorySessionFactory;
        myDiffProvider = diffProvider;
        myVcsHistoryCache = ProjectLevelVcsManager.getInstance(myProject).getVcsHistoryCache();
        myType = vcs.getType();
        myHistoryComputerFactory = (filePath, consumer, vcsKey) -> {
            if (myCachesHistory) {
                return new CachingHistoryComputer(filePath, consumer, vcsKey);
            }
            else {
                return new SimpleHistoryComputer(filePath, consumer);
            }
        };
    }

    public void createSessionFor(
        VcsKey vcsKey, FilePath filePath, Consumer<VcsHistorySession> continuation,
        @Nullable VcsBackgroundableActions actionKey,
        boolean silent,
        @Nullable Consumer<VcsHistorySession> backgroundSpecialization
    ) {
        ThrowingSupplier<VcsHistorySession, VcsException> throwingSupplier =
            myHistoryComputerFactory.create(filePath, backgroundSpecialization, vcsKey);
        VcsBackgroundableActions resultingActionKey = actionKey == null ? VcsBackgroundableActions.CREATE_HISTORY_SESSION : actionKey;
        Object key = VcsBackgroundableActions.keyFrom(filePath);

        if (silent) {
            VcsBackgroundableComputable.createAndRunSilent(
                myProject,
                resultingActionKey,
                key,
                VcsLocalize.loadingFileHistoryProgress().get(),
                throwingSupplier,
                continuation
            );
        }
        else {
            VcsBackgroundableComputable.createAndRun(
                myProject,
                resultingActionKey,
                key,
                VcsLocalize.loadingFileHistoryProgress().get(),
                VcsLocalize.messageTitleCouldNotLoadFileHistory().get(),
                throwingSupplier,
                continuation,
                null
            );
        }
    }

    @RequiredUIAccess
    public void executeAppendableSession(
        VcsKey vcsKey,
        FilePath filePath,
        VcsAppendableHistorySessionPartner partner,
        @Nullable VcsBackgroundableActions actionKey,
        boolean canUseCache,
        boolean canUseLastRevisionCheck
    ) {
        doExecuteAppendableSession(vcsKey, filePath, null, partner, actionKey, canUseCache, canUseLastRevisionCheck);
    }

    /**
     * @throws UnsupportedOperationException if this proxy was created for {@link VcsHistoryProvider} instance,
     *                                       that doesn't implement {@link VcsHistoryProviderEx}
     */
    @RequiredUIAccess
    public void executeAppendableSession(
        VcsKey vcsKey,
        FilePath filePath,
        @Nullable VcsRevisionNumber startRevisionNumber,
        VcsAppendableHistorySessionPartner partner,
        @Nullable VcsBackgroundableActions actionKey
    ) {
        if (!(myDelegate instanceof VcsHistoryProviderEx)) {
            throw new UnsupportedOperationException();
        }
        doExecuteAppendableSession(vcsKey, filePath, startRevisionNumber, partner, actionKey, false, false);
    }

    @RequiredUIAccess
    private void doExecuteAppendableSession(
        VcsKey vcsKey,
        FilePath filePath,
        @Nullable VcsRevisionNumber startRevisionNumber,
        VcsAppendableHistorySessionPartner partner,
        @Nullable VcsBackgroundableActions actionKey,
        boolean canUseCache,
        boolean canUseLastRevisionCheck
    ) {
        if (myCachesHistory && canUseCache) {
            VcsAbstractHistorySession session = getFullHistoryFromCache(vcsKey, filePath);
            if (session != null) {
                // the partner asks the vcs about the current revision
                myProject.getApplication().executeOnPooledThread(() -> {
                    partner.reportCreatedEmptySession(session);
                    partner.finished();
                });
                return;
            }
        }

        ProjectLevelVcsManagerImpl vcsManager = (ProjectLevelVcsManagerImpl) ProjectLevelVcsManager.getInstance(myProject);
        VcsBackgroundableActions resultingActionKey = actionKey == null ? VcsBackgroundableActions.CREATE_HISTORY_SESSION : actionKey;

        BackgroundableActionEnabledHandler handler;
        handler = vcsManager.getBackgroundableActionHandler(resultingActionKey);
        // do not start same action twice
        Object key = VcsBackgroundableActions.keyFrom(filePath);
        if (handler.isInProgress(key)) {
            return;
        }

        handler.register(key);

        VcsAppendableHistorySessionPartner cachedPartner;
        if (myCachesHistory && startRevisionNumber == null) {
            cachedPartner = new HistoryPartnerProxy(partner, session -> {
                if (session == null) {
                    return;
                }
                VcsCacheableHistorySessionFactory<Serializable, VcsAbstractHistorySession> delegate =
                    (VcsCacheableHistorySessionFactory<Serializable, VcsAbstractHistorySession>) myDelegate;
                FilePath correctedPath = delegate.getUsedFilePath(session);
                myVcsHistoryCache.put(filePath, correctedPath, vcsKey, (VcsAbstractHistorySession) session.copy(), delegate, true);
            });
        }
        else {
            cachedPartner = partner;
        }
        reportHistory(filePath, startRevisionNumber, vcsKey, key, handler, cachedPartner, canUseLastRevisionCheck);
    }

    private VcsAbstractHistorySession getFullHistoryFromCache(VcsKey vcsKey, FilePath filePath) {
        VcsAbstractHistorySession full = myVcsHistoryCache.getFull(
            filePath,
            vcsKey,
            (VcsCacheableHistorySessionFactory<Serializable, VcsAbstractHistorySession>) myDelegate
        );
        if (full != null && myConfiguration.LIMIT_HISTORY && myConfiguration.MAXIMUM_HISTORY_ROWS < full.getRevisionList().size()) {
            List<VcsFileRevision> list = full.getRevisionList();
            List<VcsFileRevision> was = new ArrayList<>(list.subList(0, myConfiguration.MAXIMUM_HISTORY_ROWS));
            list.clear();
            list.addAll(was);
        }
        return full;
    }

    private void reportHistory(
        final FilePath filePath,
        final @Nullable VcsRevisionNumber startRevisionNumber,
        final VcsKey vcsKey,
        final Object actionKey,
        final BackgroundableActionEnabledHandler handler,
        final VcsAppendableHistorySessionPartner cachedPartner, final boolean canUseLastRevisionCheck
    ) {
        ProgressManager.getInstance().run(new Task.Backgroundable(myProject, VcsLocalize.loadingFileHistoryProgress(), true) {
            @Override
            public void run(ProgressIndicator indicator) {
                indicator.setText(VcsUtil.getPathForProgressPresentation(filePath.getIOFile()));
                indicator.setIndeterminate(true);
                try {
                    VcsAbstractHistorySession cachedSession;
                    if (canUseLastRevisionCheck
                        && myCachesHistory
                        && (cachedSession = getSessionFromCacheWithLastRevisionCheck(filePath, vcsKey)) != null) {
                        cachedPartner.reportCreatedEmptySession(cachedSession);
                    }
                    else if (myDelegate instanceof VcsHistoryProviderEx vcsHistoryProviderEx) {
                        vcsHistoryProviderEx.reportAppendableHistory(filePath, startRevisionNumber, cachedPartner);
                    }
                    else {
                        myDelegate.reportAppendableHistory(filePath, cachedPartner);
                    }
                }
                catch (VcsException e) {
                    cachedPartner.reportException(e);
                }
                finally {
                    cachedPartner.finished();
                    Application.get().invokeLater(() -> handler.completed(actionKey), ModalityState.nonModal());
                }
            }
        });
    }

    private static class HistoryPartnerProxy implements VcsAppendableHistorySessionPartner {
        private final VcsAppendableHistorySessionPartner myPartner;
        private final Consumer<VcsAbstractHistorySession> myFinish;
        private VcsAbstractHistorySession myCopy;

        private HistoryPartnerProxy(VcsAppendableHistorySessionPartner partner, Consumer<VcsAbstractHistorySession> finish) {
            myPartner = partner;
            myFinish = finish;
        }

        @Override
        @RequiredUIAccess
        public void reportCreatedEmptySession(VcsAbstractHistorySession session) {
            myCopy = (VcsAbstractHistorySession) session.copy();
            myPartner.reportCreatedEmptySession(session);
        }

        @Override
        public void acceptRevision(VcsFileRevision revision) {
            myCopy.appendRevision(revision);
            myPartner.acceptRevision(revision);
        }

        @Override
        public void reportException(VcsException exception) {
            myPartner.reportException(exception);
        }

        @Override
        public void finished() {
            myPartner.finished();
            myFinish.accept(myCopy);
        }

        @Override
        public void beforeRefresh() {
            myPartner.beforeRefresh();
        }

        @Override
        public void forceRefresh() {
            myPartner.forceRefresh();
        }
    }

    private interface HistoryComputerFactory {
        ThrowingSupplier<VcsHistorySession, VcsException> create(FilePath filePath, Consumer<VcsHistorySession> consumer, VcsKey vcsKey);
    }

    private class SimpleHistoryComputer implements ThrowingSupplier<VcsHistorySession, VcsException> {
        private final FilePath myFilePath;
        private final Consumer<VcsHistorySession> myConsumer;

        private SimpleHistoryComputer(FilePath filePath, Consumer<VcsHistorySession> consumer) {
            myFilePath = filePath;
            myConsumer = consumer;
        }

        @Override
        public VcsHistorySession getWithException() throws VcsException {
            VcsHistorySession session = createSessionWithLimitCheck(myFilePath);
            if (myConsumer != null) {
                myConsumer.accept(session);
            }
            return session;
        }
    }

    private VcsAbstractHistorySession createSessionWithLimitCheck(FilePath filePath) throws VcsException {
        final LimitHistoryCheck check = new LimitHistoryCheck(myProject, filePath.getPath());
        VcsAppendableHistoryPartnerAdapter partner = new VcsAppendableHistoryPartnerAdapter() {
            @Override
            public void acceptRevision(VcsFileRevision revision) {
                check.checkNumber();
                super.acceptRevision(revision);
            }
        };
        try {
            myDelegate.reportAppendableHistory(filePath, partner);
        }
        catch (ProcessCanceledException e) {
            if (!check.isOver()) {
                throw e;
            }
        }
        return partner.getSession();
    }

    private class CachingHistoryComputer implements ThrowingSupplier<VcsHistorySession, VcsException> {
        private final FilePath myFilePath;
        private final Consumer<VcsHistorySession> myConsumer;
        private final VcsKey myVcsKey;

        private CachingHistoryComputer(FilePath filePath, Consumer<VcsHistorySession> consumer, VcsKey vcsKey) {
            myFilePath = filePath;
            myConsumer = consumer;
            myVcsKey = vcsKey;
        }

        @Override
        public VcsHistorySession getWithException() throws VcsException {
            VcsAbstractHistorySession session;
            // we check for the last revision, since requests to this exact method at the moment only request history once, and no refresh is possible later
            session = getSessionFromCacheWithLastRevisionCheck(myFilePath, myVcsKey);
            if (session == null) {
                session = createSessionWithLimitCheck(myFilePath);
                VcsCacheableHistorySessionFactory<Serializable, VcsAbstractHistorySession> delegate =
                    (VcsCacheableHistorySessionFactory<Serializable, VcsAbstractHistorySession>) myDelegate;
                FilePath correctedPath = delegate.getUsedFilePath(session);
                myVcsHistoryCache.put(myFilePath, correctedPath, myVcsKey, (VcsAbstractHistorySession) session.copy(), delegate, true);
            }
            if (myConsumer != null) {
                myConsumer.accept(session);
            }
            return session;
        }
    }

    private @Nullable VcsAbstractHistorySession getSessionFromCacheWithLastRevisionCheck(FilePath filePath, VcsKey vcsKey) {
        ProgressIndicator pi = ProgressManager.getInstance().getProgressIndicator();
        if (pi != null) {
            pi.setText2("Checking last revision");
        }
        VcsAbstractHistorySession cached = getFullHistoryFromCache(vcsKey, filePath);
        if (cached == null) {
            return null;
        }
        FilePath correctedFilePath =
            ((VcsCacheableHistorySessionFactory<Serializable, VcsAbstractHistorySession>) myDelegate).getUsedFilePath(cached);

        if (VcsType.distributed.equals(myType)) {
            FilePath path = correctedFilePath != null ? correctedFilePath : filePath;
            VirtualFile virtualFile = path.getVirtualFile();
            if (virtualFile == null) {
                virtualFile = LocalFileSystem.getInstance().refreshAndFindFileByPath(path.getPath());
            }
            if (virtualFile != null) {
                VcsRevisionNumber currentRevision = myDiffProvider.getCurrentRevision(virtualFile);
                List<VcsFileRevision> revisionList = cached.getRevisionList();
                if (!revisionList.isEmpty() && revisionList.get(0).getRevisionNumber().equals(currentRevision)) {
                    return cached;
                }
            }
        }
        else {
            ItemLatestState lastRevision = myDiffProvider.getLastRevision(correctedFilePath != null ? correctedFilePath : filePath);
            if (lastRevision != null && !lastRevision.isDefaultHead() && lastRevision.isItemExists()) {
                List<VcsFileRevision> revisionList = cached.getRevisionList();
                if (!revisionList.isEmpty() && revisionList.get(0).getRevisionNumber().equals(lastRevision.getNumber())) {
                    return cached;
                }
            }
        }
        return null;
    }
}
