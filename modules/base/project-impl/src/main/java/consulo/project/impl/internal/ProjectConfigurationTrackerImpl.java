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
package consulo.project.impl.internal;

import consulo.annotation.component.ServiceImpl;
import consulo.disposer.Disposable;
import consulo.project.DumbService;
import consulo.project.internal.ProjectConfigurationTracker;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * @author VISTALL
 * @since 2026-12-08
 */
@Singleton
@ServiceImpl
public class ProjectConfigurationTrackerImpl implements ProjectConfigurationTracker, Disposable {
    private final Provider<DumbService> myDumbService;
    private final Set<CompletableFuture<?>> myActivities = ConcurrentHashMap.newKeySet();
    private final Set<CompletableFuture<?>> myWaiting = ConcurrentHashMap.newKeySet();

    private volatile boolean myDisposed;

    @Inject
    public ProjectConfigurationTrackerImpl(Provider<DumbService> dumbService) {
        myDumbService = dumbService;
    }

    @Override
    public void track(CompletableFuture<?> activity) {
        myActivities.add(activity);
        activity.whenComplete((value, error) -> myActivities.remove(activity));
    }

    @Override
    public CompletableFuture<?> whenConfigured() {
        CompletableFuture<Boolean> configured = new CompletableFuture<>();
        myWaiting.add(configured);
        configured.whenComplete((value, error) -> myWaiting.remove(configured));
        await(configured);
        return configured;
    }

    private void await(CompletableFuture<Boolean> configured) {
        if (myDisposed) {
            configured.cancel(false);
            return;
        }

        CompletableFuture<?>[] activities = myActivities.toArray(CompletableFuture[]::new);
        if (activities.length > 0) {
            CompletableFuture.allOf(activities).whenComplete((value, error) -> {
                // the completed ones may not have been removed yet, their own callback could run after this one
                for (CompletableFuture<?> activity : activities) {
                    myActivities.remove(activity);
                }
                await(configured);
            });
            return;
        }

        myDumbService.get().whenIdle().whenComplete((value, error) -> {
            if (error != null) {
                configured.completeExceptionally(error);
            }
            else if (myActivities.isEmpty()) {
                configured.complete(Boolean.TRUE);
            }
            else {
                // an activity began while the indexes were being built
                await(configured);
            }
        });
    }

    @Override
    public void dispose() {
        myDisposed = true;
        for (CompletableFuture<?> configured : myWaiting) {
            configured.cancel(false);
        }
    }
}
