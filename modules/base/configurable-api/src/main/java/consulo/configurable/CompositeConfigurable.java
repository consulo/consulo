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
package consulo.configurable;

import consulo.disposer.Disposable;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.TabbedLayout;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Several pages shown as one, each on a tab of its own.
 */
public abstract class CompositeConfigurable<T extends Configurable> implements Configurable, Configurable.NoScroll {
  private @Nullable List<T> myConfigurables = null;

  @RequiredUIAccess
  @Override
  public Component createUIComponent(Disposable uiDisposable) {
    TabbedLayout layout = TabbedLayout.create();
    for (T configurable : getConfigurables()) {
      Component component = configurable.createUIComponent(uiDisposable);
      if (component != null) {
        layout.addTab(configurable.getDisplayName(), component);
      }
    }
    return layout;
  }

  @RequiredUIAccess
  @Override
  public void reset() {
    for (T configurable : getConfigurables()) {
      configurable.reset();
    }
  }

  @RequiredUIAccess
  @Override
  public void apply() throws ConfigurationException {
    for (T configurable : getConfigurables()) {
      configurable.apply();
    }
  }

  @RequiredUIAccess
  @Override
  public boolean isModified() {
    for (T configurable : getConfigurables()) {
      if (configurable.isModified()) {
        return true;
      }
    }
    return false;
  }

  @RequiredUIAccess
  @Override
  public void disposeUIResources() {
    if (myConfigurables != null) {
      for (T myConfigurable : myConfigurables) {
        myConfigurable.disposeUIResources();
      }
      myConfigurables = null;
    }
  }

  protected abstract List<T> createConfigurables();

  public List<T> getConfigurables() {
    if (myConfigurables == null) {
      myConfigurables = createConfigurables();
    }
    return myConfigurables;
  }
}
