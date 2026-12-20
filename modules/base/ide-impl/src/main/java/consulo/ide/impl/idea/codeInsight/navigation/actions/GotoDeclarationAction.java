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
package consulo.ide.impl.idea.codeInsight.navigation.actions;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ActionImpl;
import consulo.application.AccessToken;
import consulo.application.Application;
import consulo.application.dumb.DumbAware;
import consulo.application.dumb.IndexNotReadyException;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorGutter;
import consulo.codeEditor.EditorKeys;
import consulo.codeEditor.EditorPopupHelper;
import consulo.codeEditor.util.AWTEditorUtil;
import consulo.component.extension.ExtensionException;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.externalService.statistic.FeatureUsageTracker;
import consulo.fileEditor.EditorNotifications;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.TargetElementUtil;
import consulo.language.editor.TargetElementUtilExtender;
import consulo.language.editor.action.CodeInsightActionHandler;
import consulo.language.editor.hint.HintManager;
import consulo.language.editor.impl.action.BaseCodeInsightAction;
import consulo.language.editor.inject.EditorWindow;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.navigation.GotoDeclarationHandler;
import consulo.language.editor.navigation.NavigationContext;
import consulo.language.editor.navigation.NavigationContexts;
import consulo.language.editor.ui.DefaultPsiElementCellRenderer;
import consulo.language.editor.ui.PopupNavigationUtil;
import consulo.language.editor.ui.PsiElementListCellRenderer;
import consulo.language.editor.ui.navigation.GotoDeclarationHandlerEx;
import consulo.language.psi.PsiCompiledElement;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiNameIdentifierOwner;
import consulo.language.psi.PsiReference;
import consulo.language.psi.PsiUtilCore;
import consulo.language.psi.resolve.PsiElementProcessor;
import consulo.language.psi.stub.IndexOption;
import consulo.language.psi.stub.ModuleAwareIndexOptions;
import consulo.language.psi.util.EditSourceUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRunner;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.RelativePoint2D;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.RelativePoint;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.ui.ex.popup.JBPopup;
import consulo.usage.ShowUsagesManager;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.Pair;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.text.MessageFormat;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@ActionImpl(id = "GotoDeclaration")
public class GotoDeclarationAction extends BaseCodeInsightAction implements CodeInsightActionHandler, DumbAware {
    private static final Logger LOG = Logger.getInstance(GotoDeclarationAction.class);

    
    private final Application myApplication;

    @Inject
    public GotoDeclarationAction(Application application) {
        super(ActionLocalize.actionGotodeclarationText(), ActionLocalize.actionGotodeclarationDescription());
        myApplication = application;
    }

    
    @Override
    protected CodeInsightActionHandler getHandler() {
        return this;
    }

    @Override
    protected boolean isValidForLookup() {
        return true;
    }

    @Override
    @RequiredUIAccess
    public void invoke(Project project, Editor editor, PsiFile file) {
        PsiDocumentManager.getInstance(project).commitAllDocuments();

        List<Object> navigationContexts = NavigationContexts.collect(project, editor, file, editor.getCaretModel().getOffset());

        DumbService.getInstance(project).setAlternativeResolveEnabled(true);
        try (AccessToken ignored = NavigationContexts.withContexts(navigationContexts)) {
            int offset = editor.getCaretModel().getOffset();
            Pair<PsiElement[], GotoDeclarationHandler> elementsInfo = findAllTargetElementsInfo(project, editor, offset);
            PsiElement[] elements = elementsInfo.getFirst();
            FeatureUsageTracker.getInstance().triggerFeatureUsed("navigation.goto.declaration");

            if (elements.length != 1) {
                if (elements.length == 0 && suggestCandidates(TargetElementUtil.findReference(editor, offset)).isEmpty()) {
                    PsiElement element = findElementToShowUsagesOf(editor, editor.getCaretModel().getOffset());
                    if (element != null) {
                        RelativePoint2D popupPosition = EditorPopupHelper.getInstance().guessBestPopupLocation(editor);
                        ShowUsagesManager.getInstance(project).startFindUsages(element, popupPosition, editor);
                        return;
                    }
                }
                chooseAmbiguousTarget(editor, offset, elements, calcElementRenderer(elementsInfo.getSecond(), elements), navigationContexts);
                return;
            }

            PsiElement element = elements[0];
            PsiElement navElement = element.getNavigationElement();
            navElement = TargetElementUtil.getGotoDeclarationTarget(element, navElement);
            if (navElement != null) {
                gotoTargetElement(navElement);
            }
        }
        catch (IndexNotReadyException e) {
            DumbService.getInstance(project).showDumbModeNotification("Navigation is not available here during index update");
        }
        finally {
            DumbService.getInstance(project).setAlternativeResolveEnabled(false);
        }
    }

