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
package consulo.versionControlSystem.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.application.Application;
import consulo.diff.request.ContentDiffRequest;
import consulo.document.Document;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;

@ServiceAPI(ComponentScope.APPLICATION)
public interface LocalChangeListDiffRequestFactory {
    static LocalChangeListDiffRequestFactory getInstance() {
        return Application.get().getInstance(LocalChangeListDiffRequestFactory.class);
    }

    /**
     * @param document the document of the {@code virtualFile}, which the local content of the {@code request} shows
     */
    ContentDiffRequest create(
        Project project,
        VirtualFile virtualFile,
        Document document,
        String changelistId,
        String changelistName,
        ContentDiffRequest request
    );
}
