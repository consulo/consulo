/*
 * Copyright 2013-2020 consulo.io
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
package consulo.project.ui.impl.internal.wm;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.FileEditorProvider;
import consulo.fileEditor.internal.FileEditorDockManager;
import consulo.project.Project;
import consulo.project.ui.wm.IdeFrame;
import consulo.project.ui.wm.dock.BaseDockManager;
import consulo.project.ui.wm.dock.DockContainer;
import consulo.project.ui.wm.dock.DockableContent;
import consulo.project.ui.wm.dock.DragSession;
import consulo.util.lang.Pair;
import consulo.virtualFileSystem.VirtualFile;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import java.awt.event.MouseEvent;

/**
 * @author VISTALL
 * @since 2020-11-21
 */
@Singleton
@State(name = "DockManager", storages = @Storage(file = StoragePathMacros.WORKSPACE_FILE))
@ServiceImpl(profiles = ComponentProfiles.UNIFIED)
public class UnifiedDockManagerImpl extends BaseDockManager implements FileEditorDockManager {
  @Inject
  public UnifiedDockManagerImpl(Project project) {
    super(project);
  }

  @Override
  protected DockWindow createWindowFor(@Nullable String id, DockContainer container) {
    return null;
  }

  @Override
  public void readState() {
  }

  @Override
  public Element getState() {
    Element loadedState = getLoadedState();
    return loadedState != null ? loadedState.clone() : super.getState();
  }

  @Override
  public DragSession createDragSession(MouseEvent mouseEvent, DockableContent content) {
    return null;
  }

  @Override
  public IdeFrame getIdeFrame(DockContainer container) {
    return null;
  }

  @Override
  public String getDimensionKeyForFocus(String key) {
    return null;
  }

  
  @Override
  public Pair<FileEditor[], FileEditorProvider[]> createNewDockContainerFor(VirtualFile file,
                                                                            FileEditorManager fileEditorManager) {
    throw new UnsupportedOperationException();
  }
}
