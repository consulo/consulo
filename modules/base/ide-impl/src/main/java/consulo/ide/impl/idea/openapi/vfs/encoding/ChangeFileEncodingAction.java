/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package consulo.ide.impl.idea.openapi.vfs.encoding;

import consulo.annotation.component.ActionImpl;
import consulo.application.Application;
import consulo.application.dumb.DumbAware;
import consulo.application.impl.internal.IdeaModalityState;
import consulo.codeEditor.Editor;
import consulo.dataContext.DataContext;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.ide.localize.IdeLocalize;
import consulo.logging.Logger;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.project.ProjectLocator;
import consulo.project.ui.wm.WindowManager;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.ListPopup;
import consulo.undoRedo.*;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.io.IOException;
import java.nio.charset.Charset;

/**
 * @author cdr
 */
@ActionImpl(id = "ChangeFileEncodingAction")
public class ChangeFileEncodingAction extends AnAction implements DumbAware, AnActionWithAsyncUpdate {
    private static final Logger LOG = Logger.getInstance(ChangeFileEncodingAction.class);
    
    private final Application myApplication;

    @Inject
    public ChangeFileEncodingAction(Application application) {
        super(ActionLocalize.actionChangefileencodingactionText(), ActionLocalize.actionChangefileencodingactionDescription());
        myApplication = application;
    }

    private boolean checkEnabled(VirtualFile virtualFile) {
        FileDocumentManager documentManager = FileDocumentManager.getInstance();
        Document document = documentManager.getDocument(virtualFile);
        return document != null
            && (EncodingUtil.checkCanConvert(virtualFile) == null || EncodingUtil.checkCanReload(virtualFile, null) == null);
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent e) {
        return ActionSafeReadLock.run(e, p -> {
            // nothing to decide without the lock: the file can be derived from PSI, and the action needs no project
            p.setEnabledAndVisible(true);
        }, p -> {
            VirtualFile myFile = e.getData(VirtualFile.KEY);
            boolean enabled = myFile != null && checkEnabled(myFile);
            p.setEnabled(enabled);
            p.setVisible(myFile != null);
        }).toCoroutine();
    }

    @Override
    @RequiredUIAccess
    public final void actionPerformed(AnActionEvent e) {
        DataContext dataContext = e.getDataContext();

        ListPopup popup = createPopup(dataContext);
        if (popup != null) {
            popup.showInBestPositionFor(dataContext);
        }
    }

    public @Nullable ListPopup createPopup(DataContext dataContext) {
        VirtualFile virtualFile = dataContext.getData(VirtualFile.KEY);
        if (virtualFile == null) {
            return null;
        }
        boolean enabled = checkEnabled(virtualFile);
        if (!enabled) {
            return null;
        }
        Editor editor = dataContext.getData(Editor.KEY);
        FileDocumentManager documentManager = FileDocumentManager.getInstance();
        Document document = documentManager.getDocument(virtualFile);
        if (virtualFile.isDirectory() || document == null) {
            return null;
        }

        byte[] bytes;
        try {
            bytes = VirtualFileUtil.loadBytes(virtualFile);
        }
        catch (IOException e) {
            return null;
        }
        DefaultActionGroup group = createActionGroup(virtualFile, editor, document, bytes);

        return JBPopupFactory.getInstance().createActionGroupPopup(
            getTemplatePresentation().getText(),
            group,
            dataContext,
            JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
            false
        );
    }

    private DefaultActionGroup createActionGroup(
        VirtualFile myFile,
        @Nullable Editor editor,
        Document document,
        byte[] bytes
    ) {
        return new ChooseFileEncodingAction(myFile) {
            @Override
            public void update(AnActionEvent e) {
            }

            
            @Override
            protected DefaultActionGroup createPopupActionGroup(JComponent button) {
                return createCharsetsActionGroup(charset -> "Change encoding to '" + charset.displayName() + "'");
            }

            @Override
            @RequiredUIAccess
            protected void chosen(@Nullable VirtualFile virtualFile, Charset charset) {
                if (virtualFile != null) {
                    changeToAsync(myApplication, document, editor, virtualFile, bytes, charset);
                }
            }
        }.createPopupActionGroup(null);
    }

