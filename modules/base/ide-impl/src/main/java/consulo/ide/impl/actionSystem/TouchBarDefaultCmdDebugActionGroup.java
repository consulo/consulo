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
package consulo.ide.impl.actionSystem;

import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionParentRef;
import consulo.annotation.component.ActionRef;
import consulo.annotation.component.ActionRefAnchor;
import consulo.application.dumb.DumbAware;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.ex.action.IdeActions;

/**
 * Breakpoint toggle on the default touch bar while Cmd is held.
 * Port of {@code TouchBarDefault_cmd.Debug} from intellij.platform.execution.impl.actions.xml, with the
 * {@code ToggleLineBreakpoint} reference that intellij.platform.debugger.impl.ui.actions.xml adds to it.
 *
 * @author VISTALL
 * @since 2026-12-13
 */
@ActionImpl(
    id = "TouchBarDefault_cmd.Debug",
    children = @ActionRef(id = IdeActions.ACTION_TOGGLE_LINE_BREAKPOINT),
    parents = @ActionParentRef(value = @ActionRef(id = "TouchBarDefault_cmd"), anchor = ActionRefAnchor.LAST)
)
public class TouchBarDefaultCmdDebugActionGroup extends DefaultActionGroup implements DumbAware {
}
