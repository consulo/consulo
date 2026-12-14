/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.execution.debug.impl.internal.breakpoint.ui;

import consulo.navigation.NavigateOptions;
import consulo.navigation.Navigatable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.util.popup.DetailView;
import consulo.execution.debug.localize.XDebuggerLocalize;
import consulo.project.Project;
import consulo.ui.ex.ColoredTextContainer;
import consulo.ui.image.Image;

public class BreakpointNoneItem extends BreakpointItem {
  @Override
  public void saveState() {
  }

  @Override
  public Object getBreakpoint() {
    return null;
  }

  @Override
  public boolean isEnabled() {
    return false;
  }

  @Override
  public void setEnabled(boolean state) {
  }

  @Override
  public boolean isDefaultBreakpoint() {
    return true;
  }

  @Override
  public void setupGenericRenderer(ColoredTextContainer renderer, boolean plainView) {
    renderer.clear();
    renderer.append(getDisplayText());
  }

  @Override
  public Image getIcon() {
    return null;
  }

  @Override
  public String getDisplayText() {
    return XDebuggerLocalize.xbreakpointMasterBreakpointNone().get();
  }

  @Override
  public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
    return Navigatable.noNavigation();
  }

  @Override
  @RequiredReadAction
  public NavigateOptions calcNavigateOptions() {
    return NavigateOptions.NONE;
  }

  @Override
  public String speedSearchText() {
    return null;
  }

  @Override
  public String footerText() {
    return "";
  }

  @Override
  protected void doUpdateDetailView(DetailView panel, boolean editorOnly) {
  }

  @Override
  public boolean allowedToRemove() {
    return false;
  }

  @Override
  public void removed(Project project) {
  }

  @Override
  public int compareTo(BreakpointItem breakpointItem) {
    return 1;
  }
}