    @RequiredUIAccess
    public static void navigateToDeclaration(Project project, Editor editor, int offset) {
        PsiDocumentManager.getInstance(project).commitAllDocuments();

        DumbService dumbService = DumbService.getInstance(project);

        Navigatable navigatable = Application.get().runReadAction(() -> {
            dumbService.setAlternativeResolveEnabled(true);
            try {
                return findDeclarationNavigatable(project, editor, offset);
            }
            catch (IndexNotReadyException e) {
                return null;
            }
            finally {
                dumbService.setAlternativeResolveEnabled(false);
            }
        });

        if (navigatable == null || !navigatable.calcNavigateOptions().canNavigate()) {
            return;
        }

        NavigationRunner.navigate(project, navigatable, true);
    }

    @RequiredReadAction
    private static @Nullable Navigatable findDeclarationNavigatable(Project project, Editor editor, int offset) {
        PsiElement[] elements = findAllTargetElementsInfo(project, editor, offset).getFirst();
        if (elements.length == 0 && !TargetElementUtil.inVirtualSpace(editor, offset)) {
            elements = PsiUtilCore.toPsiElementArray(suggestCandidates(TargetElementUtil.findReference(editor, offset)));
        }
        if (elements.length == 0) {
            return null;
        }

        PsiElement element = elements[0];
        PsiElement declaration = TargetElementUtil.getGotoDeclarationTarget(element, element.getNavigationElement());
        if (declaration == null) {
            declaration = element;
        }
        return declaration instanceof Navigatable target ? target : EditSourceUtil.getDescriptor(declaration);
    }

    private static @Nullable PsiElementListCellRenderer<PsiElement> calcElementRenderer(
        @Nullable GotoDeclarationHandler declarationHandler,
        PsiElement[] elements
    ) {
        return declarationHandler instanceof GotoDeclarationHandlerEx handlerEx ? handlerEx.createRenderer(elements) : null;
    }

    @RequiredReadAction
    public static PsiNameIdentifierOwner findElementToShowUsagesOf(Editor editor, int offset) {
        PsiElement elementAt =
            TargetElementUtil.findTargetElement(editor, Set.of(TargetElementUtilExtender.ELEMENT_NAME_ACCEPTED), offset);
        return elementAt instanceof PsiNameIdentifierOwner nameIdentifierOwner ? nameIdentifierOwner : null;
    }

    @RequiredUIAccess
    private static void chooseAmbiguousTarget(
        Editor editor,
        int offset,
        PsiElement[] elements,
        @Nullable PsiElementListCellRenderer<PsiElement> renderer,
        List<Object> navigationContexts
    ) {
        PsiElementProcessor<PsiElement> navigateProcessor = element -> {
            // the popup navigates after the gesture's scope ended - restore the captured contexts
            try (AccessToken ignored = NavigationContexts.withContexts(navigationContexts)) {
                gotoTargetElement(element);
            }
            return true;
        };
        boolean found = chooseAmbiguousTarget(
            editor,
            offset,
            navigateProcessor,
            CodeInsightLocalize.declarationNavigationTitle().get(),
            elements,
            renderer
        );
        if (!found) {
            HintManager.getInstance().showErrorHint(editor, "Cannot find declaration to go to");
        }
    }

    private static void gotoTargetElement(PsiElement element) {
        Navigatable navigatable = element instanceof Navigatable nav ? nav : EditSourceUtil.getDescriptor(element);
        if (navigatable == null || !navigatable.calcNavigateOptions().canNavigate()) {
            return;
        }

        Project project = element.getProject();
        // the contexts are those of the caller, they are gone when the navigation is done
        List<Object> contexts = NavigationContexts.currentContexts();
        PsiFile targetPsiFile = contexts.isEmpty() ? null : element.getContainingFile();
        PsiFile originalFile = targetPsiFile == null ? null : targetPsiFile.getOriginalFile();
        VirtualFile targetFile = originalFile == null ? null : originalFile.getVirtualFile();
        if (originalFile == null || targetFile == null) {
            NavigationRunner.navigate(project, navigatable, true);
            return;
        }
        navigateWithContexts(project, navigatable, originalFile, targetFile, contexts);
    }

