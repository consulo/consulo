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

import consulo.annotation.component.ServiceImpl;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.application.progress.ProgressBuilder;
import consulo.application.progress.ProgressBuilderFactory;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressIndicatorListener;
import consulo.component.ComponentManager;
import consulo.localize.LocalizeValue;
import consulo.navigation.internal.NavigationProgressService;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.util.concurrent.coroutine.step.CompletableFutureStep;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * @author VISTALL
 * @since 2026-12-14
 */
@Singleton
@ServiceImpl
public class NavigationProgressServiceImpl implements NavigationProgressService {
    private static final long DELAY_MS = 300;

    private final ProgressBuilderFactory myProgressBuilderFactory;
    private final ApplicationConcurrency myApplicationConcurrency;

    @Inject
    public NavigationProgressServiceImpl(ProgressBuilderFactory progressBuilderFactory, ApplicationConcurrency applicationConcurrency) {
        myProgressBuilderFactory = progressBuilderFactory;
        myApplicationConcurrency = applicationConcurrency;
    }

    @Override
    public void showIfSlow(
        @Nullable ComponentManager project,
        @Nullable Component component,
        UIAccess uiAccess,
        LocalizeValue title,
        CompletableFuture<?> work,
        Runnable cancel
    ) {
        if (work.isDone()) {
            return;
        }
        myApplicationConcurrency.getScheduledExecutorService()
            .schedule(() -> show(project, component, uiAccess, title, work, cancel), DELAY_MS, TimeUnit.MILLISECONDS);
    }

    private void show(
        @Nullable ComponentManager project,
        @Nullable Component component,
        UIAccess uiAccess,
        LocalizeValue title,
        CompletableFuture<?> work,
        Runnable cancel
    ) {
        if (work.isDone() || project != null && project.isDisposed()) {
            return;
        }

        // done when the work is done, or when the progress is cancelled: the progress does not outlive either
        CompletableFuture<Boolean> shown = new CompletableFuture<>();
        work.whenComplete((result, error) -> shown.complete(Boolean.TRUE));

        ProgressBuilder builder = myProgressBuilderFactory.newProgressBuilder(project, title).cancelable();
        if (component != null) {
            builder.parent(component);
        }
        builder.execute(uiAccess, () -> Coroutine
            .first(CodeExecution.<Object, Boolean>supply(continuation -> {
                ProgressIndicator indicator = continuation.getConfiguration(ProgressIndicator.KEY);
                if (indicator != null) {
                    indicator.addListener(new ProgressIndicatorListener() {
                        @Override
                        public void canceled() {
                            if (!work.isDone()) {
                                cancel.run();
                            }
                            shown.complete(Boolean.FALSE);
                        }
                    });
                }
                return Boolean.TRUE;
            }))
            .then(CompletableFutureStep.<Boolean, Boolean>await(ignored -> shown)));
    }
}
