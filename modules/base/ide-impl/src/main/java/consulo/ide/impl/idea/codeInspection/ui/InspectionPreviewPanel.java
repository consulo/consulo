// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
/*
 * Copyright 2013-2026 consulo.io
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
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.EditorKind;
import consulo.codeEditor.EditorSettings;
import consulo.codeEditor.ScrollType;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.language.editor.inspection.CommonProblemDescriptor;
import consulo.language.editor.inspection.ProblemDescriptorBase;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.reference.RefDirectory;
import consulo.language.editor.inspection.reference.RefElement;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What is at the right of the tree: the code with the selected problems and the fixes above it, or a page about what is selected.
 */
final class InspectionPreviewPanel implements Disposable {
    private static final Logger LOG = Logger.getInstance(InspectionPreviewPanel.class);

    /**
     * What is read before something can be shown. If there is neither a document nor a message, it is the page of the tool.
     *
     * @param message  why there is no code
     * @param htmlNode the element which the tool may describe itself
     */
    private record Preview(
        @Nullable Document document,
        @Nullable VirtualFile file,
        int offset,
        List<TextRange> problems,
        LocalizeValue message,
        @Nullable RefElementNode htmlNode,
        QuickFixPreviewPanelFactory.AvailableActions actions
    ) {
    }

    private final InspectionResultsView myView;
    private final Project myProject;
    private final DockLayout myLayout = DockLayout.create(Space.NONE);

    private @Nullable Component myTop;
    private @Nullable Component myCenter;
    private @Nullable EditorEx myEditor;
    private int myRequest;
    private boolean myDisposed;

    @RequiredUIAccess
    InspectionPreviewPanel(InspectionResultsView view) {
        myView = view;
        myProject = view.getProject();
        showLabel(InspectionLocalize.inspectionsViewNothingMessage());
    }

    Component getComponent() {
        return myLayout;
    }

    @RequiredUIAccess
    void update() {
        int request = ++myRequest;
        InspectionTree tree = myView.getTree();
        List<InspectionTreeNode> nodes = tree.getSelectedNodes();
        InspectionTreeNode node = nodes.size() == 1 ? nodes.getFirst() : null;
        InspectionToolWrapper toolWrapper = tree.getSelectedToolWrapper();

        if (node instanceof InspectionGroupNode || node instanceof InspectionSeverityGroupNode) {
            show(null, InspectionViewNavigationPanel.create(node, tree));
            releaseEditor();
        }
        else if (toolWrapper == null) {
            showLabel(InspectionLocalize.inspectionsViewNothingMessage());
        }
        else {
            tree.getExecutor()
                .execute(tree.getComponent(), () -> createPreview(node, toolWrapper))
                .whenCompleteAsync((preview, error) -> {
                    if (error != null) {
                        LOG.warn("The preview is not created", error);
                    }
                    if (preview != null && request == myRequest && !myDisposed) {
                        show(toolWrapper, preview);
                    }
                }, myProject.getUIAccess());
        }
    }

    @RequiredReadAction
    private Preview createPreview(@Nullable InspectionTreeNode node, InspectionToolWrapper toolWrapper) {
        InspectionTree tree = myView.getTree();
        QuickFixPreviewPanelFactory.AvailableActions actions = QuickFixPreviewPanelFactory.collect(myView, toolWrapper);

        RefEntity entity = node == null
            ? tree.getCommonSelectedElement()
            : node instanceof InspectionNode ? null : node.getContainingFileLocalEntity();
        if (entity == null) {
            return createMessage(LocalizeValue.empty(), null, actions);
        }
        if (!entity.isValid()) {
            return createMessage(InspectionLocalize.inspectionsViewInvalidLabel(entity.getName()), null, actions);
        }
        // the tool found the element and not a place in it
        RefElementNode htmlNode = node instanceof RefElementNode elementNode && elementNode.isLeaf() ? elementNode : null;

        PsiElement selectedElement = entity instanceof RefElement element && !(entity instanceof RefDirectory) ? element.getPsiElement() : null;
        if (selectedElement == null) {
            return createMessage(createNoPreviewMessage(entity.getQualifiedName()), htmlNode, actions);
        }

        List<TextRange> problems = new ArrayList<>();
        PsiElement problemElement = null;
        for (CommonProblemDescriptor descriptor : tree.getSelectedDescriptors()) {
            PsiElement element = descriptor instanceof ProblemDescriptorBase problem ? problem.getPsiElement() : null;
            if (element != null && element.isValid()) {
                problemElement = element;
                problems.add(getHostRange((ProblemDescriptorBase) descriptor, element));
            }
        }
        if (problems.size() == 1) {
            selectedElement = problemElement;
        }

        PsiFile file = InjectedLanguageManager.getInstance(myProject).getTopLevelFile(selectedElement);
        Document document = file == null ? null : PsiDocumentManager.getInstance(myProject).getDocument(file);
        if (document == null) {
            return createMessage(createNoPreviewMessage(file == null ? entity.getName() : file.getName()), htmlNode, actions);
        }
        return new Preview(
            document,
            file.getVirtualFile(),
            InjectedLanguageManager.getInstance(myProject).injectedToHost(selectedElement, selectedElement.getTextOffset()),
            problems,
            LocalizeValue.empty(),
            htmlNode,
            actions
        );
    }

