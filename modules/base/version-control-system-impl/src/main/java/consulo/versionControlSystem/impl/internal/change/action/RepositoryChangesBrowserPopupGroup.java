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
package consulo.versionControlSystem.impl.internal.change.action;

import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionRef;
import consulo.application.dumb.DumbAware;
import consulo.ui.ex.action.AnSeparator;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.ex.action.IdeActions;

/**
 * The context menu over the changes of a committed revision.
 *
 * @author VISTALL
 * @since 2026-12-11
 */
@ActionImpl(
    id = "Vcs.RepositoryChangesBrowserMenu",
    children = {
        @ActionRef(id = "ChangesView.Diff"),
        @ActionRef(id = IdeActions.ACTION_EDIT_SOURCE),
        @ActionRef(type = OpenRepositoryVersionAction.class),
        @ActionRef(type = AnSeparator.class),
        @ActionRef(type = RevertSelectedChangesAction.class),
        @ActionRef(type = CreatePatchFromChangesAction.class),
        @ActionRef(type = AnSeparator.class),
        @ActionRef(type = RepositoryChangesBrowserToolbarGroup.class)
    }
)
public class RepositoryChangesBrowserPopupGroup extends DefaultActionGroup implements DumbAware {
    public RepositoryChangesBrowserPopupGroup() {
        super();
    }
}
