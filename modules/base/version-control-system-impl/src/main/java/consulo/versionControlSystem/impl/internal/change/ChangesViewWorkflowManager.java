// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.versionControlSystem.impl.internal.change;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.project.Project;
import consulo.versionControlSystem.change.ChangesViewManager;
import consulo.versionControlSystem.commit.EditedCommitPresentation;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
public class ChangesViewWorkflowManager {
    private final Project myProject;

    private volatile @Nullable EditedCommitPresentation myEditedCommit;

    @Inject
    public ChangesViewWorkflowManager(Project project) {
        myProject = project;
    }

    public static ChangesViewWorkflowManager getInstance(Project project) {
        return project.getInstance(ChangesViewWorkflowManager.class);
    }

    public @Nullable EditedCommitPresentation getEditedCommit() {
        return myEditedCommit;
    }

    public void setEditedCommit(@Nullable EditedCommitPresentation editedCommit) {
        if (myEditedCommit == editedCommit) {
            return;
        }
        myEditedCommit = editedCommit;
        ChangesViewManager.getInstance(myProject).scheduleRefresh();
    }
}
