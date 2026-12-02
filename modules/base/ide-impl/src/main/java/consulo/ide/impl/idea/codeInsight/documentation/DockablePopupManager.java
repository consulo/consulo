// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.idea.codeInsight.documentation;

import consulo.application.ApplicationPropertiesComponent;

import consulo.annotation.DeprecationInfo;
import consulo.application.AllIcons;
import consulo.codeEditor.Editor;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.editor.inject.InjectedEditorManager;
import consulo.language.editor.util.PsiUtilBase;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.project.ui.internal.ToolWindowManagerEx;
import consulo.project.ui.wm.WindowManager;
import consulo.ui.Rectangle2D;
import consulo.ui.ex.action.*;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.awt.internal.IdeEventQueueProxy;
import consulo.ui.ex.awt.update.UiNotifyConnector;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.content.ContentFactory;
import consulo.ui.ex.content.ContentManager;
import consulo.ui.ex.content.event.ContentManagerAdapter;
import consulo.ui.ex.content.event.ContentManagerEvent;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.ex.toolWindow.ToolWindowAnchor;
import consulo.ui.ex.toolWindow.ToolWindowType;
import consulo.ui.ex.update.Activatable;
import org.jspecify.annotations.Nullable;

import javax.swing.*;

@Deprecated
@DeprecationInfo("Documentation no longer uses it - see DocumentationManager. Kept until the bytecode viewer of consulo-java is ported")
public abstract class DockablePopupManager<T extends JComponent & Disposable> {
    protected ToolWindow myToolWindow;
    private Runnable myAutoUpdateRequest;
    
    protected final Project myProject;

    public DockablePopupManager(Project project) {
        myProject = project;
    }

    protected abstract String getShowInToolWindowProperty();

    protected abstract String getAutoUpdateEnabledProperty();

    protected boolean getAutoUpdateDefault() {
        return false;
    }

    protected abstract String getAutoUpdateTitle();

    protected abstract String getRestorePopupDescription();

    protected abstract String getAutoUpdateDescription();

    protected abstract T createComponent();

    protected abstract void doUpdateComponent(PsiElement element, PsiElement originalElement, T component);

    protected void doUpdateComponent(Editor editor, PsiFile psiFile, boolean requestFocus) {
        doUpdateComponent(editor, psiFile);
    }

    protected abstract void doUpdateComponent(Editor editor, PsiFile psiFile);

    protected abstract void doUpdateComponent(PsiElement element);

    protected abstract String getTitle(PsiElement element);

    protected abstract String getToolwindowId();

    public Content recreateToolWindow(PsiElement element, PsiElement originalElement) {
        if (myToolWindow == null) {
            createToolWindow(element, originalElement);
            return null;
        }

        Content content = myToolWindow.getContentManager().getSelectedContent();
        if (content == null || !myToolWindow.isVisible()) {
            restorePopupBehavior();
            createToolWindow(element, originalElement);
            return null;
        }
        return content;
    }

    public void createToolWindow(PsiElement element, PsiElement originalElement) {
        assert myToolWindow == null;

        T component = createComponent();

        ToolWindowManagerEx toolWindowManagerEx = ToolWindowManagerEx.getInstanceEx(myProject);
        ToolWindow toolWindow = toolWindowManagerEx.getToolWindow(getToolwindowId());
        myToolWindow =
            toolWindow == null ? toolWindowManagerEx.registerToolWindow(
                getToolwindowId(),
                true,
                ToolWindowAnchor.RIGHT,
                myProject
            ) : toolWindow;
        myToolWindow.setIcon(AllIcons.Toolwindows.Documentation);

        myToolWindow.setAvailable(true, null);
        myToolWindow.setToHideOnEmptyContent(false);

        setToolwindowDefaultState();

        installComponentActions(myToolWindow, component);

        ContentManager contentManager = myToolWindow.getContentManager();
        ContentFactory contentFactory = ContentFactory.getInstance();
        Content content = contentFactory.createContent(component, getTitle(element), false);
        contentManager.addContent(content);

        contentManager.addContentManagerListener(new ContentManagerAdapter() {
            @Override
            public void contentRemoved(ContentManagerEvent event) {
                restorePopupBehavior();
            }
        });

        new UiNotifyConnector(component, new Activatable() {
            @Override
            public void showNotify() {
                restartAutoUpdate(ApplicationPropertiesComponent.getInstance().getBoolean(getAutoUpdateEnabledProperty(), getAutoUpdateDefault()));
            }

            @Override
            public void hideNotify() {
                restartAutoUpdate(false);
            }
        });

        myToolWindow.show(null);
        ApplicationPropertiesComponent.getInstance().setValue(getShowInToolWindowProperty(), Boolean.TRUE.toString());
        restartAutoUpdate(ApplicationPropertiesComponent.getInstance().getBoolean(getAutoUpdateEnabledProperty(), true));
        doUpdateComponent(element, originalElement, component);
    }