    /**
     * Sets the encoding of the file. The user is asked first when the content of the file does not fit it.
     */
    @RequiredUIAccess
    private static void changeToAsync(
        Application application,
        Document document,
        @Nullable Editor editor,
        VirtualFile virtualFile,
        byte[] bytes,
        Charset charset
    ) {
        Project project = ProjectLocator.getInstance().guessProjectForFile(virtualFile);
        String text = document.getText();
        EncodingUtil.Magic8 safeToConvert = EncodingUtil.isSafeToConvertTo(virtualFile, text, bytes, charset);
        EncodingUtil.Magic8 safeToReload = EncodingUtil.isSafeToReloadIn(virtualFile, text, bytes, charset);

        if (safeToConvert == EncodingUtil.Magic8.ABSOLUTELY && safeToReload == EncodingUtil.Magic8.ABSOLUTELY) {
            setEncoding(application, project, virtualFile, charset);
            return;
        }

        new IncompatibleEncodingQuestion(virtualFile, charset, safeToReload, safeToConvert)
            .askAsync(project == null ? null : WindowManager.getInstance().getWindow(project))
            .whenCompleteAsync((answer, error) -> {
                if (error != null) {
                    LOG.warn(error);
                }
                else if (virtualFile.isValid() && (project == null || !project.isDisposed())) {
                    changeTo(application, project, document, editor, virtualFile, charset, answer);
                }
            }, UIAccess.current());
    }

    /**
     * Sets an encoding which fits the content of the file, so there is nothing to do with the content.
     */
    @RequiredUIAccess
    static void setEncoding(Application application, @Nullable Project project, VirtualFile virtualFile, Charset charset) {
        Charset oldCharset = virtualFile.getCharset();
        runUndoable(
            application,
            project,
            virtualFile,
            () -> EncodingUtil.setEncoding(project, virtualFile, oldCharset),
            () -> EncodingUtil.setEncoding(project, virtualFile, charset)
        );
    }

    @RequiredUIAccess
    static void changeTo(
        Application application,
        @Nullable Project project,
        Document document,
        @Nullable Editor editor,
        VirtualFile virtualFile,
        Charset charset,
        IncompatibleEncodingQuestion.Answer answer
    ) {
        Charset oldCharset = virtualFile.getCharset();
        switch (answer) {
            case RELOAD -> runUndoable(
                application,
                project,
                virtualFile,
                () -> EncodingUtil.reloadIn(virtualFile, oldCharset, project),
                () -> EncodingUtil.reloadIn(virtualFile, charset, project)
            );
            case CONVERT -> runUndoable(
                application,
                project,
                virtualFile,
                () -> EncodingUtil.saveIn(document, editor, virtualFile, oldCharset, project),
                () -> EncodingUtil.saveIn(document, editor, virtualFile, charset, project)
            );
            case CANCEL -> {
            }
        }
    }

    @RequiredUIAccess
    private static void runUndoable(
        Application application,
        @Nullable Project project,
        VirtualFile virtualFile,
        @RequiredUIAccess Runnable undo,
        @RequiredUIAccess Runnable redo
    ) {
        UndoableAction action = new GlobalUndoableAction(virtualFile) {
            @Override
            public void undo() {
                // invoke later because changing document inside undo/redo is not allowed
                application.invokeLater(undo, IdeaModalityState.nonModal(), (project == null ? application : project).getDisposed());
            }

            @Override
            public void redo() {
                // invoke later because changing document inside undo/redo is not allowed
                application.invokeLater(redo, IdeaModalityState.nonModal(), (project == null ? application : project).getDisposed());
            }
        };

        redo.run();
        CommandProcessor.getInstance().newCommand()
            .project(project)
            .name(IdeLocalize.changeEncodingCommandName(virtualFile.getName()))
            .undoConfirmationPolicy(UndoConfirmationPolicy.REQUEST_CONFIRMATION)
            .run(() -> {
                UndoManager undoManager = project == null ? ApplicationUndoManager.getInstance() : ProjectUndoManager.getInstance(project);
                undoManager.undoableActionPerformed(action);
            });
    }
}
