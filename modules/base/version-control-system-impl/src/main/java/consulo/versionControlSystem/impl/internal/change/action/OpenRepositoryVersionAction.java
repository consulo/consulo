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
package consulo.versionControlSystem.impl.internal.change.action;

import consulo.navigation.NavigationRunner;
import consulo.annotation.component.ActionImpl;
import consulo.language.editor.PlatformDataKeys;
import consulo.navigation.Navigatable;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.LegacyDumbAwareAction;
import consulo.versionControlSystem.VcsDataKeys;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.ContentRevision;
import consulo.versionControlSystem.internal.CommittedChangesBrowserUseCase;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.virtualFileSystem.ContentRevisionVirtualFile;
import consulo.virtualFileSystem.VirtualFile;

import java.util.Objects;

/**
 * @author yole
 */                                                                            
@ActionImpl(id = "Vcs.OpenRepositoryVersion")
public class OpenRepositoryVersionAction extends LegacyDumbAwareAction {
  public OpenRepositoryVersionAction() {
    super(VcsLocalize.openRepositoryVersionText(), VcsLocalize.openRepositoryVersionDescription(), PlatformIconGroup.nodesPpweb());
  }

  @Override
  @RequiredUIAccess
  public void actionPerformed(AnActionEvent e) {
    Project project = e.getRequiredData(Project.KEY);
    Change[] changes = e.getRequiredData(VcsDataKeys.SELECTED_CHANGES);
    for (Change change: changes) {
      ContentRevision revision = change.getAfterRevision();
      if (revision == null || revision.getFile().isDirectory()) continue;
      VirtualFile vFile = ContentRevisionVirtualFile.create(revision);
      Navigatable navigatable = OpenFileDescriptorFactory.getInstance(project).newBuilder(vFile).build();
      NavigationRunner.navigate(project, navigatable, true);
    }
  }

  @Override
  public void update(AnActionEvent e) {
    Project project = e.getData(Project.KEY);
    Change[] changes = e.getData(VcsDataKeys.SELECTED_CHANGES);
    boolean isModalContext = Objects.equals(e.getData(PlatformDataKeys.IS_MODAL_CONTEXT), Boolean.TRUE);
    e.getPresentation().setEnabled(
      project != null && changes != null
        && (!CommittedChangesBrowserUseCase.IN_AIR.equals(e.getData(CommittedChangesBrowserUseCase.DATA_KEY)))
        && hasValidChanges(changes)
        && !isModalContext
    );
  }

  private static boolean hasValidChanges(Change[] changes) {
    for (Change c: changes) {
      ContentRevision contentRevision = c.getAfterRevision();
      if (contentRevision != null && !contentRevision.getFile().isDirectory()) {
        return true;
      }
    }
    return false;
  }
}
