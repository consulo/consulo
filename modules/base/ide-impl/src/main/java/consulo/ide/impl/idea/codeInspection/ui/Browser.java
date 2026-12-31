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
import consulo.ide.impl.idea.codeInspection.ui.actions.SuppressActionWrapper;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.impl.internal.inspection.InspectionProjectProfileManagerImpl;
import consulo.language.editor.inspection.*;
import consulo.language.editor.inspection.localize.InspectionLocalize;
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
import consulo.ui.ex.action.AnAction;
import consulo.undoRedo.CommandProcessor;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileManager;
import consulo.webBrowser.BrowserUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * The description of the selected problem or tool, with links to the code and to the fixes.
 */
class Browser {
    private static final Logger LOG = Logger.getInstance(Browser.class);

    // a description is a document of its own
    private static final Pattern HTML_TAGS = Pattern.compile("(?is)<head>.*?</head>|</?(html|body)[^>]*>");

    private final InspectionResultsView myView;
    private final HtmlView myHtmlView = HtmlView.create();

    private @Nullable InspectionTreeNode myCurrentNode;
    private int myRequest;

    @RequiredUIAccess
    Browser(InspectionResultsView view) {
        myView = view;
        myHtmlView.addHyperlinkListener(event -> {
            try {
                hyperlinkActivated(event.getDescription());
            }
            catch (NumberFormatException e) {
                LOG.warn("Unknown link " + event.getDescription(), e);
            }
        });
        render(InspectionLocalize.inspectionOfflineViewEmptyBrowserText().get());
    }

    Component getComponent() {
        return myHtmlView;
    }

    private void render(String html) {
        myHtmlView.render(new HtmlView.RenderData(html));
    }

    @RequiredUIAccess
    void showEmpty() {
        myCurrentNode = null;
        myRequest++;
        render(InspectionLocalize.inspectionOfflineViewEmptyBrowserText().get());
    }

    /**
     * @param node an element, or a problem of it
     */
    @RequiredUIAccess
    void showPageFor(InspectionTreeNode node) {
        show(node, () -> {
            RefEntity entity = getElement(node);
            CommonProblemDescriptor descriptor = getDescriptor(node);
            if (entity == null) {
                return "";
            }
            //multiple problems for one entity -> refresh browser
            return descriptor == null
                ? generateHTML(entity.getRefManager().getRefinedElement(entity), null, node)
                : generateHTML(entity, descriptor, node);
        });
    }

    @RequiredUIAccess
    void showDescription(InspectionToolWrapper toolWrapper) {
        if (toolWrapper.getShortName().isEmpty()) {
            showEmpty();
            return;
        }
        show(null, () -> generateDescription(toolWrapper));
    }

    @RequiredUIAccess
    private void show(@Nullable InspectionTreeNode node, @RequiredReadAction Supplier<String> html) {
        myCurrentNode = node;
        int request = ++myRequest;
        InspectionTree tree = myView.getTree();
        tree.getExecutor().execute(tree.getComponent(), html).whenCompleteAsync((text, error) -> {
            if (error != null) {
                LOG.warn("The description is not created", error);
            }
            if (request == myRequest) {
                render(StringUtil.notNullize(text));
            }
        }, myView.getProject().getUIAccess());
    }

    @RequiredReadAction
    private static @Nullable RefEntity getElement(@Nullable InspectionTreeNode node) {
        if (node instanceof RefElementNode elementNode) {
            return elementNode.getElement();
        }
        return node instanceof ProblemDescriptionNode problemNode ? problemNode.getElement() : null;
    }

