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
package consulo.project.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.project.DumbService;

import java.util.concurrent.CompletableFuture;

/**
 * Knows whether the project is still being set up: its startup activities, the import of its build, and the indexing
 * which follows. Until then the project may have no modules or SDK, and what is searched in it finds nothing without
 * failing.
 *
 * @author VISTALL
 * @since 2026-12-08
 */
@ServiceAPI(ComponentScope.PROJECT)
public interface ProjectConfigurationTracker {
    /**
     * Counts the project as being set up until the activity completes, with a result or an error. An activity started by
     * a tracked one must be tracked before that one completes.
     */
    void track(CompletableFuture<?> activity);

    /**
     * @return completes at the next moment no tracked activity is running and the project has no dumb mode activity
     * ({@link DumbService#whenIdle()}); already completed when that is the case now, and cancelled when the project is
     * disposed
     */
    CompletableFuture<?> whenConfigured();
}
