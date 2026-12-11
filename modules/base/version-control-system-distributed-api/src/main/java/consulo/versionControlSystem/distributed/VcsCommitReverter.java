/*
 * Copyright 2013-2026 consulo.io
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
package consulo.versionControlSystem.distributed;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.application.progress.ProgressIndicator;
import consulo.versionControlSystem.log.VcsFullCommitDetails;
import consulo.virtualFileSystem.VirtualFile;

import java.util.Collection;
import java.util.List;

/**
 * Reverts commits selected in the log by creating new commits which undo their changes.
 *
 * @author VISTALL
 * @since 2026-12-11
 */
@ExtensionAPI(ComponentScope.PROJECT)
public interface VcsCommitReverter {
    /**
     * Return true if this reverter can manage all commits from the roots.
     */
    boolean canHandleForRoots(Collection<VirtualFile> roots);

    /**
     * Reverts the commits, called in a background thread.
     *
     * @param commits commits to revert, in the "UI" order, i.e. as if {@code git log --date-order} is called,
     *                i.e. in reverse-chronological order. Merge commits are never passed.
     */
    void revert(List<VcsFullCommitDetails> commits, ProgressIndicator indicator);
}
