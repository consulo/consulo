/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.execution.debug.impl.internal.breakpoint;

import consulo.application.concurrent.ApplicationConcurrency;
import consulo.application.ui.UISettings;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.EditorKind;
import consulo.codeEditor.event.EditorEventMulticaster;
import consulo.codeEditor.event.EditorMouseEvent;
import consulo.codeEditor.event.EditorMouseEventArea;
import consulo.codeEditor.event.EditorMouseListener;
import consulo.codeEditor.event.EditorMouseMotionAdapter;
import consulo.codeEditor.markup.GutterIconRenderer;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.event.EditorColorsListener;
import consulo.component.messagebus.MessageBusConnection;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.event.DocumentAdapter;
import consulo.document.event.DocumentEvent;
import consulo.execution.debug.XDebuggerManager;
import consulo.execution.debug.breakpoint.SuspendPolicy;
import consulo.execution.debug.breakpoint.XBreakpoint;
import consulo.execution.debug.breakpoint.XLineBreakpoint;
import consulo.execution.debug.impl.internal.XSourcePositionImpl;
import consulo.execution.debug.impl.internal.action.handler.XDependentBreakpointListener;
import consulo.execution.debug.impl.internal.ui.DebuggerUIImplUtil;
import consulo.execution.ui.console.ConsoleViewUtil;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.TextEditor;
import consulo.language.psi.PsiDocumentManager;
import consulo.project.Project;
import consulo.project.startup.StartupManager;
import consulo.project.ui.wm.MergingQueue;
import consulo.ui.ModalityState;
import consulo.ui.RelativePoint2D;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.MouseInputDetails;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.internal.ActionManagerEx;
import consulo.util.collection.BidirectionalMap;
import consulo.util.collection.SmartList;
import consulo.util.collection.primitive.ints.IntSet;
import consulo.util.collection.primitive.ints.IntSets;
import consulo.util.concurrent.AsyncResult;
import consulo.util.io.FileUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.event.BulkFileListener;
import consulo.virtualFileSystem.event.BulkVirtualFileListenerAdapter;
import consulo.virtualFileSystem.event.VirtualFileEvent;
import consulo.virtualFileSystem.event.VirtualFileUrlChangeAdapter;

import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * @author nik
 */
public class XLineBreakpointManager {
  private final BidirectionalMap<XLineBreakpointImpl, Document> myBreakpoints = new BidirectionalMap<>();
  private final MergingQueue<Runnable> myBreakpointsUpdateQueue;
  private final Project myProject;
  private final XDependentBreakpointManagerImpl myDependentBreakpointManager;
  private final StartupManager myStartupManager;

  public XLineBreakpointManager(Project project,
                                XDependentBreakpointManagerImpl dependentBreakpointManager,
                                StartupManager startupManager,
                                ApplicationConcurrency applicationConcurrency) {
    myProject = project;
    myDependentBreakpointManager = dependentBreakpointManager;
    myStartupManager = (StartupManager)startupManager;

    if (!myProject.isDefault()) {
      EditorEventMulticaster editorEventMulticaster = EditorFactory.getInstance().getEventMulticaster();
      editorEventMulticaster.addDocumentListener(new MyDocumentListener(), project);
      editorEventMulticaster.addEditorMouseListener(new MyEditorMouseListener(), project);
      editorEventMulticaster.addEditorMouseMotionListener(new MyEditorMouseMotionListener(), project);

      MessageBusConnection busConnection = project.getMessageBus().connect();

      MyDependentBreakpointListener myDependentBreakpointListener = new MyDependentBreakpointListener();
      myDependentBreakpointManager.addListener(myDependentBreakpointListener);
      Disposer.register(project, () -> myDependentBreakpointManager.removeListener(myDependentBreakpointListener));
      busConnection.subscribe(BulkFileListener.class, new BulkVirtualFileListenerAdapter(new VirtualFileUrlChangeAdapter() {
        @Override
        protected void fileUrlChanged(String oldUrl, String newUrl) {
          for (XLineBreakpointImpl breakpoint : myBreakpoints.keySet()) {
            String url = breakpoint.getFileUrl();
            if (FileUtil.startsWith(url, oldUrl)) {
              breakpoint.setFileUrl(newUrl + url.substring(oldUrl.length()));
            }
          }
        }

        @Override
        public void fileDeleted(VirtualFileEvent event) {
          List<XBreakpoint<?>> toRemove = new SmartList<>();
          for (XLineBreakpointImpl breakpoint : myBreakpoints.keySet()) {
            if (breakpoint.getFileUrl().equals(event.getFile().getUrl())) {
              toRemove.add(breakpoint);
            }
          }
          removeBreakpoints(toRemove);
        }
      }));
    }
    myBreakpointsUpdateQueue = new MergingQueue<>(applicationConcurrency, project, 300, project, Runnable::run);

    // Update breakpoints colors if global color schema was changed
    project.getMessageBus().connect().subscribe(EditorColorsListener.class, new MyEditorColorsListener());
  }

