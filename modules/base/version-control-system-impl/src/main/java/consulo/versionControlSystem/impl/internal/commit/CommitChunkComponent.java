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

import consulo.codeEditor.Editor;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.impl.internal.ChangelistsLocalLineStatusTracker;
import consulo.versionControlSystem.lineStatus.LocalRange;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

public class CommitChunkComponent {
    private @Nullable LocalRange myRange;

    private final CommitChunkWorkFlowHandler myWorkflowHandler;

    @RequiredUIAccess
    public CommitChunkComponent(ChangelistsLocalLineStatusTracker tracker) {
        myWorkflowHandler = CommitChunkWorkFlowHandler.create(tracker, () -> Objects.requireNonNull(myRange));
        Disposer.register(tracker.getDisposable(), myWorkflowHandler);
    }

    public void setRange(LocalRange range) {
        myRange = range;
    }

    public Component getCommitInput() {
        return myWorkflowHandler.getUi().getComponent();
    }

    @RequiredUIAccess
    public void setPopup(Editor editor, Disposable disposable) {
        myWorkflowHandler.setPopup(editor, disposable);
    }
}
