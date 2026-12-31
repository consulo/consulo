// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal;

import consulo.annotation.component.ExtensionImpl;
import consulo.bookmark.BookmarksManager;
import consulo.codeEditor.event.EditorFactoryEvent;
import consulo.codeEditor.event.EditorFactoryListener;
import consulo.document.FileDocumentManager;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.virtualFileSystem.VirtualFile;

@ExtensionImpl
public class GutterLineBookmarkUpdater implements EditorFactoryListener {
    @Override
    public void editorCreated(EditorFactoryEvent event) {
        VirtualFile file = FileDocumentManager.getInstance().getFile(event.getEditor().getDocument());
        if (file == null) {
            return;
        }
        for (Project project : ProjectManager.getInstance().getOpenProjects()) {
            ((BookmarksManagerImpl) BookmarksManager.getInstance(project)).refreshRenderers(file);
        }
    }
}
