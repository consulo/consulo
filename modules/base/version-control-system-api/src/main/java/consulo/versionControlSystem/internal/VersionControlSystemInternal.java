/*
 * Copyright 2013-2025 consulo.io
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
package consulo.versionControlSystem.internal;

import consulo.versionControlSystem.lineStatus.VcsRange;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerI;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.versionControlSystem.change.Change;
import consulo.virtualFileSystem.VirtualFile;

import java.util.Collection;

/**
 * @author VISTALL
 * @since 2025-08-30
 */
@ServiceAPI(ComponentScope.APPLICATION)
public interface VersionControlSystemInternal {
    static VersionControlSystemInternal getInstance() {
        return Application.get().getInstance(VersionControlSystemInternal.class);
    }

    String getHtmlWithFonts(String input);

    // TODO remove in future, exists until LineStatusTracker not moved to vcs impl
    void moveToRange(VcsRange range, Editor editor, LineStatusTrackerI tracker);

    void showDiffFor(Project project,
                     Collection<Change> changes,
                     String head,
                     String compare,
                     VirtualFile file);

    @RequiredUIAccess
    void invokeAction(Project project, AnAction anAction);
}
