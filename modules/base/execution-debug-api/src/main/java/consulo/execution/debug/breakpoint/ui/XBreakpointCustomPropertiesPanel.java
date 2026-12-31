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
package consulo.execution.debug.breakpoint.ui;

import consulo.disposer.Disposable;
import consulo.execution.debug.breakpoint.XBreakpoint;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * @author nik
 */
public abstract class XBreakpointCustomPropertiesPanel<B extends XBreakpoint<?>> implements Disposable {

  @RequiredUIAccess
  public abstract Component getUIComponent();

  @RequiredUIAccess
  public abstract void saveTo(B breakpoint);

  @RequiredUIAccess
  public abstract void loadFrom(B breakpoint);

  @Override
  public void dispose() {
  }

  public boolean isVisibleOnPopup(B breakpoint) {
    return true;
  }
}
