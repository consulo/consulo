/*
 * Copyright 2013-2017 consulo.io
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
package consulo.fileEditor;

import consulo.annotation.DeprecationInfo;
import consulo.application.AccessToken;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awtUnsafe.AWTComponentProvider;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import org.jdom.Element;

import javax.swing.*;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * @author VISTALL
 * @since 28-Oct-17
 */
public interface FileEditorsSplitters extends AWTComponentProvider {
  Key<FileEditorsSplitters> KEY = Key.create("EditorsSplitters");
  Key<Boolean> OPENED_IN_BULK = Key.create("EditorSplitters.opened.in.bulk");

  static boolean isOpenedInBulk(VirtualFile file) {
    return file.getUserData(OPENED_IN_BULK) != null;
  }

  void readExternal(Element element);

  void writeExternal(Element element);

  
  CompletableFuture<?> openFilesAsync(UIAccess uiAccess);

  int getSplitCount();

  void startListeningFocus();

  void clear();

  
  FileEditorWindow getOrCreateCurrentWindow(VirtualFile file);

  void setCurrentWindow(FileEditorWindow window, boolean requestFocus);

  @Nullable FileEditorWindow getCurrentWindow();

  @Deprecated
  @DeprecationInfo("Always call async version #updateFileIconAsync()")
  default void updateFileIcon(VirtualFile virtualFile) {
    updateFileIconAsync(virtualFile);
  }

  void updateFileIconAsync(VirtualFile virtualFile);

  void updateFileNameAsync(VirtualFile virtualFile);

  void updateFileColor(VirtualFile virtualFile);

  void updateFileBackgroundColor(VirtualFile virtualFile);

  VirtualFile[] getOpenFiles();

  AccessToken increaseChange();

  boolean isInsideChange();

  @RequiredUIAccess
  void closeFile(VirtualFile file, boolean moveFocus);

  
  VirtualFile[] getSelectedFiles();

  
  FileEditor[] getSelectedEditors();

  
  List<FileEditorWithProviderComposite> findEditorComposites(VirtualFile file);

  FileEditorWithProviderComposite[] getEditorsComposites();

  FileEditorWindow[] getWindows();

  FileEditorWindow[] getOrderedWindows();

  @Nullable VirtualFile getCurrentFile();

  boolean isShowing();

  void setTabsPlacement(int tabPlacement);

  void setTabLayoutPolicy(int scrollTabLayout);

  void trimToSize(int editor_tab_limit);

  default void toFront() {
  }

  @RequiredUIAccess
  default @Nullable FileEditorWindow openInRightSplit(VirtualFile file) {
    return openInRightSplit(file, true);
  }

  @RequiredUIAccess
  default @Nullable FileEditorWindow openInRightSplit(VirtualFile file, boolean requestFocus) {
    FileEditorWindow window = getCurrentWindow();
    if (window == null) {
      return null;
    }
    return window.split(SwingConstants.VERTICAL, true, file, true);
  }

  /**
   * Like {@link #openInRightSplit(VirtualFile, boolean)}, but the window is given when the file is shown in it.
   *
   * @return the window of the right split, {@code null} when the file was not opened in one
   */
  @RequiredUIAccess
  @SuppressWarnings("NullAway")
  default CompletableFuture<@Nullable FileEditorWindow> openInRightSplitAsync(VirtualFile file, boolean requestFocus) {
    return CompletableFuture.completedFuture(openInRightSplit(file, requestFocus));
  }

  
  default Component getUIComponent() {
    throw new UnsupportedOperationException("Unsupported platform");
  }

  @Override
  @Deprecated
  @DeprecationInfo("See #getUIComponent()")
  
  default javax.swing.JComponent getComponent() {
    throw new UnsupportedOperationException("Unsupported platform");
  }

  default void revalidate() {
  }
}
