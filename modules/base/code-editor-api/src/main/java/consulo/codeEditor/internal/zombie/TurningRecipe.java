// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;

public class TurningRecipe extends Recipe {
    private final long myDocumentModStamp;
    private final Editor myEditor;

    public TurningRecipe(Project project, int fileId, VirtualFile file, Document document, long documentModStamp, Editor editor) {
        super(project, fileId, file, document);
        myDocumentModStamp = documentModStamp;
        myEditor = editor;
    }

    public long getDocumentModStamp() {
        return myDocumentModStamp;
    }

    public Editor getEditor() {
        return myEditor;
    }

    public boolean isValid() {
        return myDocumentModStamp == getDocument().getModificationStamp();
    }
}
