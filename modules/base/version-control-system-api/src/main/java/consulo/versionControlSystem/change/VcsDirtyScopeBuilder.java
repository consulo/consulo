// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.change;

import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.util.VcsUtil;
import consulo.virtualFileSystem.VirtualFile;

public interface VcsDirtyScopeBuilder {
  boolean belongsTo(FilePath path);

  void addDirtyPathFast(VirtualFile vcsRoot, FilePath filePath, boolean recursively);

  default void markRootDirty(VirtualFile vcsRoot) {
    addDirtyPathFast(vcsRoot, VcsUtil.getFilePath(vcsRoot), true);
  }

  void markEverythingDirty();

  
  VcsModifiableDirtyScope pack();
}
