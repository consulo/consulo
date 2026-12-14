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
package consulo.ide.impl.find;

import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigateOptions;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.content.scope.SearchScope;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.fileEditor.FileEditor;
import consulo.find.FindManager;
import consulo.find.FindUsagesHandler;
import consulo.find.FindUsagesOptions;
import consulo.find.localize.FindLocalize;
import consulo.ide.impl.idea.codeInsight.highlighting.HighlightUsagesHandler;
import consulo.ide.impl.idea.find.findUsages.FindUsagesManager;
import consulo.ide.impl.idea.find.impl.FindManagerImpl;
import consulo.language.findUsage.DescriptiveNameUtil;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.*;
import consulo.language.psi.meta.PsiMetaOwner;
import consulo.language.psi.meta.PsiPresentableMetaData;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.localize.LocalizeValue;
import consulo.navigation.ItemPresentation;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationItem;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.KeyboardShortcut;
import consulo.ui.image.Image;
import consulo.usage.*;
import consulo.usage.localize.UsageLocalize;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFilePresentation;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;

/**
 * @author max
 */
public class PsiElement2UsageTargetAdapter implements PsiElementUsageTarget, UiDataProvider, PsiElementNavigationItem, ItemPresentation, ConfigurableUsageTarget {
    private final SmartPsiElementPointer myPointer;
    
    protected final FindUsagesOptions myOptions;

    private LocalizeValue myPresentableText = LocalizeValue.empty();
    private Image myIcon;

    public PsiElement2UsageTargetAdapter(PsiElement element, FindUsagesOptions options) {
        myOptions = options;
        myPointer = SmartPointerManager.getInstance(element.getProject()).createSmartPsiElementPointer(element);

        if (!(element instanceof NavigationItem)) {
            throw new IllegalArgumentException("Element is not a navigation item: " + element);
        }
        update(element);
    }

    @RequiredReadAction
    public PsiElement2UsageTargetAdapter(PsiElement element) {
        this(element, new FindUsagesOptions(element.getProject()));
    }

    @Override
    @RequiredReadAction
    public @Nullable String getName() {
        PsiElement element = getElement();
        return element instanceof NavigationItem navigationItem ? navigationItem.getName() : null;
    }

    @Override
    public ItemPresentation getPresentation() {
        return this;
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.navigationTo(request -> {
            PsiElement element = getElement();
            if (element instanceof Navigatable navigatable && navigatable.calcNavigateOptions().canNavigate()) {
                return navigatable;
            }
            return null;
        });
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        PsiElement element = getElement();
        return element instanceof Navigatable navigatable ? navigatable.calcNavigateOptions() : NavigateOptions.NONE;
    }

    @Override
    @RequiredReadAction
    public PsiElement getTargetElement() {
        return getElement();
    }

    @Override
    public String toString() {
        return getPresentableText().get();
    }

    @Override
    @RequiredUIAccess
    public void findUsages() {
        PsiElement element = getElement();
        if (element == null) {
            return;
        }
        ((FindManagerImpl)FindManager.getInstance(element.getProject())).getFindUsagesManager()
            .startFindUsages(element, myOptions, null, null);
    }

    @Override
    @RequiredReadAction
    public PsiElement getElement() {
        return myPointer.getElement();
    }

    @Override
    @RequiredUIAccess
    public void findUsagesInEditor(FileEditor editor) {
        PsiElement element = getElement();
        FindManager.getInstance(element.getProject()).findUsagesInEditor(element, editor);
    }

    @Override
    @RequiredUIAccess
    public void highlightUsages(PsiFile file, Editor editor, boolean clearHighlights) {
        PsiElement target = getElement();

        if (file instanceof PsiCompiledFile compiledFile) {
            file = compiledFile.getDecompiledPsiFile();
        }

        Project project = target.getProject();
        FindUsagesManager findUsagesManager = ((FindManagerImpl)FindManager.getInstance(project)).getFindUsagesManager();
        FindUsagesHandler handler = findUsagesManager.getFindUsagesHandler(target, true);

        // in case of injected file, use host file to highlight all occurrences of the target in each injected file
        PsiFile context = InjectedLanguageManager.getInstance(project).getTopLevelFile(file);
        SearchScope searchScope = new LocalSearchScope(context);
        Collection<PsiReference> refs = handler == null
            ? ReferencesSearch.search(target, searchScope, false).findAll()
            : handler.findReferencesToHighlight(target, searchScope);

        new HighlightUsagesHandler.DoHighlightRunnable(new ArrayList<>(refs), project, target, editor, context, clearHighlights).run();
    }

