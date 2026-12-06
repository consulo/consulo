/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.ide.impl.idea.ide.actions;

import consulo.annotation.component.ActionImpl;
import consulo.codeEditor.Editor;
import consulo.codeEditor.internal.InternalEditorKeys;
import consulo.externalService.statistic.FeatureUsageTracker;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.TextEditor;
import consulo.language.editor.structureView.StructureViewFactoryEx;
import consulo.language.psi.PsiDocumentManager;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;


@ActionImpl(id = "FileStructurePopup")
public class ViewStructureAction extends DumbAwareAction implements AnActionWithAsyncUpdate {
    public ViewStructureAction() {
        super(ActionLocalize.actionFilestructurepopupText(), ActionLocalize.actionFilestructurepopupDescription());
        setEnabledInModalContext(true);
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        FileEditor fileEditor = e.getData(FileEditor.KEY);
        if (fileEditor == null) {
            return;
        }

        VirtualFile virtualFile = fileEditor.getFile();
        Editor editor = fileEditor instanceof TextEditor textEditor ? textEditor.getEditor() : e.getData(Editor.KEY);
        if (editor != null) {
            PsiDocumentManager.getInstance(project).commitDocument(editor.getDocument());
        }

        FeatureUsageTracker.getInstance().triggerFeatureUsed("navigation.popup.file.structure");

        String title = virtualFile == null ? fileEditor.getName() : virtualFile.getName();
        StructureViewFactoryEx.getInstanceEx(project).showPopup(fileEditor, title);
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent e) {
        return ActionSafeReadLock.run(e, presentation -> {
            Project project = e.getData(Project.KEY);
            presentation.setEnabled(project != null);
        }, presentation -> {
            FileEditor fileEditor = e.getData(FileEditor.KEY);
            Editor editor = fileEditor instanceof TextEditor textEditor ? textEditor.getEditor() : e.getData(Editor.KEY);

            boolean enabled = fileEditor != null
                && !Boolean.TRUE.equals(InternalEditorKeys.SUPPLEMENTARY_KEY.get(editor))
                && fileEditor.getStructureViewBuilder() != null;
            e.getPresentation().setEnabled(enabled);
        }).toCoroutine();
    }
}
