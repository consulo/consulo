// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import consulo.document.Document;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;

public class Recipe {
    private final Project myProject;
    private final int myFileId;
    private final VirtualFile myFile;
    private final Document myDocument;

    public Recipe(Project project, int fileId, VirtualFile file, Document document) {
        myProject = project;
        myFileId = fileId;
        myFile = file;
        myDocument = document;
    }

    public Project getProject() {
        return myProject;
    }

    public int getFileId() {
        return myFileId;
    }

    public VirtualFile getFile() {
        return myFile;
    }

    public Document getDocument() {
        return myDocument;
    }
}