    private static void navigateWithContexts(
        Project project,
        Navigatable navigatable,
        PsiFile targetPsiFile,
        VirtualFile targetFile,
        List<Object> contexts
    ) {
        // set before the file is opened
        for (Object context : contexts) {
            if (context instanceof NavigationContext navigationContext) {
                Map<String, IndexOption> viewOptions = navigationContext.getViewOptions(project, targetFile);
                if (viewOptions != null) {
                    ModuleAwareIndexOptions.setViewOptions(project, targetFile, viewOptions);
                }
            }
        }

        NavigationRunner.navigate(project, navigatable, true).whenCompleteAsync((result, error) -> {
            if (error != null || project.isDisposed() || !targetFile.isValid()) {
                return;
            }
            stampNavigationContexts(project, targetPsiFile, targetFile, contexts);
        }, project.getUIAccess());
    }

    @RequiredUIAccess
    private static void stampNavigationContexts(Project project, PsiFile targetPsiFile, VirtualFile targetFile, List<Object> contexts) {
        for (FileEditor fileEditor : FileEditorManager.getInstance(project).getEditors(targetFile)) {
            fileEditor.putUserData(NavigationContexts.NAVIGATION_CONTEXTS, contexts);
        }
        EditorNotifications.getInstance(project).updateNotifications(targetFile);
        if (targetPsiFile.isValid()) {
            DaemonCodeAnalyzer.getInstance(project).restart(targetPsiFile);
        }
    }

    @RequiredReadAction
    public static boolean chooseAmbiguousTarget(
        Editor editor,
        int offset,
        PsiElementProcessor<PsiElement> processor,
        String titlePattern,
        @Nullable PsiElement[] elements
    ) {
        return chooseAmbiguousTarget(editor, offset, processor, titlePattern, elements, null);
    }

    // returns true if processor is run or is going to be run after showing popup
    @RequiredReadAction
    public static boolean chooseAmbiguousTarget(
        Editor editor,
        int offset,
        PsiElementProcessor<PsiElement> processor,
        String titlePattern,
        @Nullable PsiElement[] elements,
        @Nullable PsiElementListCellRenderer<PsiElement> renderer
    ) {
        if (TargetElementUtil.inVirtualSpace(editor, offset)) {
            return false;
        }

        PsiReference reference = TargetElementUtil.findReference(editor, offset);

        if (elements == null || elements.length == 0) {
            Collection<PsiElement> candidates = suggestCandidates(reference);
            elements = PsiUtilCore.toPsiElementArray(candidates);
        }

        if (elements.length == 1) {
            PsiElement element = elements[0];
            LOG.assertTrue(element != null);
            processor.execute(element);
            return true;
        }
        if (elements.length > 1) {
            String title;

            if (reference == null) {
                title = titlePattern;
            }
            else {
                TextRange range = reference.getRangeInElement();
                String elementText = reference.getElement().getText();
                LOG.assertTrue(
                    range.getStartOffset() >= 0 && range.getEndOffset() <= elementText.length(),
                    Arrays.toString(elements) + ";" + reference
                );
                String refText = range.substring(elementText);
                title = MessageFormat.format(titlePattern, refText);
            }

            if (renderer == null) {
                renderer = new DefaultPsiElementCellRenderer();
            }
            JBPopup popup = PopupNavigationUtil.getPsiElementPopup(elements, renderer, title, processor);

            editor.showPopupInBestPositionFor(popup);
            return true;
        }
        return false;
    }

    @RequiredReadAction
    private static Collection<PsiElement> suggestCandidates(PsiReference reference) {
        return reference == null ? Collections.emptyList() : TargetElementUtil.getTargetCandidates(reference);
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }

    @RequiredReadAction
    public static @Nullable PsiElement findTargetElement(Project project, Editor editor, int offset) {
        Pair<PsiElement[], GotoDeclarationHandler> pair = findAllTargetElementsInfo(project, editor, offset);
        PsiElement[] targets = pair.getFirst();
        return targets.length == 1 ? targets[0] : null;
    }

    
    @RequiredReadAction
    public static Pair<PsiElement[], GotoDeclarationHandler> findAllTargetElementsInfo(Project project, Editor editor, int offset) {
        if (TargetElementUtil.inVirtualSpace(editor, offset)) {
            return Pair.create(PsiElement.EMPTY_ARRAY, null);
        }

        Pair<PsiElement[], GotoDeclarationHandler> pair = findTargetElementsNoVSWithHandler(project, editor, offset, true);
        return Pair.create(ObjectUtil.notNull(pair.getFirst(), PsiElement.EMPTY_ARRAY), pair.getSecond());
    }

