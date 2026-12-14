/*
 * Copyright 2000-2017 JetBrains s.r.o.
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
package consulo.fileEditor.impl.internal.text;

import consulo.fileEditor.text.TextEditorRequest;
import consulo.codeEditor.internal.EditorSkeleton;
import consulo.codeEditor.Caret;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.EditorKind;
import consulo.codeEditor.impl.CodeEditorBase;
import consulo.colorScheme.event.EditorColorsListener;
import consulo.component.messagebus.MessageBusConnection;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.event.DocumentAdapter;
import consulo.document.event.DocumentEvent;
import consulo.document.util.FileContentUtilCore;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.impl.internal.EditorHistoryManagerImpl;
import consulo.fileEditor.text.TextEditorProvider;
import consulo.language.editor.impl.internal.markup.EditorMarkupModel;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ui.internal.StatusBarEx;
import consulo.project.ui.wm.WindowManager;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.layout.PlaceholderLayout;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.event.VirtualFileEvent;
import consulo.virtualFileSystem.event.VirtualFileListener;
import consulo.virtualFileSystem.event.VirtualFilePropertyEvent;
import consulo.virtualFileSystem.fileType.FileTypeEvent;
import consulo.virtualFileSystem.fileType.FileTypeListener;

import java.util.Objects;

/**
 * @author Anton Katilin
 * @author Vladimir Kondratyev
 */
public class TextEditorComponent implements UiDataProvider, Disposable {
  private static final Logger LOG = Logger.getInstance(TextEditorComponent.class);

  private final Project myProject;
  
  private final VirtualFile myFile;

  private final TextEditorImpl myTextEditor;
  /**
   * Document to be edited
   */
  private final Document myDocument;

  
  private final Editor myEditor;

  /**
   * Whether the editor's document is modified or not
   */
  private boolean myModified;
  /**
   * Whether the editor is valid or not
   */
  private boolean myValid;

  private final EditorHighlighterUpdater myEditorHighlighterUpdater;

  /**
   * Shows the skeleton of the editor while the editor is loading, and the editor after that
   */
  private final PlaceholderLayout myLayout;
  private final Component mySkeleton;
  private boolean myLoading;

  public TextEditorComponent(TextEditorRequest request, TextEditorImpl textEditor) {
    myProject = request.project();
    myFile = request.file();
    myTextEditor = textEditor;

    // loaded in background by the provider: nothing is read from the disk here, on the UI thread
    myDocument = request.document();
    myDocument.addDocumentListener(new MyDocumentListener(), this);

    myEditor = createEditor();
    myModified = isModifiedImpl();
    myValid = isEditorValidImpl();
    LOG.assertTrue(myValid);

    mySkeleton = EditorSkeleton.create();
    myLayout = PlaceholderLayout.create();
    myLayout.putUserData(UiDataProvider.KEY, this);
    myLayout.setPlaceholder(mySkeleton);
    myLayout.setPlaceholderVisibility(() -> myLoading);
    updateBackgroundColor();

    MyVirtualFileListener myVirtualFileListener = new MyVirtualFileListener();
    myFile.getFileSystem().addVirtualFileListener(myVirtualFileListener);
    Disposer.register(this, () -> myFile.getFileSystem().removeVirtualFileListener(myVirtualFileListener));
    MessageBusConnection myConnection = myProject.getMessageBus().connect(this);
    myConnection.subscribe(FileTypeListener.class, new MyFileTypeListener());
    // the skeleton is painted on its background, keep it the same as the background of the scheme
    myProject.getApplication().getMessageBus().connect(this).subscribe(EditorColorsListener.class, scheme -> updateBackgroundColor());

    myEditorHighlighterUpdater = new EditorHighlighterUpdater(myProject, this, (EditorEx)myEditor, myFile);
  }

  private volatile boolean myDisposed;

  /**
   * Disposes all resources allocated be the TextEditorComponent. It disposes all created
   * editors, unregisters listeners. The behaviour of the splitter after disposing is
   * unpredictable.
   */
  @Override
  public void dispose() {
    if (!myProject.isDefault()) { // There's no EditorHistoryManager for default project (which is used in diff command-line application)
      EditorHistoryManagerImpl.getInstance(myProject).updateHistoryEntry(myFile, false);
    }
    disposeEditor();

    myDisposed = true;
    //myFocusWatcher.deinstall(this);
    //removePropertyChangeListener(mySplitterPropertyChangeListener);

    //super.dispose();
  }

  public boolean isDisposed() {
    return myDisposed;
  }

  /**
   * Should be invoked when the corresponding {@code TextEditorImpl}
   * is selected. Updates the status bar.
   */
  void selectNotify() {
    updateStatusBar();
  }

  @RequiredUIAccess
  private static void assertThread() {
    UIAccess.assertIsUIThread();
  }

  /**
   * @return most recently used editor. This method never returns {@code null}.
   */
  public Editor getEditor() {
    return myEditor;
  }

  
  private Editor createEditor() {
    Editor editor = EditorFactory.getInstance().createEditor(myDocument, myProject, EditorKind.MAIN_EDITOR);
    ((EditorMarkupModel)editor.getMarkupModel()).setErrorStripeVisible(true);
    ((EditorEx)editor).getGutterComponentEx().setForceShowRightFreePaintersArea(true);

    ((EditorEx)editor).setFile(myFile);

    ((EditorEx)editor).setContextMenuGroupId(IdeActions.GROUP_EDITOR_POPUP);

    ((CodeEditorBase)editor).setDropHandler(new FileEditorDropHandler(editor));

    TextEditorProvider.putTextEditor(editor, myTextEditor);
    return editor;
  }

