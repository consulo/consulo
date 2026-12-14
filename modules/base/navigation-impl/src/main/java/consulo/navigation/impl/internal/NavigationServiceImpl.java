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
package consulo.navigation.impl.internal;

import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CancellationException;
import java.util.Objects;
import jakarta.inject.Inject;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.util.concurrent.coroutine.CoroutineContextOwner;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.Continuation;
import consulo.ui.UIAccess;
import consulo.navigation.internal.NavigationProgressService;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRequest;
import consulo.navigation.Navigatable;
import consulo.logging.Logger;
import consulo.application.localize.ApplicationLocalize;
import consulo.application.Application;
import consulo.annotation.component.ServiceImpl;
import consulo.localize.LocalizeValue;
import consulo.navigation.NavigationService;
import consulo.navigation.TargetPresentationBuilder;
import jakarta.inject.Singleton;

/**
 * @author VISTALL
 * @since 2026-08-27
 */
@Singleton
@ServiceImpl
public class NavigationServiceImpl implements NavigationService {
    private static final Logger LOG = Logger.getInstance(NavigationServiceImpl.class);

    private final Application myApplication;
    private final NavigationProgressService myProgressService;

    @Inject
    public NavigationServiceImpl(Application application, NavigationProgressService progressService) {
        myApplication = application;
        myProgressService = progressService;
    }

    @Override
    public TargetPresentationBuilder presentationBuilder(LocalizeValue presentableText) {
        return TargetPresentationImpl.create(presentableText);
    }

    @Override
    public CompletableFuture<NavigationResult> run(Coroutine<NavigationRequest, NavigationResult> navigation, NavigationRequest request) {
        CoroutineScope scope = newScope(request);
        Continuation<NavigationResult> continuation = navigation.runAsync(scope, request);
        CompletableFuture<NavigationResult> future = continuation.toFuture();
        // a scope does not stop a coroutine which is running: the coroutine itself is cancelled
        myProgressService.showIfSlow(
            request.project(),
            request.component(),
            Objects.requireNonNull(scope.getCopyableUserData(UIAccess.KEY)),
            ApplicationLocalize.progressTitleOpening(),
            future,
            continuation::cancel
        );
        future.whenComplete((done, error) -> {
            if (error != null && !isCancellation(error)) {
                LOG.error("Navigation failed", error);
            }
        });
        return future;
    }

    @Override
    public NavigationResult navigateBlocking(Navigatable target, NavigationRequest request) {
        if (UIAccess.isUIThread()) {
            throw new IllegalStateException("A navigation must not be waited for on the UI thread");
        }
        return target.navigateAsync().runBlocking(newScope(request), request).getResult();
    }

    /**
     * The coroutines of a project run in its UI: the project keeps it in its coroutine context. A navigation asked without
     * a project can only take the UI of the calling thread - there is no other UI which is known to be the right one.
     */
    private CoroutineScope newScope(NavigationRequest request) {
        if (request.project() instanceof CoroutineContextOwner owner) {
            CoroutineScope scope = CoroutineScope.of(owner.coroutineContext());
            if (scope.getCopyableUserData(UIAccess.KEY) != null) {
                return scope;
            }
        }

        if (!UIAccess.isUIThread()) {
            throw new IllegalStateException("A navigation without a project must be started on the UI thread");
        }
        CoroutineScope scope = CoroutineScope.of(myApplication.coroutineContext());
        scope.putCopyableUserData(UIAccess.KEY, UIAccess.current());
        return scope;
    }

    private static boolean isCancellation(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        return cause instanceof CancellationException;
    }
}
