// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.document.Document;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;

import java.util.function.Supplier;

public class SpawnRecipe extends Recipe {
    private final long myDocumentModStamp;
    private final Supplier<EditorEx> myEditorSupplier;

    public SpawnRecipe(
        Project project,
        int fileId,
        VirtualFile file,
        Document document,
        long documentModStamp,
        Supplier<EditorEx> editorSupplier
    ) {
        super(project, fileId, file, document);
        myDocumentModStamp = documentModStamp;
        myEditorSupplier = editorSupplier;
    }

    public long getDocumentModStamp() {
        return myDocumentModStamp;
    }

    public Supplier<EditorEx> getEditorSupplier() {
        return myEditorSupplier;
    }

    public boolean isValid(Editor editor) {
        return isValid() && !editor.isDisposed();
    }

    public boolean isValid() {
        return !getProject().isDisposed() && myDocumentModStamp == getDocument().getModificationStamp();
    }
}
