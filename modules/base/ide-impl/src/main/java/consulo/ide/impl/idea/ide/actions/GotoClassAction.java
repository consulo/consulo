// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.idea.ide.actions;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ActionImpl;
import consulo.application.Application;
import consulo.application.dumb.DumbAware;
import consulo.application.util.matcher.MinusculeMatcher;
import consulo.application.util.matcher.NameUtil;
import consulo.dataContext.DataContext;
import consulo.disposer.Disposer;
import consulo.externalService.statistic.FeatureUsageTracker;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.impl.internal.OpenFileDescriptorImpl;
import consulo.fileEditor.structureView.StructureView;
import consulo.fileEditor.structureView.StructureViewBuilder;
import consulo.fileEditor.structureView.StructureViewFactory;
import consulo.fileEditor.structureView.StructureViewTreeElement;
import consulo.fileEditor.structureView.tree.TreeElement;
import consulo.ide.impl.idea.ide.actions.searcheverywhere.ClassSearchEverywhereContributor;
import consulo.ide.impl.idea.ide.util.gotoByName.*;
import consulo.ide.impl.idea.openapi.ui.playback.commands.ActionCommand;
import consulo.ide.navigation.GotoClassOrTypeContributor;
import consulo.language.Language;
import consulo.language.editor.structureView.PsiStructureViewFactory;
import consulo.language.editor.ui.PopupNavigationUtil;
import consulo.language.navigation.AnonymousElementProvider;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiUtilCore;
import consulo.language.psi.util.EditSourceUtil;
import consulo.localize.LocalizeValue;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationItem;
import consulo.ide.localize.IdeLocalize;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;
import consulo.ui.ex.awt.UIExAWTDataKey;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.awt.*;
import java.awt.event.InputEvent;
import java.util.ArrayList;
import java.util.List;

@ActionImpl(id = "GotoClass")
public class GotoClassAction extends SearchEverywhereBaseAction implements DumbAware {
    public GotoClassAction() {
        //we need to change the template presentation to show the proper text for the action in Settings | Keymap
        super(
            LocalizeValue.localizeTODO(GotoClassPresentationUpdater.getActionTitle()).appendEllipsis(),
            IdeLocalize.goToClassActionDescription(StringUtil.join(
                GotoClassPresentationUpdater.getElementKinds(),
                "/"
            ))
        );
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getData(Project.KEY);
        if (project == null) {
            return;
        }

        boolean dumb = DumbService.isDumb(project);
        if (!dumb || new ClassSearchEverywhereContributor(project, null).isDumbAware()) {
            showInSearchEverywherePopup(ClassSearchEverywhereContributor.class.getSimpleName(), e, true, true);
        }
        else {
            invokeGoToFile(project, e);
        }
    }


    @RequiredReadAction
    public static @Nullable Navigatable findMember(String memberPattern, String fullPattern, PsiElement psiElement, VirtualFile file) {
        StructureViewBuilder builder = PsiStructureViewFactory.createBuilderForFile(psiElement.getContainingFile());
        FileEditor[] editors = FileEditorManager.getInstance(psiElement.getProject()).getEditors(file);
        if (builder == null || editors.length == 0) {
            return null;
        }

        Project project = psiElement.getProject();
        StructureView view = builder.createStructureView(StructureViewFactory.getInstance(project), editors[0], project);
        try {
            StructureViewTreeElement element = findElement(view.getTreeModel().getRoot(), psiElement, 4);
            if (element == null) {
                return null;
            }

            MinusculeMatcher matcher = NameUtil.buildMatcher(memberPattern).build();
            int max = Integer.MIN_VALUE;
            Object target = null;
            for (TreeElement treeElement : element.getChildren()) {
                if (treeElement instanceof StructureViewTreeElement structureViewTreeElement) {
                    Object value = structureViewTreeElement.getValue();
                    if (value instanceof PsiElement valueElement && value instanceof Navigatable valueNavigatable
                        && fullPattern.equals(CopyReferenceAction.elementToFqn(valueElement))) {
                        return valueNavigatable;
                    }

                    LocalizeValue presentableText = structureViewTreeElement.getPresentation().getPresentableText();
                    if (presentableText.isNotEmpty()) {
                        int degree = matcher.matchingDegree(presentableText.get());
                        if (degree > max) {
                            max = degree;
                            target = structureViewTreeElement.getValue();
                        }
                    }
                }
            }
            return target instanceof Navigatable navigatable ? navigatable : null;
        }
        finally {
            Disposer.dispose(view);
        }
    }

    private static @Nullable StructureViewTreeElement findElement(StructureViewTreeElement node, PsiElement element, int hopes) {
        Object value = node.getValue();
        if (value instanceof PsiElement psiElement) {
            if (psiElement.isEquivalentTo(element)) {
                return node;
            }
            if (hopes != 0) {
                for (TreeElement child : node.getChildren()) {
                    if (child instanceof StructureViewTreeElement treeElement) {
                        StructureViewTreeElement e = findElement(treeElement, element, hopes - 1);
                        if (e != null) {
                            return e;
                        }
                    }
                }
            }
        }
        return null;
    }


    
    public static PsiElement getElement(PsiElement element, String path) {
        String[] classes = path.split("\\$");
        List<Integer> indexes = new ArrayList<>();
        for (String cls : classes) {
            if (cls.isEmpty()) {
                continue;
            }
            try {
                indexes.add(Integer.parseInt(cls) - 1);
            }
            catch (Exception e) {
                return element;
            }
        }
        PsiElement current = element;
        for (int index : indexes) {
            PsiElement[] anonymousClasses = getAnonymousClasses(current);
            if (index >= 0 && index < anonymousClasses.length) {
                current = anonymousClasses[index];
            }
            else {
                return current;
            }
        }
        return current;
    }

    
    private static PsiElement[] getAnonymousClasses(PsiElement element) {
        return element.getApplication().getExtensionPoint(AnonymousElementProvider.class).computeSafeIfAny(
            provider -> {
                PsiElement[] elems = provider.getAnonymousElements(element);
                return elems != null && elems.length > 0 ? elems : null;
            },
            PsiElement.EMPTY_ARRAY
        );
    }

    @Override
    protected boolean hasContributors(DataContext dataContext) {
        return Application.get().getExtensionPoint(GotoClassOrTypeContributor.class).hasAnyExtensions();
    }
}