    protected void installComponentActions(ToolWindow toolWindow, T component) {
        myToolWindow.setAdditionalGearActions(new DefaultActionGroup(createActions()));
    }

    protected void setToolwindowDefaultState() {
        Rectangle2D rectangle = WindowManager.getInstance().getIdeFrame(myProject).suggestChildFrameBounds();
        myToolWindow.setDefaultState(ToolWindowAnchor.RIGHT, ToolWindowType.FLOATING, rectangle);
    }

    protected AnAction[] createActions() {
        ToggleAction toggleAutoUpdateAction =
            new ToggleAction(getAutoUpdateTitle(), getAutoUpdateDescription(), AllIcons.General.AutoscrollFromSource) {
                @Override
                public boolean isSelected(AnActionEvent e) {
                    return ApplicationPropertiesComponent.getInstance().getBoolean(getAutoUpdateEnabledProperty(), getAutoUpdateDefault());
                }

                @Override
                public void setSelected(AnActionEvent e, boolean state) {
                    ApplicationPropertiesComponent.getInstance().setValue(getAutoUpdateEnabledProperty(), state, getAutoUpdateDefault());
                    restartAutoUpdate(state);
                }
            };
        return new AnAction[]{createRestorePopupAction(), toggleAutoUpdateAction};
    }

    
    protected AnAction createRestorePopupAction() {
        return new DumbAwareAction("Open as Popup", getRestorePopupDescription(), null) {
            @Override
            public void actionPerformed(AnActionEvent e) {
                restorePopupBehavior();
            }
        };
    }

    public void restartAutoUpdate(boolean state) {
        if (state && myToolWindow != null) {
            if (myAutoUpdateRequest == null) {
                myAutoUpdateRequest = this::updateComponent;

                UIUtil.invokeLaterIfNeeded(() -> IdeEventQueueProxy.getInstance().addIdleListener(myAutoUpdateRequest, 500));
            }
        }
        else {
            if (myAutoUpdateRequest != null) {
                IdeEventQueueProxy.getInstance().removeIdleListener(myAutoUpdateRequest);
                myAutoUpdateRequest = null;
            }
        }
    }

    public void updateComponent() {
        updateComponent(false);
    }

    public void updateComponent(boolean requestFocus) {
        if (myProject.isDisposed()) {
            return;
        }

        DataManager.getInstance().getDataContextFromFocusAsync().onSuccess(dataContext -> {
            if (!myProject.isOpen()) {
                return;
            }
            updateComponentInner(dataContext, requestFocus);
        });
    }

    private void updateComponentInner(DataContext dataContext, boolean requestFocus) {
        if (dataContext.getData(Project.KEY) != myProject) {
            return;
        }

        Editor editor = dataContext.getData(Editor.KEY);
        if (editor == null) {
            PsiElement element = dataContext.getData(PsiElement.KEY);
            if (element != null) {
                doUpdateComponent(element);
            }
            return;
        }

        PsiDocumentManager.getInstance(myProject).performLaterWhenAllCommitted(() -> {
            if (editor.isDisposed()) {
                return;
            }

            PsiFile file = PsiUtilBase.getPsiFileInEditor(editor, myProject);
            Editor injectedEditor = InjectedEditorManager.getInstance(myProject).getEditorForInjectedLanguageNoCommit(editor, file);
            PsiFile injectedFile = injectedEditor != null ? PsiUtilBase.getPsiFileInEditor(injectedEditor, myProject) : null;
            if (injectedFile != null) {
                doUpdateComponent(injectedEditor, injectedFile, requestFocus);
            }
            else if (file != null) {
                doUpdateComponent(editor, file, requestFocus);
            }
        });
    }

    public void restorePopupBehavior() {
        if (myToolWindow != null) {
            ApplicationPropertiesComponent.getInstance().setValue(getShowInToolWindowProperty(), Boolean.FALSE.toString());
            ToolWindowManagerEx toolWindowManagerEx = ToolWindowManagerEx.getInstanceEx(myProject);
            toolWindowManagerEx.hideToolWindow(getToolwindowId(), false);
            toolWindowManagerEx.unregisterToolWindow(getToolwindowId());
            Disposer.dispose(myToolWindow.getContentManager());
            myToolWindow = null;
            restartAutoUpdate(false);
        }
    }

    public boolean hasActiveDockedDocWindow() {
        return myToolWindow != null && myToolWindow.isVisible();
    }

    public @Nullable ToolWindow getToolWindow() {
        return myToolWindow;
    }

    
    public Project getProject() {
        return myProject;
    }
}
