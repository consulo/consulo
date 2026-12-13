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
import consulo.annotation.component.ActionRef;
import consulo.application.dumb.DumbAware;
import consulo.ui.ex.action.AnSeparator;
import consulo.ui.ex.action.DefaultActionGroup;

/**
 * Debug tool window touch bar while Alt is held.
 * Port of {@code TouchBarDebug_alt} from intellij.platform.debugger.impl.ui.actions.xml.
 *
 * @author VISTALL
 * @since 2026-12-13
 */
@ActionImpl(
    id = "TouchBarDebug_alt",
    children = {
        @ActionRef(type = ViewBreakpointsAction.class),
        @ActionRef(type = AnSeparator.class), // TODO type.flexible text
        @ActionRef(type = TouchBarDebugForceStepButtonsGroup.class),
        @ActionRef(type = AnSeparator.class) // TODO type.small text
    }
)
public class TouchBarDebugAltGroup extends DefaultActionGroup implements DumbAware {
}
