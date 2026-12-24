/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.ide.impl.idea.openapi.keymap.impl;

import consulo.dataContext.DataContext;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;

import java.awt.*;
import java.awt.event.InputEvent;

public interface ActionProcessor {
  /**
   * @param component the component the input was sent to. AWT retargets a dispatched key event to the current focus owner, which may be
   *                  missing - once the event is dispatched, its own component must not be used
   */
  AnActionEvent createEvent(InputEvent inputEvent,
                            Component component,
                            DataContext context,
                            String place,
                            Presentation presentation,
                            ActionManager manager);

  void onUpdatePassed(InputEvent inputEvent, AnAction action, AnActionEvent actionEvent);

  void performAction(InputEvent e, AnAction action, AnActionEvent actionEvent);

}