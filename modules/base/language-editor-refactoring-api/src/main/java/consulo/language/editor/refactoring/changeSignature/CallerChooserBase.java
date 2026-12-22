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
package consulo.language.editor.refactoring.changeSignature;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.concurrent.coroutine.DisposableCoroutineScope;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBoxTree;
import consulo.ui.CheckBoxTreePolicy;
import consulo.ui.Component;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.ModalityState;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.Dialog;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.ex.tree.ApplicationTreeExecutorFactory;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.WidthAndHeight;
import consulo.util.collection.ContainerUtil;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.FileTypeRegistry;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Lets the user pick the callers a change of parameters is propagated to. Checked methods are handed to the
 * callback when the dialog is closed with OK. The tree is kept in its root node, so passing {@link #getRoot()} of a
 * previous chooser opens the tree as it was left.
 */
public abstract class CallerChooserBase<M extends PsiElement> extends DialogDescriptor {
    private static final CheckBoxTreePolicy CHECK_POLICY = new CheckBoxTreePolicy(false, true, true, false);

    private record CallSite(String callerText, String calleeText, List<TextRange> highlights) {
        static final CallSite EMPTY = new CallSite("", "", List.of());
    }

    protected final Project myProject;
    private final M myMethod;
    private final String myFileName;
    private final Consumer<Set<M>> myCallback;
    private @Nullable MethodNodeBase<M> myRoot;
    private @Nullable CheckBoxTree<MethodNodeBase<M>> myTree;
    private @Nullable EditorBox myCallerBox;
    private @Nullable EditorBox myCalleeBox;
    private @Nullable Dialog myDialog;
    private @Nullable Disposable myUIDisposable;
    private int myCallSiteRequest;

    protected abstract MethodNodeBase<M> createTreeNode(@Nullable M method, Set<M> called);

    @RequiredReadAction
    protected abstract M[] findDeepestSuperMethods(M method);

    public CallerChooserBase(
        M method,
        Project project,
        LocalizeValue title,
        @Nullable MethodNodeBase<M> previousRoot,
        String fileName,
        Consumer<Set<M>> callback
    ) {
        super(title);
        myMethod = method;
        myProject = project;
        myRoot = previousRoot;
        myFileName = fileName;
        myCallback = callback;
    }

    public MethodNodeBase<M> getRoot() {
        MethodNodeBase<M> root = myRoot;
        if (root == null) {
            root = createTreeNode(myMethod, new HashSet<>());
            myRoot = root;
        }
        return root;
    }

    @RequiredUIAccess
    public CompletableFuture<DialogValue> showAsync() {
        Dialog dialog = myProject.getApplication().getInstance(DialogService.class).build(myProject, this);
        myDialog = dialog;
        return dialog.showAsync();
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(800, 500);
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "refactoring.CallerChooser";
    }

    @Override
    @RequiredUIAccess
    public Component createCenterComponent(Disposable uiDisposable) {
        myUIDisposable = uiDisposable;
        MethodNodeBase<M> root = getRoot();

        TreeModel<MethodNodeBase<M>> model = new TreeModel<>() {
            @Override
            public void buildChildren(Function<MethodNodeBase<M>, TreeNode<MethodNodeBase<M>>> nodeFactory, @Nullable MethodNodeBase<M> parentValue) {
                List<MethodNodeBase<M>> children;
                if (parentValue == null) {
                    root.computePresentation();
                    children = List.of(root);
                }
                else {
                    children = parentValue.getOrComputeChildren();
                }

                for (MethodNodeBase<M> child : children) {
                    TreeNode<MethodNodeBase<M>> node = nodeFactory.apply(child);
                    node.setRenderer((value, presentation) -> value.render(presentation));
                    node.setLeaf(false);
                }
            }
        };

        ApplicationTreeExecutorFactory executorFactory = myProject.getApplication().getInstance(ApplicationTreeExecutorFactory.class);
        CheckBoxTree<MethodNodeBase<M>> tree = CheckBoxTree.create(model, executorFactory.forBackgroundThreadWithReadAction(uiDisposable));
        tree.setCheckPolicy(CHECK_POLICY);
        restoreChecked(tree, root);
        tree.addSelectListener(event -> {
            TreeNode<MethodNodeBase<M>> node = event.getValue();
            MethodNodeBase<M> value = node == null ? null : node.getValue();
            if (value != null) {
                updateCallSite(value);
            }
        });
        myTree = tree;

        EditorBoxBuilderFactory boxFactory = myProject.getApplication().getInstance(EditorBoxBuilderFactory.class);
        FileType fileType = FileTypeRegistry.getInstance().getFileTypeByFileName(myFileName);
        EditorBox callerBox = boxFactory.create(myProject).viewer().multiline().fileType(fileType).build();
        EditorBox calleeBox = boxFactory.create(myProject).viewer().multiline().fileType(fileType).build();
        myCallerBox = callerBox;
        myCalleeBox = calleeBox;

        TwoComponentSplitLayout callSites = TwoComponentSplitLayout.create(SplitLayoutPosition.VERTICAL);
        callSites.setFirstComponent(LabeledLayout.create(RefactoringLocalize.callerChooserCallerMethod(), callerBox));
        callSites.setSecondComponent(LabeledLayout.create(RefactoringLocalize.callerChooserCalleeMethod(), calleeBox));

        TwoComponentSplitLayout splitter = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        splitter.setFirstComponent(ScrollableLayout.create(tree));
        splitter.setSecondComponent(callSites);
        splitter.setProportion(60);
        return splitter;
    }

    @RequiredUIAccess
    private void restoreChecked(CheckBoxTree<MethodNodeBase<M>> tree, MethodNodeBase<M> node) {
        if (node.isChecked()) {
            tree.setChecked(node, true);
        }
        for (MethodNodeBase<M> child : node.getLoadedChildren()) {
            restoreChecked(tree, child);
        }
    }

    @RequiredUIAccess
    private void updateCallSite(MethodNodeBase<M> node) {
        Disposable uiDisposable = myUIDisposable;
        if (uiDisposable == null) {
            return;
        }

        int request = ++myCallSiteRequest;
        UIAccess uiAccess = UIAccess.current();
        ModalityState modalityState = uiAccess.getCurrentModalityState();
        DisposableCoroutineScope.launchAsync(
            myProject.coroutineContext(),
            uiDisposable,
            () -> Coroutine
                .first(ReadLock.<Object, CallSite>apply(ignored -> computeCallSite(node)))
                .then(CodeExecution.<CallSite>consume(callSite -> uiAccess.giveLater(() -> {
                    if (request == myCallSiteRequest) {
                        showCallSite(callSite);
                    }
                }, modalityState)))
        );
    }

    @RequiredReadAction
    private CallSite computeCallSite(MethodNodeBase<M> node) {
        MethodNodeBase<M> parent = node.getParent();
        M caller = node.getMethod();
        if (parent == null || caller == null) {
            return CallSite.EMPTY;
        }

        String callerText = getText(caller);
        String calleeText = getText(parent.getMethod());

        List<TextRange> highlights = new ArrayList<>();
        PsiElement callee = parent.getElementToSearch();
        if (caller.isPhysical() && callee != null) {
            int start = getStartOffset(caller);
            for (PsiElement element : findElementsToHighlight(caller, callee)) {
                highlights.add(element.getTextRange().shiftLeft(start));
            }
        }
        return new CallSite(callerText, calleeText, highlights);
    }

    @RequiredUIAccess
    private void showCallSite(CallSite callSite) {
        EditorBox callerBox = myCallerBox;
        EditorBox calleeBox = myCalleeBox;
        if (callerBox == null || calleeBox == null) {
            return;
        }

        callerBox.setValue(callSite.callerText());
        calleeBox.setValue(callSite.calleeText());

        Editor callerEditor = callerBox.getEditor();
        if (callerEditor == null) {
            return;
        }

        HighlightManager highlighter = HighlightManager.getInstance(myProject);
        int length = callerEditor.getDocument().getTextLength();
        for (TextRange range : callSite.highlights()) {
            if (range.getStartOffset() >= 0 && range.getEndOffset() <= length) {
                highlighter.addRangeHighlight(
                    callerEditor,
                    range.getStartOffset(),
                    range.getEndOffset(),
                    EditorColors.TEXT_SEARCH_RESULT_ATTRIBUTES,
                    false,
                    null
                );
            }
        }
    }

    @RequiredReadAction
    protected Collection<PsiElement> findElementsToHighlight(M caller, PsiElement callee) {
        return ContainerUtil.mapNotNull(ReferencesSearch.search(callee, new LocalSearchScope(caller), false), PsiReference::getElement);
    }

    @RequiredReadAction
    private String getText(@Nullable M method) {
        if (method == null) {
            return "";
        }
        PsiFile file = method.getContainingFile();
        Document document = PsiDocumentManager.getInstance(myProject).getDocument(file);
        if (document == null) {
            return "";
        }
        int start = document.getLineStartOffset(document.getLineNumber(method.getTextRange().getStartOffset()));
        int end = document.getLineEndOffset(document.getLineNumber(method.getTextRange().getEndOffset()));
        return document.getText(new TextRange(start, end));
    }

    @RequiredReadAction
    private int getStartOffset(M method) {
        PsiFile file = method.getContainingFile();
        Document document = Objects.requireNonNull(PsiDocumentManager.getInstance(myProject).getDocument(file));
        return document.getLineStartOffset(document.getLineNumber(method.getTextRange().getStartOffset()));
    }

    @RequiredReadAction
    private Set<M> getSelectedMethods(Set<MethodNodeBase<M>> checked) {
        Set<M> methods = new HashSet<>();
        MethodNodeBase<M> root = getRoot();
        collectSelectedMethods(root, checked, methods);
        M rootMethod = root.getMethod();
        if (rootMethod != null) {
            methods.remove(rootMethod);
        }
        return methods;
    }

    @RequiredReadAction
    private void collectSelectedMethods(MethodNodeBase<M> node, Set<MethodNodeBase<M>> checked, Set<M> methods) {
        if (!checked.contains(node)) {
            return;
        }

        M method = node.getMethod();
        if (method != null) {
            M[] superMethods = findDeepestSuperMethods(method);
            if (superMethods.length == 0) {
                methods.add(method);
            }
            else {
                methods.addAll(Arrays.asList(superMethods));
            }
        }

        for (MethodNodeBase<M> child : node.getLoadedChildren()) {
            collectSelectedMethods(child, checked, methods);
        }
    }

    @RequiredUIAccess
    private Set<MethodNodeBase<M>> rememberChecked(CheckBoxTree<MethodNodeBase<M>> tree) {
        Set<MethodNodeBase<M>> checked = new HashSet<>(tree.getCheckedValues());
        Deque<MethodNodeBase<M>> queue = new ArrayDeque<>();
        queue.add(getRoot());
        while (!queue.isEmpty()) {
            MethodNodeBase<M> node = queue.poll();
            node.setChecked(checked.contains(node));
            queue.addAll(node.getLoadedChildren());
        }
        return checked;
    }

    @Override
    @RequiredUIAccess
    public boolean canHandle(AnAction action, @Nullable DialogValue value) {
        CheckBoxTree<MethodNodeBase<M>> tree = myTree;
        Disposable uiDisposable = myUIDisposable;
        if (!(action instanceof DialogOkAction) || tree == null || uiDisposable == null) {
            return true;
        }

        Set<MethodNodeBase<M>> checked = rememberChecked(tree);
        UIAccess uiAccess = UIAccess.current();
        ModalityState modalityState = uiAccess.getCurrentModalityState();
        DisposableCoroutineScope.launchAsync(
            myProject.coroutineContext(),
            uiDisposable,
            () -> Coroutine
                .first(ReadLock.<Object, Set<M>>apply(ignored -> getSelectedMethods(checked)))
                .then(CodeExecution.<Set<M>>consume(methods -> uiAccess.giveLater(() -> {
                    myCallback.accept(methods);
                    Dialog dialog = myDialog;
                    if (dialog != null) {
                        dialog.doOkAction(getOkValue());
                    }
                }, modalityState)))
        );
        return false;
    }

    @Override
    public @Nullable Component getPreferredFocusedComponent() {
        return myTree;
    }
}
