// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.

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
package consulo.versionControlSystem.impl.internal.commit;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.codeEditor.Editor;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.impl.internal.ChangelistsLocalLineStatusTracker;
import consulo.versionControlSystem.lineStatus.LocalRange;
import jakarta.inject.Singleton;

import java.util.HashMap;
import java.util.Map;

@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
public class CommitChunkService {
    private final Map<ChangelistsLocalLineStatusTracker, CommitChunkComponent> myComponents = new HashMap<>();

    public static CommitChunkService getInstance(Project project) {
        return project.getInstance(CommitChunkService.class);
    }

    @RequiredUIAccess
    public CommitChunkComponent getComponent(ChangelistsLocalLineStatusTracker tracker,
                                             LocalRange range,
                                             Editor editor,
                                             Disposable popupDisposable) {
        CommitChunkComponent component = myComponents.get(tracker);
        if (component == null) {
            component = createComponentForTracker(tracker);
            myComponents.put(tracker, component);
        }
        component.setRange(range);
        component.setPopup(editor, popupDisposable);
        return component;
    }

    @RequiredUIAccess
    private CommitChunkComponent createComponentForTracker(ChangelistsLocalLineStatusTracker tracker) {
        CommitChunkComponent component = new CommitChunkComponent(tracker);
        Disposer.register(tracker.getDisposable(), () -> myComponents.remove(tracker));
        return component;
    }
}
