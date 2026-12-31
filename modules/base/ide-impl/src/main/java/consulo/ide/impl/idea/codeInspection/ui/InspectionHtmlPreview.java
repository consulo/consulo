/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

package consulo.ide.impl.idea.codeInspection.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.document.util.TextRange;
import consulo.ide.impl.idea.codeInspection.ex.GlobalInspectionContextImpl;
import consulo.ide.impl.idea.codeInspection.ex.QuickFixAction;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.impl.internal.inspection.InspectionProjectProfileManagerImpl;
import consulo.language.editor.inspection.*;
import consulo.language.editor.inspection.reference.RefElement;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.inspection.scheme.InspectionProfileWrapper;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiModificationTracker;
import consulo.logging.Logger;
import consulo.ui.Component;
import consulo.ui.HtmlView;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileManager;
import consulo.webBrowser.BrowserUtil;
import org.jspecify.annotations.Nullable;


/**
 * The page of an element which a tool writes itself, with links to the code and to the fixes.
 */
public final class InspectionHtmlPreview {
    private static final Logger LOG = Logger.getInstance(InspectionHtmlPreview.class);

    private final InspectionResultsView myView;
    private final HtmlView myHtmlView = HtmlView.create();

    private final RefElementNode myNode;

    @RequiredUIAccess
    private InspectionHtmlPreview(InspectionResultsView view, RefElementNode node) {
        myView = view;
        myNode = node;
        myHtmlView.addHyperlinkListener(event -> {
            try {
                hyperlinkActivated(event.getDescription());
            }
            catch (NumberFormatException e) {
                LOG.warn("Unknown link " + event.getDescription(), e);
            }
        });
        showPage();
    }

    @RequiredUIAccess
    public static Component create(InspectionResultsView view, RefElementNode node) {
        return new InspectionHtmlPreview(view, node).getComponent();
    }

    private Component getComponent() {
        return myHtmlView;
    }

    @RequiredUIAccess
    private void showPage() {
        InspectionTree tree = myView.getTree();
        tree.getExecutor().execute(tree.getComponent(), this::generateHTML).whenCompleteAsync((text, error) -> {
            if (error != null) {
                LOG.warn("The description is not created", error);
            }
            myHtmlView.render(new HtmlView.RenderData(StringUtil.notNullize(text)));
        }, myView.getProject().getUIAccess());
    }

    /**
     * @param link what is after the last {@code #} is the command, and what is before it is the file
     */
    @RequiredUIAccess
    private void hyperlinkActivated(String link) {
        int refIndex = link.lastIndexOf('#');
        if (refIndex < 0 || link.startsWith("http:") || link.startsWith("https:")) {
            if (link.startsWith("http:") || link.startsWith("https:")) {
                BrowserUtil.browse(link);
            }
            return;
        }

        String fileUrl = link.substring(0, refIndex);
        String ref = link.substring(refIndex + 1);
        if (ref.startsWith("pos:")) {
            int delimiterPos = ref.indexOf(':', "pos:".length() + 1);
            navigateTo(
                fileUrl,
                Integer.parseInt(ref.substring("pos:".length(), delimiterPos)),
                Integer.parseInt(ref.substring(delimiterPos + 1))
            );
        }
        else if (ref.startsWith("descr:")) {
            navigateToProblem();
        }
        else if (ref.startsWith("invoke:")) {
            invokeFix(Integer.parseInt(ref.substring("invoke:".length())));
        }
        else if (ref.startsWith("invokelocal:")) {
            invokeLocalFix(Integer.parseInt(ref.substring("invokelocal:".length())));
        }
        else {
            int offset = Integer.parseInt(ref);
            navigateTo(fileUrl, offset, offset);
        }
    }

    @RequiredUIAccess
    private void navigateTo(String fileUrl, int startOffset, int endOffset) {
        VirtualFile file = VirtualFileManager.getInstance().findFileByUrl(fileUrl);
        if (file != null) {
            myView.navigateTo(file, startOffset, endOffset);
        }
    }

    @RequiredUIAccess
    private void navigateToProblem() {
        if (myNode.getProblem() instanceof ProblemDescriptorBase descriptor) {
            PsiElement psiElement = descriptor.getPsiElement();
            PsiFile file = psiElement == null ? null : psiElement.getContainingFile();
            TextRange range = descriptor.getTextRange();
            if (file != null && file.getVirtualFile() != null && range != null) {
                myView.navigateTo(file.getVirtualFile(), range.getStartOffset(), range.getEndOffset());
            }
        }
    }