    @RequiredReadAction
    private static @Nullable CommonProblemDescriptor getDescriptor(@Nullable InspectionTreeNode node) {
        if (node instanceof RefElementNode elementNode) {
            return elementNode.getProblem();
        }
        return node instanceof ProblemDescriptionNode problemNode ? problemNode.getDescriptor() : null;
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
        else if (ref.startsWith("suppress:")) {
            suppress(Integer.parseInt(ref.substring("suppress:".length())));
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
        if (getDescriptor(myCurrentNode) instanceof ProblemDescriptorBase descriptor) {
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
        if (toolWrapper != null && getElement(myCurrentNode) instanceof RefElement element) {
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
        CommonProblemDescriptor descriptor = getDescriptor(myCurrentNode);
        if (index >= 0 && descriptor != null) {
            invokeFix(getElement(myCurrentNode), descriptor, index);
        }
    }

    @RequiredUIAccess
    private void suppress(int index) {
        InspectionToolWrapper toolWrapper = getToolWrapper();
        InspectionTreeNode node = myCurrentNode;
        if (toolWrapper == null || node == null) {
            return;
        }
        List<AnAction> actions = getSuppressActions(toolWrapper, node);
        if (index >= 0 && index < actions.size()) {
            actions.get(index).actionPerformed(null);
        }
    }

    @RequiredReadAction
    private List<AnAction> getSuppressActions(InspectionToolWrapper toolWrapper, InspectionTreeNode node) {
        List<AnAction> actions = new ArrayList<>();
        for (SuppressActionWrapper.SuppressTreeAction action :
            new SuppressActionWrapper(myView.getProject(), toolWrapper, List.of(node)).getChildren(null)) {
            if (action.isAvailable()) {
                actions.add(action);
            }
        }
        return actions;
    }

    @RequiredReadAction
    private String generateHTML(RefEntity refEntity, @Nullable CommonProblemDescriptor descriptor, InspectionTreeNode node) {
        StringBuffer buf = new StringBuffer();
        HTMLComposerBase composer = getPresentation(getToolWrapper(refEntity)).getComposer();
        if (descriptor == null) {
            composer.compose(buf, refEntity);
        }
        else {
            composer.compose(buf, refEntity, descriptor);
        }

        uppercaseFirstLetter(buf);

        if (refEntity instanceof RefElement) {
            appendSuppressSection(buf, node);
        }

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

    @RequiredReadAction
    private void appendSuppressSection(StringBuffer buf, InspectionTreeNode node) {
        InspectionToolWrapper toolWrapper = getToolWrapper();
        List<AnAction> actions = toolWrapper == null ? List.of() : getSuppressActions(toolWrapper, node);
        if (actions.isEmpty()) {
            return;
        }
        String br = "<br>";
        buf.append(br);
        HTMLComposerBase.appendHeading(buf, InspectionLocalize.inspectionExportResultsSuppress());
        for (int i = 0; i < actions.size(); i++) {
            buf.append(br);
            if (i == actions.size() - 1) {
                buf.append(br);
            }
            HTMLComposer.appendAfterHeaderIndention(buf);
            buf.append("<a HREF=\"file://bred.txt#suppress:").append(i).append("\">")
                .append(actions.get(i).getTemplatePresentation().getText())
                .append("</a>");
        }
    }

    private static void uppercaseFirstLetter(StringBuffer buf) {
        if (buf.length() > 1) {
            char[] firstLetter = new char[1];
            buf.getChars(0, 1, firstLetter, 0);
            buf.setCharAt(0, Character.toUpperCase(firstLetter[0]));
        }
    }

    private static String generateDescription(InspectionToolWrapper toolWrapper) {
        StringBuffer page = new StringBuffer();
        page.append("<html><body>");
        HTMLComposer.appendHeading(page, InspectionLocalize.inspectionToolInBrowserIdTitle());
        page.append("<div style='margin-left: 2em'>").append(toolWrapper.getShortName()).append("</div><br>");
        HTMLComposer.appendHeading(page, InspectionLocalize.inspectionToolInBrowserDescriptionTitle());
        page.append("<div style='margin-left: 2em'>");
        String description = toolWrapper.loadDescription();
        if (description == null) {
            page.append("<b>").append(InspectionLocalize.inspectionToolDescriptionUnderConstructionText()).append("</b>");
        }
        else {
            page.append(HTML_TAGS.matcher(description).replaceAll(""));
        }
        page.append("</div></body></html>");
        return page.toString();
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
