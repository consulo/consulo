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
package consulo.versionControlSystem.impl.internal.history;

import consulo.annotation.access.RequiredReadAction;
import consulo.localize.LocalizeValue;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.ui.image.Image;
import consulo.util.concurrent.coroutine.Coroutine;

/**
 * Action on the selected revisions, everything about them comes from the data context.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
abstract class FileHistoryAction extends DumbAwareAction implements AnActionWithAsyncUpdate {
    protected FileHistoryAction(LocalizeValue text, LocalizeValue description, Image icon) {
        super(text, description, icon);
    }

    @RequiredReadAction
    protected abstract boolean isEnabled(AnActionEvent e);

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent e) {
        return ActionSafeReadLock.run(e, presentation -> {
        }, presentation -> presentation.setEnabled(isEnabled(e))).toCoroutine();
    }
}
