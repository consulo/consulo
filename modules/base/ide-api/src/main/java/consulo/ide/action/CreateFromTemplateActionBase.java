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
package consulo.ide.action;

import consulo.dataContext.DataContext;
import consulo.fileTemplate.AttributesDefaults;
import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateManager;
import consulo.language.editor.util.IdeView;
import consulo.ide.action.ui.CreateFromTemplateDialog;
import consulo.ide.util.DirectoryChooserUtil;
import consulo.language.editor.template.EditorFileTemplateUtil;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.LegacyAnAction;
import consulo.ui.image.Image;
import consulo.util.lang.ObjectUtil;

import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.Map;

public abstract class CreateFromTemplateActionBase extends AnAction {
    public CreateFromTemplateActionBase(LocalizeValue title, LocalizeValue description, Image icon) {
        super(title, description, icon);
    }

    @RequiredUIAccess
    @Override
    public final void actionPerformed(AnActionEvent e) {
        DataContext dataContext = e.getDataContext();
        IdeView view = dataContext.getData(IdeView.KEY);
        if (view == null) {
            return;
        }
        PsiDirectory dir = getTargetDirectory(dataContext, view);
        if (dir == null) {
            return;
        }
        Project project = dir.getProject();

        FileTemplate selectedTemplate = getTemplate(project, dir);
        if (selectedTemplate != null) {
            AnAction action = getReplacedAction(selectedTemplate);
            if (action != null) {
                action.actionPerformed(e);
            }
            else {
                FileTemplateManager.getInstance(project).addRecentName(selectedTemplate.getName());
                AttributesDefaults defaults = getAttributesDefaults(dataContext);
                Map<String, Object> properties = defaults != null ? defaults.getDefaultProperties() : null;
                CreateFromTemplateDialog dialog = new CreateFromTemplateDialog(dir, selectedTemplate, defaults, properties);
                PsiElement createdElement = dialog.create();
                if (createdElement != null) {
                    elementCreated(dialog, createdElement);
                    view.selectElement(createdElement, e.getUIEvent());
                    if (selectedTemplate.isLiveTemplateEnabled() && createdElement instanceof PsiFile) {
                        Map<String, String> defaultValues = getLiveTemplateDefaults(dataContext, ((PsiFile) createdElement));
                        startLiveTemplate((PsiFile) createdElement, ObjectUtil.notNull(defaultValues, Collections.emptyMap()));
                    }
                }
            }
        }
    }

    public static void startLiveTemplate(PsiFile file) {
        EditorFileTemplateUtil.startLiveTemplate(file, Map.of());
    }

    public static void startLiveTemplate(PsiFile file, Map<String, String> defaultValues) {
        EditorFileTemplateUtil.startLiveTemplate(file, defaultValues);
    }

    protected @Nullable PsiDirectory getTargetDirectory(DataContext dataContext, IdeView view) {
        return DirectoryChooserUtil.getOrChooseDirectory(view);
    }

    protected abstract FileTemplate getTemplate(Project project, PsiDirectory dir);

    protected @Nullable AnAction getReplacedAction(FileTemplate selectedTemplate) {
        return null;
    }

    protected @Nullable AttributesDefaults getAttributesDefaults(DataContext dataContext) {
        return null;
    }

    protected void elementCreated(CreateFromTemplateDialog dialog, PsiElement createdElement) {
    }

    protected @Nullable Map<String, String> getLiveTemplateDefaults(DataContext dataContext, PsiFile file) {
        return null;
    }
}