  public void updateBreakpointsUI() {
    if (myProject.isDefault()) return;

    myStartupManager.runAfterOpened((project, uiAccess) -> {
      for (XLineBreakpointImpl<?> breakpoint : myBreakpoints.keySet()) {
        project.getApplication().invokeLater(breakpoint::updateUI, ModalityState.nonModal(), project.getDisposed());
      }
    });
  }

  public void registerBreakpoint(XLineBreakpointImpl breakpoint, boolean initUI) {
    if (initUI) {
      breakpoint.updateUI();
    }
    Document document = breakpoint.getDocument();
    if (document != null) {
      myBreakpoints.put(breakpoint, document);
    }
  }

  public void unregisterBreakpoint(XLineBreakpointImpl breakpoint) {
    RangeHighlighter highlighter = breakpoint.getHighlighter();
    if (highlighter != null) {
      myBreakpoints.remove(breakpoint);
    }
  }

  
  public Collection<XLineBreakpointImpl> getDocumentBreakpoints(Document document) {
    Collection<XLineBreakpointImpl> breakpoints = myBreakpoints.getKeysByValue(document);
    if (breakpoints == null) {
      breakpoints = Collections.emptyList();
    }
    return breakpoints;
  }

  private void updateBreakpoints(Document document) {
    Collection<XLineBreakpointImpl> breakpoints = myBreakpoints.getKeysByValue(document);
    if (breakpoints == null) {
      return;
    }

    IntSet lines = IntSets.newHashSet();
    List<XBreakpoint<?>> toRemove = new SmartList<>();
    for (XLineBreakpointImpl breakpoint : breakpoints) {
      breakpoint.updatePosition();
      if (!breakpoint.isValid() || !lines.add(breakpoint.getLine())) {
        toRemove.add(breakpoint);
      }
    }

    removeBreakpoints(toRemove);
  }

  private void removeBreakpoints(List<? extends XBreakpoint<?>> toRemove) {
    if (toRemove.isEmpty()) {
      return;
    }

    myProject.getApplication().runWriteAction(() -> {
      for (XBreakpoint<?> breakpoint : toRemove) {
        XDebuggerManager.getInstance(myProject).getBreakpointManager().removeBreakpoint(breakpoint);
      }
    });
  }

  public void breakpointChanged(XLineBreakpointImpl breakpoint) {
    if (UIAccess.isUIThread()) {
      breakpoint.updateUI();
    }
    else {
      queueBreakpointUpdate(breakpoint);
    }
  }

  public void queueBreakpointUpdate(XBreakpoint<?> slave) {
    if (slave instanceof XLineBreakpointImpl<?>) {
      queueBreakpointUpdate((XLineBreakpointImpl<?>)slave);
    }
  }

  public void queueBreakpointUpdate(XLineBreakpointImpl<?> breakpoint) {
    myBreakpointsUpdateQueue.queue(() -> breakpoint.updateUI());
  }

  public void queueAllBreakpointsUpdate() {
    myBreakpointsUpdateQueue.queue(() -> {
      for (XLineBreakpointImpl breakpoint : myBreakpoints.keySet()) {
        breakpoint.updateUI();
      }
    });
  }

  private class MyDocumentListener extends DocumentAdapter {
    @Override
    public void documentChanged(DocumentEvent e) {
      Document document = e.getDocument();
      Collection<XLineBreakpointImpl> breakpoints = myBreakpoints.getKeysByValue(document);
      if (breakpoints != null && !breakpoints.isEmpty()) {
        myBreakpointsUpdateQueue.queue(() -> updateBreakpoints(document));
      }
    }
  }

  private boolean myDragDetected = false;

  private class MyEditorMouseMotionListener extends EditorMouseMotionAdapter {
    @Override
    public void mouseDragged(EditorMouseEvent e) {
      myDragDetected = true;
    }
  }

  private class MyEditorMouseListener implements EditorMouseListener {
    @Override
    public void mousePressed(EditorMouseEvent e) {
      myDragDetected = false;
    }