    @Override
    @RequiredReadAction
    public boolean isValid() {
        return getElement() != null;
    }

    @Override
    @RequiredReadAction
    public boolean isReadOnly() {
        return isValid() && !getElement().isWritable();
    }

    @Override
    @RequiredReadAction
    public VirtualFile[] getFiles() {
        if (!isValid()) {
            return null;
        }

        PsiFile psiFile = getElement().getContainingFile();
        if (psiFile == null) {
            return null;
        }

        VirtualFile virtualFile = psiFile.getVirtualFile();
        return virtualFile == null ? null : new VirtualFile[]{virtualFile};
    }

    
    @RequiredReadAction
    public static PsiElement2UsageTargetAdapter[] convert(PsiElement[] psiElements) {
        PsiElement2UsageTargetAdapter[] targets = new PsiElement2UsageTargetAdapter[psiElements.length];
        for (int i = 0; i < targets.length; i++) {
            targets[i] = new PsiElement2UsageTargetAdapter(psiElements[i]);
        }

        return targets;
    }

    @RequiredReadAction
    public static PsiElement[] convertToPsiElements(PsiElement2UsageTargetAdapter[] adapters) {
        PsiElement[] targets = new PsiElement[adapters.length];
        for (int i = 0; i < targets.length; i++) {
            targets[i] = adapters[i].getElement();
        }

        return targets;
    }

    @Override
    public void uiDataSnapshot(DataSink sink) {
        sink.lazy(UsageView.USAGE_INFO_KEY, () -> {
            PsiElement element = getElement();
            return element != null && element.getTextRange() != null ? new UsageInfo(element) : null;
        });
        sink.set(UsageView.USAGE_SCOPE, myOptions.searchScope);
    }

    @Override
    public KeyboardShortcut getShortcut() {
        return UsageViewUtil.getShowUsagesWithSettingsShortcut();
    }

    @Override
    @RequiredReadAction
    public String getLongDescriptiveName() {
        SearchScope searchScope = myOptions.searchScope;
        String scopeString = searchScope.getDisplayName();
        PsiElement psiElement = getElement();

        return psiElement == null
            ? UsageLocalize.nodeInvalid().get()
            : FindLocalize.recentFindUsagesActionPopup(
                StringUtil.capitalize(UsageViewUtil.getType(psiElement)),
                DescriptiveNameUtil.getDescriptiveName(psiElement),
                scopeString
            ).get();
    }

    @Override
    @RequiredUIAccess
    public void showSettings() {
        PsiElement element = getElement();
        if (element != null) {
            FindUsagesManager findUsagesManager = ((FindManagerImpl)FindManager.getInstance(myPointer.getProject())).getFindUsagesManager();
            findUsagesManager.findUsagesAsync(element, null, null, true, null);
        }
    }

    @Override
    @RequiredReadAction
    public void update() {
        update(getElement());
    }

    private void update(PsiElement element) {
        if (element != null && element.isValid()) {
            ItemPresentation presentation = ((NavigationItem)element).getPresentation();
            myIcon = presentation == null ? null : presentation.getIcon();
            myPresentableText = presentation == null
                ? UsageViewUtil.createNodeText(element)
                : presentation.getPresentableText();
            if (myIcon == null) {
                if (element instanceof PsiMetaOwner metaOwner) {
                    if (metaOwner.getMetaData() instanceof PsiPresentableMetaData presentableMetaData) {
                        if (myIcon == null) {
                            myIcon = presentableMetaData.getIcon();
                        }
                    }
                }
                else if (element instanceof PsiFile file) {
                    VirtualFile virtualFile = file.getVirtualFile();
                    if (virtualFile != null) {
                        myIcon = VirtualFilePresentation.getIcon(virtualFile);
                    }
                }
            }
        }
    }

    @Override
    public LocalizeValue getPresentableText() {
        return myPresentableText;
    }

    @Override
    public String getLocationString() {
        return null;
    }

    @Override
    public Image getIcon() {
        return myIcon;
    }

    public FindUsagesOptions getOptions() {
        return myOptions;
    }
}