    private static Preview createMessage(
        LocalizeValue message,
        @Nullable RefElementNode htmlNode,
        QuickFixPreviewPanelFactory.AvailableActions actions
    ) {
        return new Preview(null, null, 0, List.of(), message, htmlNode, actions);
    }

    private static LocalizeValue createNoPreviewMessage(String name) {
        return InspectionLocalize.inspectionsViewNoPreviewLabel(name);
    }

    @RequiredReadAction
    private TextRange getHostRange(ProblemDescriptorBase problem, PsiElement element) {
        TextRange elementRange = element.getTextRange();
        TextRange rangeInElement = problem.getTextRangeInElement();
        TextRange range = rangeInElement == null || rangeInElement.getEndOffset() > elementRange.getLength()
            ? elementRange
            : rangeInElement.shiftRight(elementRange.getStartOffset());
        return InjectedLanguageManager.getInstance(myProject).injectedToHost(element, range);
    }

    @RequiredUIAccess
    private void show(InspectionToolWrapper toolWrapper, Preview preview) {
        Component actions = QuickFixPreviewPanelFactory.create(myView, preview.actions());
        RefElementNode htmlNode = preview.htmlNode();
        Component customPreview = htmlNode == null
            ? null
            : myView.getGlobalInspectionContext().getPresentation(toolWrapper).getCustomPreviewPanel(htmlNode, myView);
        if (customPreview != null) {
            show(actions, customPreview);
            releaseEditor();
            return;
        }

        Document document = preview.document();
        if (document != null) {
            EditorEx editor = getEditor(document, preview.file());
            show(actions, editor.getUIComponent());
            ProblemPreviewEditorPresentation.setupFoldingsAndHighlightProblems(editor, preview.problems());
            if (preview.problems().isEmpty()) {
                editor.getScrollingModel().scrollTo(
                    editor.offsetToLogicalPosition(Math.min(preview.offset(), document.getTextLength())),
                    ScrollType.CENTER_UP
                );
            }
            return;
        }

        if (preview.message().isNotEmpty()) {
            show(actions, createLabel(preview.message()));
        }
        else {
            show(actions, InspectionNodeInfo.create(toolWrapper, myProject));
        }
        releaseEditor();
    }

    @RequiredUIAccess
    private void showLabel(LocalizeValue text) {
        show(null, createLabel(text));
        releaseEditor();
    }

    @RequiredUIAccess
    private static Component createLabel(LocalizeValue text) {
        VerticalLayout layout = VerticalLayout.create();
        layout.add(Label.create(text));
        layout.paddingBuilder().allSet(Space.LARGE).apply();
        return layout;
    }

    @RequiredUIAccess
    private void show(@Nullable Component top, Component center) {
        if (myTop != null) {
            myLayout.remove(myTop);
        }
        myTop = top;
        if (top != null) {
            myLayout.top(top);
        }

        if (myCenter != center) {
            if (myCenter != null) {
                myLayout.remove(myCenter);
            }
            myCenter = center;
            myLayout.center(center);
        }
    }

    @RequiredUIAccess
    private EditorEx getEditor(Document document, @Nullable VirtualFile file) {
        EditorEx oldEditor = myEditor;
        if (oldEditor != null && !oldEditor.isDisposed() && oldEditor.getDocument() == document) {
            return oldEditor;
        }

        EditorEx editor =
            (EditorEx) EditorFactory.getInstance().createEditor(document, myProject, file, false, EditorKind.PREVIEW);
        EditorSettings settings = editor.getSettings();
        settings.setFoldingOutlineShown(true);
        settings.setAutoCodeFoldingEnabled(false);
        settings.setLineMarkerAreaShown(true);
        settings.setGutterIconsShown(false);
        settings.setAdditionalColumnsCount(0);
        settings.setAdditionalLinesCount(0);
        settings.setLeadingWhitespaceShown(true);

        if (oldEditor != null) {
            show(null, editor.getUIComponent());
            releaseEditor();
        }
        myEditor = editor;
        return editor;
    }

    /**
     * To be called when the editor is not shown anymore.
     */
    private void releaseEditor() {
        Editor editor = myEditor;
        if (editor != null && !editor.isDisposed()) {
            EditorFactory.getInstance().releaseEditor(editor);
        }
        myEditor = null;
    }

    @Override
    public void dispose() {
        myDisposed = true;
        releaseEditor();
    }
}
