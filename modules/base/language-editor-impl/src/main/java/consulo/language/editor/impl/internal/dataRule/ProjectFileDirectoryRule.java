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
package consulo.language.editor.impl.internal.dataRule;

import consulo.dataContext.DataSnapshot;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

/**
 * @author Eugene Zhuravlev
 * @since 2004-02-10
 */
public final class ProjectFileDirectoryRule {
    static @Nullable VirtualFile getData(DataSnapshot dataProvider) {
        VirtualFile dir = dataProvider.get(Project.PROJECT_FILE_DIRECTORY);
        if (dir == null) {
            Project project = dataProvider.get(Project.KEY);
            if (project != null) {
                dir = project.getBaseDir();
            }
        }
        return dir;
    }
}
