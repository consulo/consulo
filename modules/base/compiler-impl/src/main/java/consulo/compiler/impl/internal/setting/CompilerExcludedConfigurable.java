/*
 * Copyright 2013-2016 consulo.io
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
package consulo.compiler.impl.internal.setting;

import consulo.annotation.component.ExtensionImpl;
import consulo.compiler.CompilerManager;
import consulo.compiler.localize.CompilerLocalize;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.ProjectConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;

/**
 * @author VISTALL
 * @since 17:53/11.07.13
 */
@ExtensionImpl
public class CompilerExcludedConfigurable implements ProjectConfigurable, Configurable.NoScroll {
  private ExcludedEntriesConfigurable myConfigurable;

  @Inject
  public CompilerExcludedConfigurable(Project project) {
    CompilerManager compilerManager = CompilerManager.getInstance(project);

    myConfigurable = new ExcludedEntriesConfigurable(project, new FileChooserDescriptor(true, true, false, false, false, true),
                                                     compilerManager.getExcludedEntriesConfiguration());
  }

  @RequiredUIAccess
  @Override
  public @Nullable Component createUIComponent(Disposable parentDisposable) {
    return myConfigurable.createUIComponent(parentDisposable);
  }

  @Override
  public boolean isModified() {
    return myConfigurable.isModified();
  }

  @Override
  public void apply() throws ConfigurationException {
    myConfigurable.apply();
  }

  @Override
  public void reset() {
    myConfigurable.reset();
  }

  @Override
  public void disposeUIResources() {
    myConfigurable.disposeUIResources();
  }

  
  @Override
  public LocalizeValue getDisplayName() {
    return CompilerLocalize.actionsExcludeFromCompileText();
  }

  
  @Override
  public String getId() {
    return "project.propCompiler.excluded";
  }

  @Override
  public @Nullable String getParentId() {
    return StandardConfigurableIds.COMPILER_GROUP;
  }
}
