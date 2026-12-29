/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.ide.impl.idea.ide.fileTemplates.actions;

import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateUtil;
import consulo.ide.action.CreateFromTemplateActionBase;
import consulo.language.psi.PsiDirectory;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.util.concurrent.coroutine.Coroutine;

import java.util.concurrent.CompletableFuture;

public class CreateFromTemplateAction extends CreateFromTemplateActionBase implements AnActionWithAsyncUpdate {
    private final FileTemplate myTemplate;

    public CreateFromTemplateAction(FileTemplate template) {
        super(LocalizeValue.ofNullable(template.getName()), LocalizeValue.empty(), FileTemplateUtil.getIcon(template));
        myTemplate = template;
    }

    @Override
    @RequiredUIAccess
    protected CompletableFuture<FileTemplate> getTemplateAsync(Project project, PsiDirectory dir) {
        return CompletableFuture.completedFuture(myTemplate);
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent e) {
        return ActionSafeReadLock.run(e, presentation -> {
            presentation.setEnabledAndVisible(e.hasData(Project.KEY));
        }, presentation -> {
            boolean isEnabled = CreateFromTemplateGroup.canCreateFromTemplate(e, myTemplate);
            presentation.setEnabledAndVisible(isEnabled);
        }).toCoroutine();
    }
}
