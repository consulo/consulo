/*
 * Copyright 2013-2021 consulo.io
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
package consulo.diff.impl.internal.editor;

import org.jspecify.annotations.Nullable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.fileEditor.FileEditorRequest;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.dumb.DumbAware;
import consulo.diff.DiffViewerVirtualFile;
import consulo.diff.impl.internal.DiffRequestProcessor;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorProvider;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;

// from kotlin
@ExtensionImpl
public class DiffEditorProvider implements FileEditorProvider<FileEditorRequest<DiffViewerVirtualFile>>, DumbAware {
  @Override
  public Coroutine<FileEditorRequest<VirtualFile>, @Nullable FileEditorRequest<DiffViewerVirtualFile>> acceptAsync() {
    return FileEditorProvider.acceptFile(DiffViewerVirtualFile.class);
  }

  @RequiredUIAccess
  
  @Override
  public FileEditor create(FileEditorRequest<DiffViewerVirtualFile> request) {
    DiffViewerVirtualFile diffFile = request.file();
    return new DiffRequestProcessorEditor(diffFile, diffFile.createViewer(request.project()));
  }

  
  @Override
  public String getEditorTypeId() {
    return "DiffEditor";
  }
}
