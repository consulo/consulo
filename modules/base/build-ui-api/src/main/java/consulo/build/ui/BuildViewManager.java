/*
 * Copyright 2013-2022 consulo.io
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
package consulo.build.ui;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.build.ui.progress.BuildProgress;
import consulo.build.ui.progress.BuildProgressDescriptor;
import consulo.build.ui.progress.BuildProgressListener;
import consulo.disposer.Disposable;
import consulo.execution.ui.console.ConsoleView;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * @author VISTALL
 * @since 01-Aug-22
 */
@ServiceAPI(ComponentScope.PROJECT)
public interface BuildViewManager extends ViewManager, BuildProgressListener, BuildProgressObservable, Disposable {
  static BuildViewManager getInstance(Project project) {
    return project.getInstance(BuildViewManager.class);
  }

  BuildProgress<BuildProgressDescriptor> createBuildProgress();

  /**
   * Creates the view of one build to be shown outside the Build tool window, as the console of a run configuration.
   *
   * @param console the console the process of the build prints to
   */
  @RequiredUIAccess
  BuildView createBuildView(ConsoleView console, BuildDescriptor buildDescriptor);
}
