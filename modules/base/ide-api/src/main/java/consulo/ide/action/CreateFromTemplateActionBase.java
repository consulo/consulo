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

import consulo.annotation.access.RequiredReadAction;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.fileTemplate.AttributesDefaults;
import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateManager;
import consulo.language.editor.util.IdeView;
import consulo.ide.action.ui.CreateFromTemplateDialog;
import consulo.ide.util.BackgroundRead;
import consulo.ide.util.DirectoryChooserUtil;
import consulo.language.editor.template.EditorFileTemplateUtil;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.image.Image;
import consulo.util.lang.ControlFlowException;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

public abstract class CreateFromTemplateActionBase extends AnAction {
    private static final Logger LOG = Logger.getInstance(CreateFromTemplateActionBase.class);

    public CreateFromTemplateActionBase(LocalizeValue title, LocalizeValue description, @Nullable Image icon) {
        super(title, description, icon);
    }

    @RequiredUIAccess
    @Override
    public final void actionPerformed(AnActionEvent e) {
        IdeView view = e.getData(IdeView.KEY);
        if (view == null) {
            return;
        }

        // it is asked again after the dialogs are answered
        DataContext dataContext = DataManager.getInstance().createAsyncDataContext(e.getDataContext());

        getTargetDirectoryAsync(dataContext, view)
            .thenCompose(directory -> createAsync(e, dataContext, view, directory))
            .whenComplete((ignored, error) -> {
                if (error != null && !ControlFlowException.isControlFlow(error)) {
                    LOG.error(error);
                }
            });
    }

    @RequiredUIAccess
    private CompletableFuture<@Nullable Void> createAsync(
        AnActionEvent e,
        DataContext dataContext,
        IdeView view,
        @Nullable PsiDirectory directory
    ) {
        if (directory == null) {
            return CompletableFuture.completedFuture(null);
        }
        return getTemplateAsync(directory.getProject(), directory)
            .thenCompose(template -> createAsync(e, dataContext, view, directory, template));
    }

    @RequiredUIAccess
    private CompletableFuture<@Nullable Void> createAsync(
        AnActionEvent e,
        DataContext dataContext,
        IdeView view,
        PsiDirectory directory,
        FileTemplate template
    ) {
        AnAction action = getReplacedAction(template);
        if (action != null) {
            action.actionPerformed(e);
            return CompletableFuture.completedFuture(null);
        }

        Project project = directory.getProject();
        FileTemplateManager.getInstance(project).addRecentName(template.getName());
        return BackgroundRead.compute(project, () -> getAttributesDefaults(dataContext))
            .thenCompose(defaults -> CreateFromTemplateDialog.createAsync(
                directory,
                template,
                defaults,
                defaults == null ? null : defaults.getDefaultProperties()
            ))
            .thenAccept(result -> {
                PsiElement createdElement = result.element();
                elementCreated(createdElement, result.enteredAttributes());
                view.selectElement(createdElement, e.getUIEvent());
                if (template.isLiveTemplateEnabled() && createdElement instanceof PsiFile file) {
                    Map<String, String> defaultValues = getLiveTemplateDefaults(dataContext, file);
                    startLiveTemplate(file, defaultValues == null ? Map.of() : defaultValues);
                }
            });
    }

    public static void startLiveTemplate(PsiFile file) {
        EditorFileTemplateUtil.startLiveTemplate(file, Map.of());
    }

    public static void startLiveTemplate(PsiFile file, Map<String, String> defaultValues) {
        EditorFileTemplateUtil.startLiveTemplate(file, defaultValues);
    }

    /**
     * @return completed on the UI thread, with {@code null} when there is no directory to create the file in
     */
    @RequiredUIAccess
    protected CompletableFuture<@Nullable PsiDirectory> getTargetDirectoryAsync(DataContext dataContext, IdeView view) {
        return DirectoryChooserUtil.getOrChooseDirectoryAsync(view);
    }

    /**
     * @return completed on the UI thread, exceptionally when the user was asked and has cancelled it
     */
    @RequiredUIAccess
    protected abstract CompletableFuture<FileTemplate> getTemplateAsync(Project project, PsiDirectory dir);

    protected @Nullable AnAction getReplacedAction(FileTemplate selectedTemplate) {
        return null;
    }

    /**
     * Called in the background.
     */
    @RequiredReadAction
    protected @Nullable AttributesDefaults getAttributesDefaults(DataContext dataContext) {
        return null;
    }

    /**
     * @param enteredAttributes what the user entered in the dialog, by the name of the attribute
     */
    @RequiredUIAccess
    protected void elementCreated(PsiElement createdElement, Map<String, String> enteredAttributes) {
    }

    protected @Nullable Map<String, String> getLiveTemplateDefaults(DataContext dataContext, PsiFile file) {
        return null;
    }
}
