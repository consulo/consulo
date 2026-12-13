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
package consulo.execution.debug.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionParentRef;
import consulo.annotation.component.ActionRef;
import consulo.annotation.component.ActionRefAnchor;
import consulo.application.dumb.DumbAware;
import consulo.ui.ex.action.AnSeparator;
import consulo.ui.ex.action.DefaultActionGroup;

/**
 * Mute breakpoints and the step buttons on the touch bar of the debug tool window, after Stop; with Alt held the
 * {@code TouchBarDebug_alt} layout. Port of {@code XDebugger.Touchbar.Debug} from
 * intellij.platform.debugger.impl.ui.actions.xml.
 *
 * @author VISTALL
 * @since 2026-12-13
 */
@ActionImpl(
    id = "XDebugger.Touchbar.Debug",
    children = {
        @ActionRef(type = AnSeparator.class), // TODO type.small text
        @ActionRef(type = MuteBreakpointAction.class),
        @ActionRef(type = AnSeparator.class), // TODO type.flexible text
        @ActionRef(type = TouchBarDebugStepButtonsGroup.class),
        @ActionRef(type = AnSeparator.class), // TODO type.small text
        @ActionRef(type = TouchBarDebugAltGroup.class)
    },
    parents = @ActionParentRef(
        value = @ActionRef(id = "TouchBarDebug"),
        anchor = ActionRefAnchor.AFTER,
        relatedToAction = @ActionRef(id = "Stop")
    )
)
public class XDebuggerTouchbarDebugGroup extends DefaultActionGroup implements DumbAware {
}
