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
package consulo.fileEditor.impl.internal.http;

import org.jspecify.annotations.Nullable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.fileEditor.FileEditorRequest;
import consulo.annotation.component.ExtensionImpl;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorPolicy;
import consulo.fileEditor.FileEditorProvider;
import consulo.fileEditor.FileEditorState;
import consulo.fileEditor.text.TextEditorState;
import consulo.application.dumb.DumbAware;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.http.HttpVirtualFile;
import consulo.ui.annotation.RequiredUIAccess;
import org.jdom.Element;

/**
 * @author nik
 */
@ExtensionImpl
public class HttpFileEditorProvider implements FileEditorProvider<FileEditorRequest<HttpVirtualFile>>, DumbAware {
  @Override
  public Coroutine<FileEditorRequest<VirtualFile>, @Nullable FileEditorRequest<HttpVirtualFile>> acceptAsync() {
    return FileEditorProvider.acceptIf(request -> request.file().isDirectory() ? null : request.as(HttpVirtualFile.class));
  }

  @RequiredUIAccess
  @Override
  public FileEditor create(FileEditorRequest<HttpVirtualFile> request) {
    return new HttpFileEditor(request.project(), request.file());
  }

  @Override
  public FileEditorState readState(Element sourceElement, Project project, VirtualFile file) {
    return new TextEditorState();
  }

  @Override
  public void writeState(FileEditorState state, Project project, Element targetElement) {
  }

  @Override
  public String getEditorTypeId() {
    return "httpFileEditor";
  }

  @Override
  public FileEditorPolicy getPolicy() {
    return FileEditorPolicy.HIDE_DEFAULT_EDITOR;
  }
}