    @RequiredReadAction
    public static @Nullable PsiElement[] findTargetElementsNoVS(Project project, Editor editor, int offset, boolean lookupAccepted) {
        return findTargetElementsNoVSWithHandler(project, editor, offset, lookupAccepted).getFirst();
    }

    
    @RequiredReadAction
    public static Pair<PsiElement[], GotoDeclarationHandler> findTargetElementsNoVSWithHandler(
        Project project,
        Editor editor,
        int offset,
        boolean lookupAccepted
    ) {
        Document document = editor.getDocument();
        PsiFile file = PsiDocumentManager.getInstance(project).getPsiFile(document);
        if (file == null) {
            return Pair.empty();
        }

        if (file instanceof PsiCompiledElement compiledElement && compiledElement.getMirror() instanceof PsiFile mirrorFile) {
            file = mirrorFile;
        }

        PsiElement elementAt = file.findElementAt(TargetElementUtil.adjustOffset(file, document, offset));
        for (GotoDeclarationHandler handler : GotoDeclarationHandler.EP_NAME.getExtensionList()) {
            try {
                PsiElement[] result = handler.getGotoDeclarationTargets(elementAt, offset, editor);
                if (result != null && result.length > 0) {
                    for (PsiElement element : result) {
                        if (element == null) {
                            LOG.error("Null target element is returned by " + handler.getClass().getName());
                            return Pair.empty();
                        }
                    }
                    return Pair.create(result, handler);
                }
            }
            catch (AbstractMethodError e) {
                LOG.error(new ExtensionException(handler.getClass()));
            }
        }

        Set<String> flags = new HashSet<>(TargetElementUtil.getAllAccepted());
        flags.remove(TargetElementUtilExtender.ELEMENT_NAME_ACCEPTED);
        if (!lookupAccepted) {
            flags.remove(TargetElementUtilExtender.LOOKUP_ITEM_ACCEPTED);
        }
        PsiElement element = TargetElementUtil.findTargetElement(editor, flags, offset);
        if (element != null) {
            return Pair.create(new PsiElement[]{element}, null);
        }

        // if no references found in injected fragment, try outer document
        if (editor instanceof EditorWindow window) {
            return findTargetElementsNoVSWithHandler(
                project,
                window.getDelegate(),
                window.getDocument().injectedToHost(offset),
                lookupAccepted
            );
        }

        return Pair.empty();
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent event) {
        return Coroutine.first(UIAction.<Object, Object>apply(input -> {
            InputEvent inputEvent = event.getInputEvent();
            boolean isMouseShortcut = inputEvent instanceof MouseEvent && ActionPlaces.MOUSE_SHORTCUT.equals(event.getPlace());

            Project project = event.getData(Project.KEY);

            if (project == null ||
                event.hasData(EditorGutter.KEY) ||
                !isMouseShortcut && Boolean.TRUE.equals(event.getData(EditorKeys.EDITOR_VIRTUAL_SPACE))) {
                event.getPresentation().setEnabled(false);
                return input;
            }

            Editor editor = event.getData(Editor.KEY);
            if (editor != null
                && isMouseShortcut
                && !AWTEditorUtil.isPointOverText(editor, new RelativePoint((MouseEvent) inputEvent).getPoint(editor.getContentComponent())
            )) {
                event.getPresentation().setEnabled(false);
                return input;
            }

            return input;
        })).then(ActionSafeReadLock.run(event, presentation -> {
            // the step above has already disabled the presentation if the event rules the action out - keep that state
            if (event.getData(Project.KEY) == null) {
                presentation.setEnabled(false);
            }
        }, presentation -> {
            LocalizeValue actionText = myApplication.getExtensionPoint(GotoDeclarationHandler.class)
                .computeSafeIfAny(g -> g.getActionText(event.getDataContext()), LocalizeValue::isNotEmpty, LocalizeValue.empty());

            if (actionText.isNotEmpty()) {
                presentation.setText(actionText);
            }

            update(event);
        }));
    }
}
