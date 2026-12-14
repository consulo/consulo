/*
 * Copyright 2000-2010 JetBrains s.r.o.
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
import consulo.codeEditor.Editor;
import consulo.dataContext.DataContext;
import consulo.document.FileDocumentManager;
import consulo.fileEditor.FileEditorManager;
import consulo.language.editor.util.IdeView;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiNameIdentifierOwner;
import consulo.language.util.ModuleUtilCore;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.module.extension.ModuleExtension;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.project.ProjectPropertiesComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.ui.image.Image;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.lang.ref.SimpleReference;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * @author Eugene.Kudelevsky
 */
public abstract class CreateFromTemplateAction<T extends PsiElement> extends AnAction implements AnActionWithAsyncUpdate {
    protected static final Logger LOG = Logger.getInstance(CreateFromTemplateAction.class);

    @Deprecated
    public CreateFromTemplateAction(String text, String description, Image icon) {
        super(text, description, icon);
    }

    protected CreateFromTemplateAction(LocalizeValue text) {
        super(text);
    }

    protected CreateFromTemplateAction(LocalizeValue text, LocalizeValue description) {
        super(text, description);
    }

    protected CreateFromTemplateAction(LocalizeValue text, LocalizeValue description, @Nullable Image icon) {
        super(text, description, icon);
    }

    @Override
    @RequiredUIAccess
    public final void actionPerformed(AnActionEvent e) {
        IdeView view = e.getData(IdeView.KEY);
        if (view == null) {
            return;
        }

        Project project = e.getData(Project.KEY);

        final PsiDirectory dir = view.getOrChooseDirectory();
        if (dir == null || project == null) {
            return;
        }

        CreateFileFromTemplateDialog.Builder builder = CreateFileFromTemplateDialog.createDialog(project);
        buildDialog(project, dir, builder);

        final SimpleReference<String> selectedTemplateName = SimpleReference.create(null);
        builder.show(getErrorTitle(), getDefaultTemplateName(dir), new CreateFileFromTemplateDialog.FileCreator<T>() {
                @Override
                public T createFile(String name, String templateName) {
                    selectedTemplateName.set(templateName);
                    return CreateFromTemplateAction.this.createFile(name, templateName, dir);
                }

                @Override
                
                public LocalizeValue getActionName(String name, String templateName) {
                    return CreateFromTemplateAction.this.getActionName(dir, name, templateName);
                }
            },
            createdElement -> {
                view.selectElement(createdElement, e.getUIEvent());
                postProcess(createdElement, selectedTemplateName.get(), builder.getCustomProperties());
            }
        );
    }

    @RequiredUIAccess
    protected void postProcess(T createdElement, String templateName, Map<String, String> customProperties) {
    }

    protected abstract @Nullable T createFile(String name, String templateName, PsiDirectory dir);

    protected abstract void buildDialog(Project project, PsiDirectory directory, CreateFileFromTemplateDialog.Builder builder);

    protected @Nullable String getDefaultTemplateName(PsiDirectory dir) {
        String property = getDefaultTemplateProperty();
        return property == null ? null : ProjectPropertiesComponent.getInstance(dir.getProject()).getValue(property);
    }

    protected @Nullable Class<? extends ModuleExtension> getModuleExtensionClass() {
        return null;
    }

    protected @Nullable String getDefaultTemplateProperty() {
        return null;
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent e) {
        return ActionSafeReadLock.run(e, presentation -> {
            // as updateInReadAction: a hidden presentation stays as it is, a disabled one is hidden
            if (!presentation.isVisible()) {
                return;
            }
            if (!presentation.isEnabled() || e.getData(Project.KEY) == null) {
                presentation.setEnabledAndVisible(false);
            }
        }, presentation -> updateInReadAction(e)).toCoroutine();
    }

    @RequiredReadAction
    public void updateInReadAction(AnActionEvent e) {
        if (!e.getPresentation().isVisible()) {
            return;
        }

        e.getPresentation().setEnabledAndVisible(isAvailable(e.getDataContext()) && e.getPresentation().isEnabled());
    }

    @RequiredReadAction
    @SuppressWarnings("unchecked")
    protected boolean isAvailable(DataContext dataContext) {
        Project project = dataContext.getData(Project.KEY);
        IdeView view = dataContext.getData(IdeView.KEY);
        if (project == null || view == null) {
            return false;
        }

        if (view.getDirectories().length != 0) {
            Module module = dataContext.getData(Module.KEY);
            if (module == null) {
                return false;
            }

            Class moduleExtensionClass = getModuleExtensionClass();
            if (moduleExtensionClass != null && ModuleUtilCore.getExtension(module, moduleExtensionClass) == null) {
                return false;
            }

            return true;
        }
        return false;
    }

    
    protected abstract LocalizeValue getActionName(PsiDirectory directory, String newName, String templateName);

    
    protected LocalizeValue getErrorTitle() {
        return CommonLocalize.titleError();
    }

    //todo append $END variable to templates?
    @RequiredReadAction
    public static void moveCaretAfterNameIdentifier(PsiNameIdentifierOwner createdElement) {
        Project project = createdElement.getProject();
        Editor editor = FileEditorManager.getInstance(project).getSelectedTextEditor();
        if (editor != null) {
            VirtualFile virtualFile = createdElement.getContainingFile().getVirtualFile();
            if (virtualFile != null) {
                if (FileDocumentManager.getInstance().getDocument(virtualFile) == editor.getDocument()) {
                    PsiElement nameIdentifier = createdElement.getNameIdentifier();
                    if (nameIdentifier != null) {
                        editor.getCaretModel().moveToOffset(nameIdentifier.getTextRange().getEndOffset());
                    }
                }
            }
        }
    }
}