    @RequiredUIAccess
    private void invokeFix(int index) {
        InspectionToolWrapper toolWrapper = getToolWrapper();
        if (toolWrapper != null && myNode.getElement() instanceof RefElement element) {
            RefElement[] elements = {element};
            QuickFixAction[] fixes = getPresentation(toolWrapper).getQuickFixes(elements);
            QuickFixAction fix = fixes == null || index >= fixes.length ? null : fixes[index];
            if (fix != null) {
                fix.doApplyFix(elements, myView);
            }
        }
    }

    @RequiredUIAccess
    void invokeLocalFix(int index) {
        CommonProblemDescriptor descriptor = myNode.getProblem();
        if (index >= 0 && descriptor != null) {
            invokeFix(myNode.getElement(), descriptor, index);
        }
    }

    @RequiredReadAction
    private String generateHTML() {
        RefEntity element = myNode.getElement();
        if (element == null) {
            return "";
        }
        RefEntity refEntity = element.getRefManager().getRefinedElement(element);
        StringBuffer buf = new StringBuffer();
        getPresentation(getToolWrapper(refEntity)).getComposer().compose(buf, refEntity);
        uppercaseFirstLetter(buf);
        return "<html><body>" + buf + "</body></html>";
    }

    private InspectionToolPresentation getPresentation(InspectionToolWrapper toolWrapper) {
        return myView.getGlobalInspectionContext().getPresentation(toolWrapper);
    }

    @RequiredReadAction
    private InspectionToolWrapper getToolWrapper(RefEntity refEntity) {
        InspectionToolWrapper toolWrapper = getToolWrapper();
        assert toolWrapper != null;
        GlobalInspectionContextImpl context = myView.getGlobalInspectionContext();
        if (refEntity instanceof RefElement refElem) {
            PsiElement element = refElem.getPsiElement();
            if (element == null) {
                return toolWrapper;
            }
            InspectionProfileWrapper profileWrapper =
                InspectionProjectProfileManagerImpl.getInstanceImpl(context.getProject()).getProfileWrapper();
            toolWrapper = profileWrapper.getInspectionTool(toolWrapper.getShortName(), element);
        }
        return toolWrapper;
    }

    private static void uppercaseFirstLetter(StringBuffer buf) {
        if (buf.length() > 1) {
            char[] firstLetter = new char[1];
            buf.getChars(0, 1, firstLetter, 0);
            buf.setCharAt(0, Character.toUpperCase(firstLetter[0]));
        }
    }

    private @Nullable InspectionToolWrapper getToolWrapper() {
        return myView.getTree().getSelectedToolWrapper();
    }

    @RequiredUIAccess
    private void invokeFix(@Nullable RefEntity element, CommonProblemDescriptor descriptor, int idx) {
        QuickFix[] fixes = descriptor.getFixes();
        if (fixes != null && fixes.length > idx && fixes[idx] != null) {
            if (element instanceof RefElement refElem) {
                PsiElement psiElement = refElem.getPsiElement();
                if (psiElement != null && psiElement.isValid()) {
                    if (!FileModificationService.getInstance().preparePsiElementForWrite(psiElement)) {
                        return;
                    }
                    performFix(element, descriptor, idx, fixes[idx]);
                }
            }
            else {
                performFix(element, descriptor, idx, fixes[idx]);
            }
        }
    }

    @RequiredUIAccess
    private void performFix(@Nullable RefEntity element, CommonProblemDescriptor descriptor, int idx, QuickFix fix) {
        CommandProcessor.getInstance().newCommand()
            .project(myView.getProject())
            .name(fix.getName())
            .inWriteAction()
            .inGlobalUndoAction()
            .run(() -> {
                PsiModificationTracker tracker = PsiManager.getInstance(myView.getProject()).getModificationTracker();
                long startCount = tracker.getModificationCount();
                //CCE here means QuickFix was incorrectly inherited
                fix.applyFix(myView.getProject(), descriptor);
                if (startCount != tracker.getModificationCount()) {
                    InspectionToolWrapper toolWrapper = myView.getTree().getSelectedToolWrapper();
                    if (toolWrapper != null) {
                        InspectionToolPresentation presentation =
                            myView.getGlobalInspectionContext().getPresentation(toolWrapper);
                        presentation.ignoreProblem(element, descriptor, idx);
                    }
                    myView.updateResolved();
                }
            });
    }
}
