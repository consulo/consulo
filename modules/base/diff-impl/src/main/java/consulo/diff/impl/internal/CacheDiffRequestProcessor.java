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
package consulo.diff.impl.internal;

import consulo.application.progress.ProgressIndicator;
import consulo.component.ProcessCanceledException;
import consulo.diff.DiffUserDataKeys;
import consulo.diff.chain.DiffRequestProducer;
import consulo.diff.chain.DiffRequestProducerException;
import consulo.diff.impl.internal.util.DiffTaskQueue;
import consulo.diff.impl.internal.util.SoftHardCacheMap;
import consulo.diff.internal.DiffUserDataKeysEx.ScrollToPolicy;
import consulo.diff.request.*;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.util.dataholder.UserDataHolder;
import org.jspecify.annotations.Nullable;

import java.util.Collections;

public abstract class CacheDiffRequestProcessor<T> extends DiffRequestProcessor {
    private static final Logger LOG = Logger.getInstance(CacheDiffRequestProcessor.class);

    private static final int REQUEST_POSTPONE_MILLIS = 300;

    private final SoftHardCacheMap<T, DiffRequest> myRequestCache = new SoftHardCacheMap<>(5, 5);

    private final DiffTaskQueue myQueue = new DiffTaskQueue();

    @RequiredUIAccess
    public CacheDiffRequestProcessor(@Nullable Project project) {
        super(project);
    }

    @RequiredUIAccess
    public CacheDiffRequestProcessor(@Nullable Project project, String place) {
        super(project, place);
    }

    @RequiredUIAccess
    public CacheDiffRequestProcessor(@Nullable Project project, UserDataHolder context) {
        super(project, context);
    }

    //
    // Abstract
    //

    protected abstract @Nullable String getRequestName(T provider);

    protected abstract T getCurrentRequestProvider();

    protected abstract DiffRequest loadRequest(T provider, ProgressIndicator indicator)
        throws ProcessCanceledException, DiffRequestProducerException;

    //
    // Update
    //

    @Override
    @RequiredUIAccess
    protected void reloadRequest() {
        updateRequest(true, false, null);
    }

    @Override
    @RequiredUIAccess
    public void updateRequest(boolean force, @Nullable ScrollToPolicy scrollToChangePolicy) {
        updateRequest(force, true, scrollToChangePolicy);
    }

    @RequiredUIAccess
    public void updateRequest(boolean force, boolean useCache, @Nullable ScrollToPolicy scrollToChangePolicy) {
        UIAccess.assertIsUIThread();
        if (isDisposed()) {
            return;
        }

        T requestProvider = getCurrentRequestProvider();
        if (requestProvider == null) {
            applyRequest(NoDiffRequest.INSTANCE, force, scrollToChangePolicy);
            return;
        }

        DiffRequest cachedRequest = useCache ? loadRequestFast(requestProvider) : null;
        if (cachedRequest != null) {
            applyRequest(cachedRequest, force, scrollToChangePolicy);
            return;
        }

        myQueue.executeAndTryWait(
            indicator -> {
                DiffRequest request = doLoadRequest(requestProvider, indicator);
                return () -> {
                    myRequestCache.put(requestProvider, request);
                    applyRequest(request, force, scrollToChangePolicy);
                };
            },
            () -> applyRequest(new LoadingDiffRequest(getRequestName(requestProvider)), force, scrollToChangePolicy),
            REQUEST_POSTPONE_MILLIS
        );
    }

    protected @Nullable DiffRequest loadRequestFast(T provider) {
        return myRequestCache.get(provider);
    }

    protected void dropCaches() {
        myRequestCache.clear();
    }

    private DiffRequest doLoadRequest(T provider, ProgressIndicator indicator) {
        String name = getRequestName(provider);
        try {
            return loadRequest(provider, indicator);
        }
        catch (ProcessCanceledException e) {
            OperationCanceledDiffRequest request = new OperationCanceledDiffRequest(name);
            request.putUserData(DiffUserDataKeys.CONTEXT_ACTIONS, Collections.<AnAction>singletonList(new ReloadRequestAction(provider)));
            return request;
        }
        catch (DiffRequestProducerException e) {
            return new ErrorDiffRequest(name, e);
        }
        catch (Exception e) {
            LOG.warn(e);
            return new ErrorDiffRequest(name, e);
        }
    }

    @Override
    @RequiredUIAccess
    protected void onDispose() {
        super.onDispose();
        myQueue.abort();
        myRequestCache.clear();
    }

    //
    // Actions
    //

    protected class ReloadRequestAction extends DumbAwareAction {
        private final T myProducer;

        public ReloadRequestAction(T provider) {
            super(LocalizeValue.localizeTODO("Reload"), LocalizeValue.empty(), PlatformIconGroup.actionsRefresh());
            myProducer = provider;
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            myRequestCache.remove(myProducer);
            updateRequest(true);
        }
    }

    public abstract static class Simple extends CacheDiffRequestProcessor<DiffRequestProducer> {
        @RequiredUIAccess
        protected Simple(@Nullable Project project) {
            super(project);
        }

        @RequiredUIAccess
        protected Simple(@Nullable Project project, String place) {
            super(project, place);
        }

        @RequiredUIAccess
        protected Simple(@Nullable Project project, UserDataHolder context) {
            super(project, context);
        }

        @Override
        protected @Nullable String getRequestName(DiffRequestProducer provider) {
            return provider.getName();
        }

        @Override
        protected DiffRequest loadRequest(DiffRequestProducer provider, ProgressIndicator indicator)
            throws ProcessCanceledException, DiffRequestProducerException {
            return provider.process(getContext(), indicator);
        }
    }
}
