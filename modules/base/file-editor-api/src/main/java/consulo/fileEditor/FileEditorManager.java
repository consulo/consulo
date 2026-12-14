/*
 * Copyright 2000-2014 JetBrains s.r.o.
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

import consulo.ui.event.ComponentEvent;
import consulo.annotation.DeprecationInfo;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.codeEditor.Editor;
import consulo.disposer.Disposable;
import consulo.fileEditor.event.FileEditorManagerListener;
import consulo.navigation.OpenFileDescriptor;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.ComponentContainer;
import consulo.util.concurrent.ActionCallback;
import consulo.util.concurrent.AsyncResult;
import consulo.util.dataholder.Key;
import consulo.util.lang.Pair;
import consulo.virtualFileSystem.VirtualFile;

import org.jspecify.annotations.Nullable;
import javax.swing.*;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.Set;

@ServiceAPI(ComponentScope.PROJECT)
public abstract class FileEditorManager {
  public static final Key<Boolean> CLOSING_TO_REOPEN = Key.create("CLOSING_TO_REOPEN");

  /**
   * Prohibits showing the {@link VirtualFile} in two {@link FileEditor} simultaneously.
   * The new {@link #openFile} requests will close old editors before opening a new one.
   * <p>
   * Works on {@link VirtualFile} objects
   */
  public static final Key<Boolean> FORBID_TAB_SPLIT = Key.create("FORBID_TAB_SPLIT");

  public static boolean forbidSplitFor(VirtualFile file) {
    return file.getUserData(FORBID_TAB_SPLIT) == Boolean.TRUE;
  }

  public static FileEditorManager getInstance(Project project) {
    return project.getComponent(FileEditorManager.class);
  }

  /**
   * Opens the file: starts at once, and never waits on the calling thread - which editors open the file is decided in
   * background, the editors are created on the UI thread. The future is done when the editors are shown.
   * <p>
   * A file with an editor of its own opens while a write action is running; a text file waits for it in background.
   *
   * @param file file to open, it must be valid
   * @return the opened editors, empty when nothing opens the file
   */
  public abstract CompletableFuture<FileEditorOpenResult> openFileAsync(VirtualFile file, FileEditorOpenOptions options);

  /**
   * Opens the file as the current tab of the current window.
   *
   * @see #openFileAsync(VirtualFile, FileEditorOpenOptions)
   */
  public final CompletableFuture<FileEditorOpenResult> openFileAsync(VirtualFile file, boolean focusEditor) {
    return openFileAsync(file, FileEditorOpenOptions.open(focusEditor));
  }

  /**
   * Opens the file as the current tab; with {@code searchForOpen} the tab it is already opened in is shown, in any window.
   *
   * @see #openFileAsync(VirtualFile, FileEditorOpenOptions)
   */
  public final CompletableFuture<FileEditorOpenResult> openFileAsync(VirtualFile file, boolean focusEditor, boolean searchForOpen) {
    return openFileAsync(file, FileEditorOpenOptions.open(focusEditor).withSearchForOpen(searchForOpen));
  }

  /**
   * Opens the file of the descriptor, and moves the editor which can navigate to the place of the descriptor.
   *
   * @see #openFileAsync(VirtualFile, FileEditorOpenOptions)
   */
  public final CompletableFuture<FileEditorOpenResult> openEditorAsync(OpenFileDescriptor descriptor, boolean focusEditor) {
    return openEditorAsync(descriptor, focusEditor, null);
  }

  /**
   * @param event the UI event the open comes from, when there is one
   * @see #openEditorAsync(OpenFileDescriptor, boolean)
   */
  public abstract CompletableFuture<FileEditorOpenResult> openEditorAsync(
    OpenFileDescriptor descriptor,
    boolean focusEditor,
    @Nullable ComponentEvent<?> event
  );

  /**
   * Works as {@link #openEditorAsync(OpenFileDescriptor, boolean)} but selects the text editor of the file.
   *
   * @return the text editor, {@code null} in case the file has none
   */
  public final CompletableFuture<@Nullable Editor> openTextEditorAsync(OpenFileDescriptor descriptor, boolean focusEditor) {
    return openTextEditorAsync(descriptor, focusEditor, null);
  }

  /**
   * @param event the UI event the open comes from, when there is one
   * @see #openTextEditorAsync(OpenFileDescriptor, boolean)
   */
  public abstract CompletableFuture<@Nullable Editor> openTextEditorAsync(
    OpenFileDescriptor descriptor,
    boolean focusEditor,
    @Nullable ComponentEvent<?> event
  );

  /**
   * Closes all editors opened for the file.
   *
   * @param file file to be closed. Cannot be null.
   */
  public abstract void closeFile(VirtualFile file);

  /**
   * @return currently selected text editor. The method returns <code>null</code> in case
   * there is no selected editor at all or selected editor is not a text one.
   */
  public @Nullable Editor getSelectedTextEditor() {
    return getSelectedTextEditor(false);
  }

  /**
   * @param requiredUIThread
   */
  public abstract @Nullable Editor getSelectedTextEditor(boolean requiredUIThread);

  /**
   * @return <code>true</code> if <code>file</code> is opened, <code>false</code> otherwise
   */
  public abstract boolean isFileOpen(VirtualFile file);

  /**
   * @return all opened files. Order of files in the array corresponds to the order of editor tabs.
   */
  public abstract VirtualFile[] getOpenFiles();

  /**
   * @return files currently selected. The method returns empty array if there are no selected files.
   * If more than one file is selected (split), the file with most recent focused editor is returned first.
   */
  public abstract VirtualFile[] getSelectedFiles();

  /**
   * @return editors currently selected. The method returns empty array if no editors are open.
   */
  public abstract FileEditor[] getSelectedEditors();

  /**
   * @param file cannot be null
   * @return editor which is currently selected in the currently selected file.
   * The method returns <code>null</code> if <code>file</code> is not opened.
   */
  public abstract @Nullable FileEditor getSelectedEditor(VirtualFile file);

  /**
   * @param file cannot be null
   * @return current editors for the specified <code>file</code>
   */
  public abstract FileEditor[] getEditors(VirtualFile file);

  /**
   * @param file cannot be null
   * @return all editors for the specified <code>file</code>
   */
  public abstract FileEditor[] getAllEditors(VirtualFile file);

  /**
   * @return all open editors
   */
  public abstract FileEditor[] getAllEditors();

  /**
   * @deprecated use addTopComponent
   */
  public void showEditorAnnotation(FileEditor editor, JComponent annotationComponent) {
    addTopComponent(editor, annotationComponent);
  }

  /**
   * @deprecated use removeTopComponent
   */
  public void removeEditorAnnotation(FileEditor editor, JComponent annotationComponent) {
    removeTopComponent(editor, annotationComponent);
  }

  /**
   * Add component to top of file editor
   * @return disposer for removing it from editor. null mean not added, if editor not found in registry
   */
  public abstract @Nullable Disposable addTopComponent(FileEditor editor, ComponentContainer component);

  @Deprecated
  @DeprecationInfo("addTopComponent(FileEditor, ComponentContainer)")
  public abstract void addTopComponent(FileEditor editor, JComponent component);

  public abstract void removeTopComponent(FileEditor editor, JComponent component);

  public abstract void addBottomComponent(FileEditor editor, JComponent component);

  public abstract void removeBottomComponent(FileEditor editor, JComponent component);

  /**
   * @deprecated Use {@link FileEditorManagerListener#FILE_EDITOR_MANAGER} instead
   */
  public abstract void addFileEditorManagerListener(FileEditorManagerListener listener, Disposable parentDisposable);


  /**
   * Returns the project with which the file editor manager is associated.
   *
   * @return the project instance.
   * @since 5.0.1
   */
  public abstract Project getProject();

  /**
   * Selects a specified file editor tab for the specified editor.
   *
   * @param file                 a file to switch the file editor tab for. The function does nothing if the file is not currently open in the editor.
   * @param fileEditorProviderId the ID of the file editor to open; matches the return value of
   *                             {@link consulo.ide.impl.idea.openapi.fileEditor.FileEditorProvider#getEditorTypeId()}
   */
  public abstract void setSelectedEditor(VirtualFile file, String fileEditorProviderId);

  /**
   * @return <code>JComponent</code> which represent the place where all editors are located
   */
  public javax.swing.JComponent getComponent() {
    throw new UnsupportedOperationException("Not supported at this platform");
  }

 
  public Component getUIComponent() {
    throw new UnsupportedOperationException("Not supported at this platform");
  }

  /**
   * @return preferred focused component inside myEditor tabbed container.
   * This method does similar things like {@link FileEditor#getPreferredFocusedComponent()}
   * but it also tracks (and remember) focus movement inside tabbed container.
   * @see consulo.ide.impl.idea.openapi.fileEditor.impl.DesktopEditorComposite#getPreferredFocusedComponent()
   */
  public abstract javax.swing.@Nullable JComponent getPreferredFocusedComponent();

 
  public abstract Pair<FileEditor[], FileEditorProvider[]> getEditorsWithProviders(VirtualFile file);

  public abstract @Nullable VirtualFile getFile(FileEditor editor);

  public abstract void updateFilePresentation(VirtualFile file);

  /**
   * @return current window in splitters
   */
  public abstract FileEditorWindow getCurrentWindow();

 
  public abstract AsyncResult<FileEditorWindow> getActiveWindow();

  public abstract void setCurrentWindow(FileEditorWindow window);

  /**
   * Closes editors for the file opened in particular window.
   *
   * @param file file to be closed. Cannot be null.
   */
  public abstract void closeFile(VirtualFile file, FileEditorWindow window);

  public abstract void unsplitWindow();

  public abstract void unsplitAllWindow();

  public abstract int getWindowSplitCount();

  public abstract boolean hasSplitOrUndockedWindows();

 
  public abstract FileEditorWindow[] getWindows();

  /**
   * @return arrays of all files (including <code>file</code> itself) that belong
   * to the same tabbed container. The method returns empty array if <code>file</code>
   * is not open. The returned files have the same order as they have in the
   * tabbed container.
   */
  public abstract VirtualFile[] getSiblings(VirtualFile file);

  public abstract void createSplitter(int orientation, @Nullable FileEditorWindow window);

  public abstract void changeSplitterOrientation();

  public abstract boolean isInSplitter();

  public abstract boolean hasOpenedFile();

  public abstract @Nullable VirtualFile getCurrentFile();

  public abstract @Nullable FileEditorWithProvider getSelectedEditorWithProvider(VirtualFile file);

  /**
   * Closes all files IN ACTIVE SPLITTER (window).
   *
   * @see consulo.ide.impl.idea.ui.docking.DockManager#getContainers()
   * @see consulo.ide.impl.idea.ui.docking.DockContainer#closeAll()
   */
  public abstract void closeAllFiles();

 
  public abstract FileEditorsSplitters getSplitters();


  public abstract boolean isChanged(FileEditorComposite editor);

  public abstract FileEditorWindow getNextWindow(FileEditorWindow window);

  public abstract FileEditorWindow getPrevWindow(FileEditorWindow window);

  public abstract boolean isInsideChange();

  public abstract Set<FileEditorsSplitters> getAllSplitters();

  public void refreshIconsAsync() {
    Set<FileEditorsSplitters> splitters = getAllSplitters();
    for (FileEditorsSplitters each : splitters) {
      for (VirtualFile file : getOpenFiles()) {
        each.updateFileIconAsync(file);
      }
    }
  }

  public abstract FileEditorsSplitters getSplittersFor(java.awt.Component c);

 
  public abstract ActionCallback notifyPublisher(Runnable runnable);
}
