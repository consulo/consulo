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
package consulo.ide.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.language.psi.PsiDirectory;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * @author VISTALL
 * @since 10-Jul-22
 */
@ServiceAPI(ComponentScope.APPLICATION)
public interface DirectoryChooserFactory {
  DirectoryChooserDialog create(Project project);

  /**
   * Asks the user for one of the directories.
   *
   * @param postfixes the relative path still to be created under a directory, if any
   * @return the chosen directory, or {@code null} when the user cancelled
   */
  @RequiredUIAccess
  CompletableFuture<@Nullable PsiDirectory> chooseAsync(
    Project project,
    LocalizeValue title,
    PsiDirectory[] directories,
    @Nullable PsiDirectory defaultSelection,
    Map<PsiDirectory, String> postfixes
  );
}
