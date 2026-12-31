// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.language;

import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.dialog.ModelScopeItem;
import consulo.project.Project;
import consulo.versionControlSystem.change.ChangeListManager;
import consulo.versionControlSystem.change.ChangesUtil;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public class VcsScopeItem implements ModelScopeItem {
  private final ChangeListManager myChangeListManager;
  private final @Nullable List<LocalChangeList> myChangeLists;
  private final Project myProject;
  private @Nullable LocalChangeList mySelectedChangeList;

  public static @Nullable VcsScopeItem createIfHasVCS(Project project) {
    if (ChangeListManager.getInstance(project).getAffectedFiles().isEmpty()) {
      return null;
    }

    return new VcsScopeItem(project);
  }

  public VcsScopeItem(Project project) {
    myProject = project;
    myChangeListManager = ChangeListManager.getInstance(project);
    assert !myChangeListManager.getAffectedFiles().isEmpty();

    if (ChangesUtil.hasMeaningfulChangelists(myProject)) {
      myChangeLists = myChangeListManager.getChangeLists();
    }
    else {
      myChangeLists = null;
    }
  }

  @Override
  public AnalysisScope getScope() {
    LocalChangeList changeList = mySelectedChangeList;

    List<VirtualFile> files;
    if (changeList == null) {
      files = myChangeListManager.getAffectedFiles();
    }
    else {
      LocalChangeList list = myChangeListManager.findChangeList(changeList.getName());
      if (list != null) {
        files = ChangesUtil.iterateAfterRevisionFiles(list.getChanges()).toList();
      }
      else {
        files = Collections.emptyList();
      }
    }
    return new AnalysisScope(myProject, new HashSet<>(files));
  }

  /**
   * @return {@code null} if there is nothing to choose from
   */
  public @Nullable List<LocalChangeList> getChangeLists() {
    return myChangeLists;
  }

  /**
   * @param changeList {@code null} for the changes of every change list
   */
  public void setSelectedChangeList(@Nullable LocalChangeList changeList) {
    mySelectedChangeList = changeList;
  }
}