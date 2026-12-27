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
package consulo.ide.impl.idea.codeInsight.actions;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ActionImpl;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorKeys;
import consulo.language.codeStyle.FormattingModelBuilder;
import consulo.language.codeStyle.impl.internal.service.CoreFormattingService;
import consulo.language.codeStyle.impl.internal.service.FormattingServiceUtil;
import consulo.language.codeStyle.service.FormattingService;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.ui.ex.dialog.DialogService;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import jakarta.inject.Inject;

@ActionImpl(id = "ShowReformatFileDialog")
public class ShowReformatFileDialog extends DumbAwareAction implements AnActionWithAsyncUpdate {
    private final DialogService myDialogService;

    @Inject
    public ShowReformatFileDialog(DialogService dialogService) {
        super(ActionLocalize.actionShowreformatfiledialogText());
        myDialogService = dialogService;
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent e) {
        return ActionSafeReadLock.run(e, null, presentation -> {
            Project project = e.getData(Project.KEY);
            Editor editor = e.getData(EditorKeys.EDITOR_SNAPSHOT);
            if (project == null || editor == null) {
                presentation.setEnabled(false);
                return;
            }

            presentation.setEnabled(canFormat(project, editor));
        }).toCoroutine();
    }

    @RequiredReadAction
    private static boolean canFormat(Project project, Editor editor) {
        PsiFile file = PsiDocumentManager.getInstance(project).getPsiFile(editor.getDocument());
        if (file == null || file.getVirtualFile() == null) {
            return false;
        }

        FormattingService service = FormattingServiceUtil.findService(file, true, true);
        return !(service instanceof CoreFormattingService) || FormattingModelBuilder.forContext(file) != null;
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        Editor editor = e.getRequiredData(Editor.KEY);

        PsiFile file = PsiDocumentManager.getInstance(project).getPsiFile(editor.getDocument());
        if (file == null || file.getVirtualFile() == null) {
            return;
        }

        boolean hasSelection = editor.getSelectionModel().hasSelection();
        ReadLock.apply((in) -> new LayoutCodeDialogDescriptor(file, hasSelection))
            .toCoroutine()
            .then(UIAction.apply((descriptor, continuation) -> {
                UIAccess uiAccess = UIAccess.current();
                myDialogService.build(project, descriptor)
                    .showAsync()
                    .whenCompleteAsync((value, error) -> {
                        if (value != null && !editor.isDisposed()) {
                            new FileInEditorProcessor(file, editor, descriptor.saveOptions()).processCode();
                        }
                    }, uiAccess);
                return null;
            }))
            .runAsync(CoroutineScope.of(project.coroutineContext()), null);
    }
}
