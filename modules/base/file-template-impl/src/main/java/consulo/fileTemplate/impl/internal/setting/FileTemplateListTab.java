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
package consulo.fileTemplate.impl.internal.setting;

import consulo.disposer.Disposable;
import consulo.fileTemplate.FileTemplateUtil;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.project.Project;
import consulo.ui.ListBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * @author Alexey Kudravtsev
 */
final class FileTemplateListTab extends FileTemplateTab {
    private final MutableFlatDataModel<FileTemplateDraft> myModel = FlatDataModel.of(List.of());
    private final ListBox<FileTemplateDraft> myList = ListBox.create(myModel);

    private @Nullable FileTemplateDraft mySelected;
    private boolean myUpdating;

    @RequiredUIAccess
    FileTemplateListTab(
        FileTemplateCategory category,
        Project project,
        EditorBoxBuilderFactory editorBoxBuilderFactory,
        Disposable uiDisposable
    ) {
        super(category, project, editorBoxBuilderFactory);

        myList.setRenderer((presentation, item) -> {
            FileTemplateDraft draft = item.getValue();
            if (draft != null) {
                presentation.withIcon(FileTemplateUtil.getIcon(draft.getTemplate()));
                render(presentation, draft.getTemplate().getName(), draft);
            }
        });
        myList.setSpeedSearchConverter(draft -> draft.getTemplate().getName());
        myList.addValueListener(event -> {
            if (!myUpdating) {
                mySelected = event.getValue();
                selectionChanged();
            }
        });

        initComponent(myList, uiDisposable);
    }

    @RequiredUIAccess
    @Override
    protected void showTemplates() {
        FileTemplateDrafts drafts = getDrafts();
        if (drafts == null) {
            return;
        }

        List<FileTemplateDraft> templates = drafts.get(getCategory());
        FileTemplateDraft selected = mySelected;
        myUpdating = true;
        try {
            myModel.replaceAll(List.copyOf(templates));
        }
        finally {
            myUpdating = false;
        }

        if (selected == null || !templates.contains(selected)) {
            String name = selected == null ? null : selected.getTemplate().getQualifiedName();
            selected = templates.stream()
                .filter(draft -> draft.getTemplate().getQualifiedName().equals(name))
                .findFirst()
                .orElse(templates.isEmpty() ? null : templates.get(0));
        }
        setSelected(selected);
    }

    @Override
    protected @Nullable FileTemplateDraft getSelected() {
        return mySelected;
    }

    @RequiredUIAccess
    @Override
    protected void select(FileTemplateDraft draft) {
        setSelected(draft);
    }

    /**
     * A list which was not shown yet does not tell about its selection, so it is kept here too.
     */
    @RequiredUIAccess
    private void setSelected(@Nullable FileTemplateDraft draft) {
        mySelected = draft;
        myUpdating = true;
        try {
            myList.setValue(draft);
        }
        finally {
            myUpdating = false;
        }
    }

    @RequiredUIAccess
    @Override
    protected void updateSelected() {
        FileTemplateDraft selected = mySelected;
        if (selected == null) {
            return;
        }

        myUpdating = true;
        try {
            myModel.update(selected);
        }
        finally {
            myUpdating = false;
        }
    }

    @RequiredUIAccess
    @Override
    protected void templateRemoved(int index) {
        FileTemplateDrafts drafts = getDrafts();
        List<FileTemplateDraft> templates = drafts == null ? List.of() : drafts.get(getCategory());
        mySelected = templates.isEmpty() ? null : templates.get(Math.min(index, templates.size() - 1));
        showTemplates();
        myList.focus();
    }
}
