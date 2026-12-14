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
package consulo.diagram.impl.internal.editor;

import org.jspecify.annotations.Nullable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.fileEditor.FileEditorRequest;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.dumb.DumbAware;
import consulo.diagram.impl.internal.virtualFileSystem.DiagramVirtualFile;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorProvider;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;

/**
 * @author VISTALL
 * @since 2025-09-02
 */
@ExtensionImpl
public class DiagramFileEditorProvider implements FileEditorProvider<FileEditorRequest<DiagramVirtualFile>>, DumbAware {
    @Override
    public Coroutine<FileEditorRequest<VirtualFile>, @Nullable FileEditorRequest<DiagramVirtualFile>> acceptAsync() {
        return FileEditorProvider.acceptFile(DiagramVirtualFile.class);
    }

    @RequiredUIAccess
    
    @Override
    public FileEditor create(FileEditorRequest<DiagramVirtualFile> request) {
        return new DiagramFileEditor(request.project(), request.file());
    }

    
    @Override
    public String getEditorTypeId() {
        return "DiagramEditor";
    }
}