  private void disposeEditor() {
    EditorFactory.getInstance().releaseEditor(myEditor);
  }

  /**
   * @return whether the editor's document is modified or not
   */
  @RequiredUIAccess
  boolean isModified() {
    assertThread();
    return myModified;
  }

  /**
   * Just calculates "modified" property
   */
  private boolean isModifiedImpl() {
    return FileDocumentManager.getInstance().isFileModified(myFile);
  }

  /**
   * Updates "modified" property and fires event if necessary
   */
  void updateModifiedProperty() {
    Boolean oldModified = myModified;
    myModified = isModifiedImpl();
    myTextEditor.firePropertyChange(FileEditor.PROP_MODIFIED, oldModified, myModified);
  }

  /**
   * Name {@code isValid} is in use in {@code java.awt.Component}
   * so we change the name of method to {@code isEditorValid}
   *
   * @return whether the editor is valid or not
   */
  boolean isEditorValid() {
    return myValid && !myEditor.isDisposed();
  }

  /**
   * Just calculates
   */
  private boolean isEditorValidImpl() {
    return FileDocumentManager.getInstance().getDocument(myFile) != null;
  }

  private void updateValidProperty() {
    Boolean oldValid = myValid;
    myValid = isEditorValidImpl();
    myTextEditor.firePropertyChange(FileEditor.PROP_VALID, oldValid, myValid);
  }

  /**
   * Updates frame's status bar: insert/overwrite mode, caret position
   */
  private void updateStatusBar() {
    StatusBarEx statusBar = (StatusBarEx)WindowManager.getInstance().getStatusBar(myProject);
    if (statusBar == null) return;
    statusBar.updateWidgets(); // TODO: do we need this?!
  }

  @Override
  public void uiDataSnapshot(DataSink sink) {
    if (myEditor.isDisposed()) return;

    sink.set(Editor.KEY, myEditor);
    sink.set(Caret.KEY, myEditor.getCaretModel().getCurrentCaret());
    if (myFile.isValid()) {
      sink.set(VirtualFile.KEY, myFile);
    }
  }

  /**
   * Updates "modified" property
   */
  private final class MyDocumentListener extends DocumentAdapter {
    /**
     * We can reuse this runnable to decrease number of allocated object.
     */
    private final Runnable myUpdateRunnable;
    private boolean myUpdateScheduled;

    public MyDocumentListener() {
      myUpdateRunnable = () -> {
        myUpdateScheduled = false;
        updateModifiedProperty();
      };
    }

    @Override
    public void documentChanged(DocumentEvent e) {
      if (!myUpdateScheduled) {
        // document's timestamp is changed later on undo or PSI changes
        myProject.getApplication().invokeLater(myUpdateRunnable);
        myUpdateScheduled = true;
      }
    }
  }

  /**
   * Listen changes of file types. When type of the file changes we need
   * to also change highlighter.
   */
  private final class MyFileTypeListener implements FileTypeListener {
    @Override
    public void fileTypesChanged(FileTypeEvent event) {
      // File can be invalid after file type changing. The editor should be removed
      // by the FileEditorManager if it's invalid.
      myProject.getUIAccess().giveIfNeed(() -> {
        if (!myDisposed) {
          updateValidProperty();
        }
      });
    }
  }

  /**
   * Updates "valid" property and highlighters (if necessary)
   */
  private final class MyVirtualFileListener implements VirtualFileListener {
    @Override
    public void propertyChanged(VirtualFilePropertyEvent e) {
      if (VirtualFile.PROP_NAME.equals(e.getPropertyName())) {
        // File can be invalidated after file changes name (extension also
        // can changes). The editor should be removed if it's invalid.
        updateValidProperty();
        if (Objects.equals(e.getFile(), myFile) &&
            (FileContentUtilCore.FORCE_RELOAD_REQUESTOR.equals(e.getRequestor()) || !Objects.equals(e.getOldValue(), e.getNewValue()))) {
          myEditorHighlighterUpdater.updateHighlighters();
        }
      }
    }

    @Override
    @RequiredUIAccess
    public void contentsChanged(VirtualFileEvent event) {
      if (event.isFromSave()) { // commit
        assertThread();
        VirtualFile file = event.getFile();
        LOG.assertTrue(file.isValid());
        if (myFile.equals(file)) {
          updateModifiedProperty();
        }
      }
    }
  }

  @RequiredUIAccess
  public void startLoading() {
    myLoading = true;
    myLayout.testPlaceholder();
  }

  @RequiredUIAccess
  public void loadingFinished() {
    myLayout.setContent(myEditor.getUIComponent());
    myLoading = false;
    myLayout.testPlaceholder();
  }

  private void updateBackgroundColor() {
    ColorValue background = myEditor.getColorsScheme().getDefaultBackground();
    myLayout.setBackgroundColor(background);
    mySkeleton.setBackgroundColor(background);
  }

  public Component getUIComponent() {
    return myLayout;
  }

  public VirtualFile getFile() {
    return myFile;
  }
}
