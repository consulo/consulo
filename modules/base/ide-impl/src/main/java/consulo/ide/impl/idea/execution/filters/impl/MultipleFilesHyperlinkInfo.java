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
package consulo.ide.impl.idea.execution.filters.impl;

import consulo.application.ReadAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.execution.localize.ExecutionLocalize;
import consulo.execution.ui.console.FileHyperlinkInfo;
import consulo.execution.ui.console.HyperlinkInfoBase;
import consulo.execution.ui.console.HyperlinkInfoFactory;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.impl.internal.OpenFileDescriptorImpl;
import consulo.ide.impl.idea.ide.util.gotoByName.GotoFileCellRenderer;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.project.Project;
import consulo.project.ui.wm.WindowManager;
import consulo.ui.UIAccess;
import consulo.ui.ex.RelativePoint;
import consulo.ui.ex.popup.JBPopup;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.util.collection.ContainerUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;

class MultipleFilesHyperlinkInfo extends HyperlinkInfoBase implements FileHyperlinkInfo {
    private final List<? extends VirtualFile> myVirtualFiles;
    private final int myLineNumber;
    private final Project myProject;
    private final HyperlinkInfoFactory.HyperlinkHandler myAction;

    MultipleFilesHyperlinkInfo(List<? extends VirtualFile> virtualFiles, int lineNumber, Project project) {
        this(virtualFiles, lineNumber, project, null);
    }

    MultipleFilesHyperlinkInfo(
        List<? extends VirtualFile> virtualFiles,
        int lineNumber,
        Project project,
        HyperlinkInfoFactory.@Nullable HyperlinkHandler action
    ) {
        myVirtualFiles = virtualFiles;
        myLineNumber = lineNumber;
        myProject = project;
        myAction = action;
    }

    @Override
    public void navigate(Project project, @Nullable RelativePoint hyperlinkLocationPoint) {
        List<PsiFile> currentFiles = new ArrayList<>();
        Editor originalEditor;
        if (hyperlinkLocationPoint != null) {
            DataManager dataManager = DataManager.getInstance();
            DataContext dataContext = dataManager.getDataContext(hyperlinkLocationPoint.getOriginalComponent());
            originalEditor = dataContext.getData(Editor.KEY);
        }
        else {
            originalEditor = null;
        }

        ReadAction.run(() -> {
            for (VirtualFile file : myVirtualFiles) {
                if (!file.isValid()) {
                    continue;
                }

                PsiFile psiFile = PsiManager.getInstance(project).findFile(file);
                if (psiFile != null) {
                    // Sources may be downloaded.
                    if (psiFile.getNavigationElement() instanceof PsiFile navFile) {
                        currentFiles.add(navFile);
                        continue;
                    }
                    currentFiles.add(psiFile);
                }
            }
        });

        if (currentFiles.isEmpty()) {
            return;
        }

        if (currentFiles.size() == 1) {
            open(currentFiles.get(0).getVirtualFile(), originalEditor);
        }
        else {
            JFrame frame = WindowManager.getInstance().getFrame(project);
            int width = frame != null ? frame.getSize().width : 200;
            JBPopup popup = JBPopupFactory.getInstance()
                .createPopupChooserBuilder(currentFiles)
                .setRenderer(new GotoFileCellRenderer(width))
                .setTitle(ExecutionLocalize.popupTitleChooseTargetFile().get())
                .setItemChosenCallback(file -> open(file.getVirtualFile(), originalEditor))
                .createPopup();
            if (hyperlinkLocationPoint != null) {
                popup.show(hyperlinkLocationPoint);
            }
            else {
                popup.showInFocusCenter();
            }
        }
    }

    private void open(VirtualFile file, Editor originalEditor) {
        Document document = FileDocumentManager.getInstance().getDocument(file);
        int offset = 0;
        if (document != null && myLineNumber >= 0 && myLineNumber < document.getLineCount()) {
            offset = document.getLineStartOffset(myLineNumber);
        }
        OpenFileDescriptorImpl descriptor = new OpenFileDescriptorImpl(myProject, file, offset);
        UIAccess uiAccess = myProject.getUIAccess();
        FileEditorManager.getInstance(myProject).openTextEditorAsync(descriptor, true).whenCompleteAsync((editor, error) -> {
            if (error != null || myAction == null || editor == null || myProject.isDisposed() || editor.isDisposed()) {
                return;
            }
            if (editor instanceof EditorEx editorEx) {
                editorEx.setCaretEnabled(false);
                try {
                    myAction.onLinkFollowed(myProject, file, editor, originalEditor);
                }
                finally {
                    editorEx.setCaretEnabled(true);
                }
            }
            else {
                myAction.onLinkFollowed(myProject, file, editor, originalEditor);
            }
        }, uiAccess);
    }

    @Override
    public @Nullable OpenFileDescriptorImpl getDescriptor() {
        VirtualFile file = getPreferredFile();
        return file != null ? new OpenFileDescriptorImpl(myProject, file, myLineNumber, 0) : null;
    }

    private @Nullable VirtualFile getPreferredFile() {
        return ContainerUtil.getFirstItem(myVirtualFiles);
    }
}
