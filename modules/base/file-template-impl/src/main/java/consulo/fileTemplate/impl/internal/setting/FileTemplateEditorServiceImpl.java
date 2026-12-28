/*
 * Copyright 2013-2026 consulo.io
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
package consulo.fileTemplate.impl.internal.setting;

import consulo.annotation.component.ServiceImpl;
import consulo.disposer.Disposable;
import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateEditorService;
import consulo.fileTemplate.FileTemplateManager;
import consulo.fileTemplate.impl.internal.FileTemplateBase;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.Dialog;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * @author VISTALL
 * @since 2026-12-28
 */
@Singleton
@ServiceImpl
public class FileTemplateEditorServiceImpl implements FileTemplateEditorService {
    private final class Descriptor extends DialogDescriptor {
        private final FileTemplateDraft myDraft;

        private Descriptor(FileTemplateDraft draft) {
            super(IdeLocalize.titleEditFileTemplate());
            myDraft = draft;
        }

        @Override
        public WidthAndHeight getInitialSize() {
            return WidthAndHeight.ofFont(60, 45);
        }

        @RequiredUIAccess
        @Override
        public Component createCenterComponent(Disposable uiDisposable) {
            FileTemplateEditorPanel panel = new FileTemplateEditorPanel(myProject, myEditorBoxBuilderFactory, () -> {
            });
            panel.show(myDraft, null);
            return panel.getComponent();
        }
    }

    private final Project myProject;
    private final FileTemplateManager myManager;
    private final DialogService myDialogService;
    private final EditorBoxBuilderFactory myEditorBoxBuilderFactory;

    @Inject
    public FileTemplateEditorServiceImpl(
        Project project,
        FileTemplateManager manager,
        DialogService dialogService,
        EditorBoxBuilderFactory editorBoxBuilderFactory
    ) {
        myProject = project;
        myManager = manager;
        myDialogService = dialogService;
        myEditorBoxBuilderFactory = editorBoxBuilderFactory;
    }

    @RequiredUIAccess
    @Override
    public CompletableFuture<?> editAsync(FileTemplate template, @Nullable Component parent) {
        FileTemplateDraft draft = FileTemplateDraft.of((FileTemplateBase) template);
        Descriptor descriptor = new Descriptor(draft);
        Dialog dialog = parent == null ? myDialogService.build(myProject, descriptor) : myDialogService.build(parent, descriptor);
        return dialog.showAsync().thenAccept(value -> {
            if (!draft.isModified()) {
                return;
            }

            FileTemplateBase edited = draft.getTemplate();
            template.setText(edited.getText());
            template.setReformatCode(edited.isReformatCode());
            template.setLiveTemplateEnabled(edited.isLiveTemplateEnabled());
            myManager.saveAllTemplates();
        });
    }
}
