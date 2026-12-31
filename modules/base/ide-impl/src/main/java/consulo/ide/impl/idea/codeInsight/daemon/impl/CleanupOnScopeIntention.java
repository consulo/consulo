/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.ide.impl.idea.codeInsight.daemon.impl;

import consulo.ide.impl.idea.codeInspection.actions.CleanupIntention;
import consulo.ide.impl.idea.codeInspection.actions.InspectionScopeChooser;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;

import java.util.function.Consumer;

/**
 * @author anna
 * @since 2014-05-13
 */
public class CleanupOnScopeIntention extends CleanupIntention {
  public static final CleanupOnScopeIntention INSTANCE = new CleanupOnScopeIntention();

  private CleanupOnScopeIntention() {}

  @Override
  @RequiredUIAccess
  protected void chooseScope(Project project, PsiFile file, @RequiredUIAccess Consumer<AnalysisScope> consumer) {
    InspectionScopeChooser.chooseScope(project, file, consumer);
  }
}