    @Override
    @RequiredUIAccess
    public void mouseClicked(EditorMouseEvent e) {
      Editor editor = e.getEditor();
      if (!(e.getInputDetails() instanceof MouseInputDetails details) ||
        e.isPopupTrigger() ||
        details.withMeta() ||
        details.withCtrl() ||
        details.getButton() != MouseInputDetails.MouseButton.LEFT ||
        editor.getEditorKind() == EditorKind.DIFF ||
        !isInsideClickableGutterArea(e, editor) ||
        ConsoleViewUtil.isConsoleViewEditor(editor) ||
        !isFromMyProject(editor) ||
        (editor.getSelectionModel().hasSelection() && myDragDetected)) {
        return;
      }

      PsiDocumentManager.getInstance(myProject).commitAllDocuments();
      int line = e.getLogicalPosition().line;
      Document document = editor.getDocument();
      VirtualFile file = FileDocumentManager.getInstance().getFile(document);
      if (line >= 0 && line < document.getLineCount() && file != null) {
        ActionManagerEx.getInstanceEx().fireBeforeActionPerformed(IdeActions.ACTION_TOGGLE_LINE_BREAKPOINT, e.getMouseEvent());

        boolean altDown = details.withAlt();
        AsyncResult<XLineBreakpoint> lineBreakpoint =
          XBreakpointUtil.toggleLineBreakpoint(myProject, XSourcePositionImpl.create(file, line), editor, altDown, false);
        lineBreakpoint.doWhenDone(breakpoint -> {
          if (!altDown && details.withShift() && breakpoint != null) {
            breakpoint.setSuspendPolicy(SuspendPolicy.NONE);
            String selection = editor.getSelectionModel().getSelectedText();
            if (selection != null) {
              breakpoint.setLogExpression(selection);
            }
            else {
              breakpoint.setLogMessage(true);
            }
            editBreakpoint(editor, breakpoint);
          }
        });
      }
    }

    @RequiredUIAccess
    private void editBreakpoint(Editor editor, XLineBreakpoint<?> breakpoint) {
      RelativePoint2D point = getBreakpointPosition(editor, breakpoint);
      if (point == null) {
        DebuggerUIImplUtil.showXBreakpointEditorBalloon(myProject, editor.getUIComponent(), null, false, breakpoint);
      }
      else {
        DebuggerUIImplUtil.showXBreakpointEditorBalloon(myProject, point.getUIComponent(), point.getUIPoint(), false, breakpoint);
      }
    }

    private static @Nullable RelativePoint2D getBreakpointPosition(Editor editor, XLineBreakpoint<?> breakpoint) {
      RangeHighlighter highlighter = breakpoint instanceof XLineBreakpointImpl<?> impl ? impl.getHighlighter() : null;
      GutterIconRenderer renderer = highlighter == null ? null : highlighter.getGutterIconRenderer();
      RelativePoint2D center = renderer == null ? null : ((EditorEx)editor).getGutterComponentEx().getIconCenter(renderer);
      // the frontend may not know yet where the icon is, it was added right now
      return center != null ? center : DebuggerUIImplUtil.getPositionForPopup(editor, breakpoint.getLine());
    }

    private boolean isInsideClickableGutterArea(EditorMouseEvent e, Editor editor) {
      if (e.getArea() == EditorMouseEventArea.LINE_NUMBERS_AREA) {
        return UISettings.getInstance().getShowBreakpointsOverLineNumbers();
      }

      return false;
    }
  }

  private boolean isFromMyProject(Editor editor) {
    if (myProject == editor.getProject()) {
      return true;
    }

    for (FileEditor fileEditor : FileEditorManager.getInstance(myProject).getAllEditors()) {
      if (fileEditor instanceof TextEditor && ((TextEditor)fileEditor).getEditor().equals(editor)) {
        return true;
      }
    }
    return false;
  }

  private class MyDependentBreakpointListener implements XDependentBreakpointListener {
    @Override
    public void dependencySet(XBreakpoint<?> slave, XBreakpoint<?> master) {
      queueBreakpointUpdate(slave);
    }

    @Override
    public void dependencyCleared(XBreakpoint<?> breakpoint) {
      queueBreakpointUpdate(breakpoint);
    }
  }

  private class MyEditorColorsListener implements EditorColorsListener {
    @Override
    public void globalSchemeChange(EditorColorsScheme scheme) {
      updateBreakpointsUI();
    }
  }
}
