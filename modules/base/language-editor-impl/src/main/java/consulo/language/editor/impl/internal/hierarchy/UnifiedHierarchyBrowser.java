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
package consulo.language.editor.impl.internal.hierarchy;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.HelpManager;
import consulo.content.scope.NamedScope;
import consulo.content.scope.NamedScopesHolder;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposer;
import consulo.find.internal.FindApiInternal;
import consulo.language.editor.PlatformDataKeys;
import consulo.language.editor.PsiActionSupportFactory;
import consulo.language.editor.hierarchy.HierarchyLegendEntry;
import consulo.language.editor.hierarchy.HierarchyModel;
import consulo.language.editor.hierarchy.HierarchyNodeDescriptor;
import consulo.language.editor.hierarchy.HierarchyOption;
import consulo.language.editor.hierarchy.HierarchyRequest;
import consulo.language.editor.hierarchy.HierarchyScope;
import consulo.language.editor.hierarchy.HierarchyTreeStructure;
import consulo.language.editor.hierarchy.HierarchyViewType;
import consulo.language.editor.impl.internal.hierarchy.scope.AllHierarchyScope;
import consulo.language.editor.impl.internal.hierarchy.scope.HierarchyScopes;
import consulo.language.editor.impl.internal.hierarchy.scope.NamedHierarchyScope;
import consulo.language.editor.impl.internal.hierarchy.scope.ProductionHierarchyScope;
import consulo.language.editor.impl.internal.hierarchy.scope.TestHierarchyScope;
import consulo.language.editor.impl.internal.hierarchy.scope.ThisClassHierarchyScope;
import consulo.language.editor.internal.hierarchy.HierarchyBrowser;
import consulo.language.editor.localize.LanguageEditorLocalize;
import consulo.language.psi.NavigatablePsiElement;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiUtilCore;
import consulo.language.psi.SmartPointerManager;
import consulo.language.psi.SmartPsiElementPointer;
import consulo.language.psi.event.PsiTreeChangeAdapter;
import consulo.language.psi.event.PsiTreeChangeEvent;
import consulo.language.psi.event.UiThreadPsiTreeChangeListener;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRunner;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.TextAttribute;
import consulo.ui.Tree;
import consulo.ui.TreeExecutor;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.ex.DeleteProvider;
import consulo.ui.ex.OccurenceNavigator;
import consulo.ui.ex.SimpleColoredText;
import consulo.ui.ex.TreeExpander;
import consulo.ui.ex.action.*;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.localize.UILocalize;
import consulo.ui.ex.toolWindow.action.ToolWindowActions;
import consulo.ui.ex.tree.AlphaComparator;
import consulo.ui.ex.tree.ApplicationTreeExecutorFactory;
import consulo.ui.ex.tree.NodeDescriptor;
import consulo.ui.ex.util.TextAttributeUtil;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.status.FileStatusListener;
import consulo.virtualFileSystem.status.FileStatusManager;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * The hierarchy view of the frontends which have none of their own. Everything language-specific about it is read off
 * the {@link HierarchyModel}, as in the desktop one. The model is asked on a background thread only.
 *
 * @author VISTALL
 * @since 2027-01-01
 */
public class UnifiedHierarchyBrowser implements HierarchyBrowser, UiDataProvider {
    private static final Logger LOG = Logger.getInstance(UnifiedHierarchyBrowser.class);

    private static final String HELP_ID = "reference.toolWindows.hierarchy";
    private static final int SCROLL_DELAY_MILLIS = 500;
    private static final int UPDATE_DELAY_MILLIS = 300;

    /**
     * The nodes around the selected one which can be opened.
     */
    private record Occurrences(
        @Nullable TreeNode<NodeDescriptor> next,
        @Nullable Navigatable nextTarget,
        @Nullable TreeNode<NodeDescriptor> previous,
        @Nullable Navigatable previousTarget
    ) {
        private static final Occurrences NONE = new Occurrences(null, null, null, null);
    }

    private record TextPart(String text, TextAttribute attribute) {
    }

    private record Occurrence(int index, Navigatable target) {
    }

    private record RequestImpl(
        Project project,
        PsiElement target,
        HierarchyViewType viewType,
        @Nullable HierarchyScope scope,
        Map<String, Boolean> optionStates
    ) implements HierarchyRequest<PsiElement> {
        @Override
        public Project getProject() {
            return project;
        }

        @Override
        public PsiElement getTarget() {
            return target;
        }

        @Override
        public HierarchyViewType getViewType() {
            return viewType;
        }

        @Override
        public @Nullable HierarchyScope getScope() {
            return scope;
        }

        @Override
        public boolean isEnabled(HierarchyOption option) {
            return optionStates.getOrDefault(option.getId(), option.getDefaultValue());
        }
    }

    private final Project myProject;
    private final HierarchyModel<PsiElement> myModel;
    private final SmartPsiElementPointer<PsiElement> myBasePointer;

    private final Map<String, HierarchyViewType> myViewTypes = new LinkedHashMap<>();
    private final Map<String, HierarchyView> myViews = new HashMap<>();
    private final Map<String, Boolean> myOptionStates = new ConcurrentHashMap<>();

    private final TreeExecutor myExecutor;
    private final DockLayout myRootLayout = DockLayout.create();
    private final DockLayout myContentLayout = DockLayout.create();
    private final OccurenceNavigator myOccurenceNavigator = new MyOccurenceNavigator();

    private volatile @Nullable HierarchyView myCurrentView;
    private volatile List<HierarchyNodeDescriptor> mySelection = List.of();
    private volatile Occurrences myOccurrences = Occurrences.NONE;
    private volatile boolean myCachedIsValidBase = true;
    private volatile boolean myDisposed;

    private @Nullable Content myContent;
    private @Nullable Future<?> myScrollFuture;
    private @Nullable Future<?> myUpdateFuture;
    private int myViewRequest;
    private int myOccurrencesRequest;
    private boolean mySelectedByCode;

    @RequiredUIAccess
    @SuppressWarnings("unchecked")
    public UnifiedHierarchyBrowser(Project project, HierarchyModel<? extends PsiElement> model) {
        myProject = project;
        myModel = (HierarchyModel<PsiElement>) model;
        myBasePointer = SmartPointerManager.getInstance(project).createSmartPsiElementPointer(myModel.getTarget());

        for (HierarchyViewType viewType : myModel.getViewTypes()) {
            myViewTypes.put(viewType.getId(), viewType);
        }

        HierarchyBrowserManager.State state = HierarchyBrowserManager.getInstance(project).getState();
        for (HierarchyOption option : myModel.getOptions()) {
            myOptionStates.put(option.getId(), state.OPTIONS.getOrDefault(option.getId(), option.getDefaultValue()));
        }

        myExecutor = project.getApplication().getInstance(ApplicationTreeExecutorFactory.class).forBackgroundThreadWithReadAction(this);

        ActionToolbar toolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(myModel.getKind().getActionPlace(), createToolbarActions(), ActionToolbar.Style.HORIZONTAL);
        toolbar.setTargetUIComponent(myContentLayout);

        Component legend = createLegend();
        if (legend != null) {
            myContentLayout.bottom(legend);
        }
        myRootLayout.top(toolbar.getUIComponent());
        myRootLayout.center(myContentLayout);
        myRootLayout.putUserData(UiDataProvider.KEY, this);

        UiThreadPsiTreeChangeListener.register(project, new MyPsiTreeChangeListener(), this);
        FileStatusManager.getInstance(project).addFileStatusListener(new MyFileStatusListener(), this);
    }

    // region HierarchyBrowser

    @Override
    public Project getProject() {
        return myProject;
    }

    @Override
    public HierarchyModel<? extends PsiElement> getModel() {
        return myModel;
    }

    @Override
    public @Nullable HierarchyViewType getCurrentViewType() {
        HierarchyView view = myCurrentView;
        return view == null ? null : view.myViewType;
    }

    @Override
    @RequiredReadAction
    public HierarchyViewType correctViewType(HierarchyViewType viewType) {
        return myModel.correctViewType(viewType);
    }

    @Override
    @RequiredReadAction
    public boolean isViewTypeEnabled(HierarchyViewType viewType) {
        return myViewTypes.containsKey(viewType.getId()) && myModel.isViewTypeEnabled(viewType) && isValidBase();
    }

    @Override
    public void changeViewType(HierarchyViewType viewType) {
        getUIAccess().giveIfNeed(() -> changeView(viewType, true));
    }

    @Override
    public void changeToDefaultView(boolean requestFocus) {
        getUIAccess().giveIfNeed(() -> {
            int request = ++myViewRequest;
            // any of the trees will do, the task only has to run in background
            Tree<NodeDescriptor> tree = getOrCreateView(myViewTypes.values().iterator().next()).myTree;
            myExecutor.execute(tree, () -> myModel.correctViewType(myModel.getDefaultViewType())).whenCompleteAsync(
                (viewType, error) -> {
                    if (error != null) {
                        LOG.warn("No default view", error);
                    }
                    // another view may have been chosen meanwhile
                    if (viewType != null && request == myViewRequest && !myDisposed) {
                        changeView(viewType, requestFocus);
                    }
                },
                getUIAccess()
            );
        });
    }

    @Override
    public @Nullable PsiElement getHierarchyBase() {
        return myBasePointer.getElement();
    }

    @Override
    public @Nullable PsiElement getSelectedElement() {
        List<HierarchyNodeDescriptor> selection = mySelection;
        return selection.isEmpty() ? null : selection.getFirst().getHierarchyElement();
    }

    @Override
    public PsiElement[] getAvailableElements() {
        HierarchyView view = myCurrentView;
        HierarchyTreeStructure structure = view == null ? null : view.getStructure();
        if (structure == null) {
            return PsiElement.EMPTY_ARRAY;
        }
        Set<PsiElement> result = new HashSet<>();
        collectElements(structure.getRootElement(), result);
        return result.toArray(PsiElement.EMPTY_ARRAY);
    }

    private static void collectElements(Object node, Set<PsiElement> out) {
        if (!(node instanceof HierarchyNodeDescriptor descriptor)) {
            return;
        }
        PsiElement element = descriptor.getHierarchyElement();
        if (element != null) {
            out.add(element.getNavigationElement());
        }
        Object[] children = descriptor.getCachedChildren();
        if (children != null) {
            for (Object child : children) {
                collectElements(child, out);
            }
        }
    }

    @Override
    @RequiredReadAction
    public boolean isApplicableElement(PsiElement element) {
        return myModel.isApplicableElement(element);
    }

    @Override
    @RequiredReadAction
    public boolean canBeBase(PsiElement element) {
        return myModel.canBeBase(element);
    }

    @Override
    @RequiredReadAction
    public LocalizeValue getBaseOnThisText(PsiElement element) {
        return myModel.getBaseOnThisText(element);
    }

    @Override
    public void setContent(@Nullable Content content) {
        myContent = content;
    }

    @Override
    public Component getUIComponent() {
        return myRootLayout;
    }

    @Override
    public void dispose() {
        myDisposed = true;
        if (myScrollFuture != null) {
            myScrollFuture.cancel(false);
        }
        if (myUpdateFuture != null) {
            myUpdateFuture.cancel(false);
        }
    }

    // endregion

    // region views

    /**
     * The project may be moved to another ui while the browser lives, so the one it has now is always asked for.
     */
    private UIAccess getUIAccess() {
        return myProject.getUIAccess();
    }

    @RequiredUIAccess
    private HierarchyView getOrCreateView(HierarchyViewType viewType) {
        return myViews.computeIfAbsent(viewType.getId(), id -> new HierarchyView(viewType));
    }

    @RequiredUIAccess
    private void changeView(HierarchyViewType viewType, boolean requestFocus) {
        if (myDisposed) {
            return;
        }
        myViewRequest++;
        HierarchyViewType knownType = myViewTypes.get(viewType.getId());
        HierarchyView view = getOrCreateView(knownType == null ? myViewTypes.values().iterator().next() : knownType);

        HierarchyView oldView = myCurrentView;
        if (oldView != view) {
            if (oldView != null) {
                myContentLayout.remove(oldView.myComponent);
            }
            myCurrentView = view;
            myContentLayout.center(view.myComponent);
            if (view.myShown) {
                selectionChanged(view);
            }
            else {
                view.myShown = true;
                mySelection = List.of();
                view.selectBase();
            }
        }
        updateContentName(view);

        if (requestFocus) {
            view.myTree.focus();
        }
    }

    @RequiredUIAccess
    private void updateContentName(HierarchyView view) {
        if (myContent == null) {
            return;
        }
        myExecutor.execute(view.myTree, () -> {
            PsiElement element = myBasePointer.getElement();
            return element == null || !myModel.isApplicableElement(element)
                ? LocalizeValue.empty()
                : myModel.getContentDisplayName(view.myViewType, element);
        }).whenCompleteAsync((name, error) -> {
            Content content = myContent;
            if (name != null && name.isNotEmpty() && content != null && view == myCurrentView && !myDisposed) {
                content.setDisplayName(name.get());
            }
        }, getUIAccess());
    }

    @RequiredReadAction
    private boolean isValidBase() {
        if (PsiDocumentManager.getInstance(myProject).getUncommittedDocuments().length > 0) {
            return myCachedIsValidBase;
        }

        PsiElement element = myBasePointer.getElement();
        boolean isValidBase = element != null && element.isValid() && myModel.isApplicableElement(element);
        myCachedIsValidBase = isValidBase;
        return isValidBase;
    }

    /**
     * Builds the hierarchy again.
     */
    private void refresh(boolean currentViewOnly) {
        PsiDocumentManager.getInstance(myProject).performLaterWhenAllCommitted(() -> getUIAccess().giveIfNeed(() -> {
            HierarchyView current = myCurrentView;
            if (myDisposed || current == null) {
                return;
            }
            for (HierarchyView view : myViews.values()) {
                if (view == current) {
                    view.rebuild();
                }
                else if (!currentViewOnly) {
                    // it is built again when it is shown
                    view.drop();
                }
            }
        }));
    }

    /**
     * What the nodes show is read again, the nodes stay. Several changes in a row are one update.
     */
    @RequiredUIAccess
    private void updateLater() {
        if (myDisposed || myUpdateFuture != null) {
            return;
        }
        myUpdateFuture = getUIAccess().getScheduler().schedule(() -> {
            myUpdateFuture = null;
            HierarchyView view = myCurrentView;
            if (view != null && !myDisposed && !myProject.isDisposed()) {
                view.myTree.refreshAll();
            }
        }, UPDATE_DELAY_MILLIS, TimeUnit.MILLISECONDS);
    }

    private final class HierarchyView {
        /**
         * @param structure null if the model has nothing to show
         */
        private record Built(int revision, @Nullable HierarchyTreeStructure structure) {
        }

        private final HierarchyViewType myViewType;
        private final Tree<NodeDescriptor> myTree;
        private final Component myComponent;

        private volatile HierarchyScope myScope;
        // it changes when what was built before is no longer wanted
        private volatile int myRevision;
        private volatile @Nullable Built myBuilt;
        private boolean myShown;

        @RequiredUIAccess
        private HierarchyView(HierarchyViewType viewType) {
            myViewType = viewType;
            myScope = HierarchyScopes.find(myProject, HierarchyBrowserManager.getInstance(myProject).getState().SCOPE);

            myTree = Tree.create(new HierarchyTreeModel(this), myExecutor);
            Disposer.register(UnifiedHierarchyBrowser.this, myTree.destroyHook());
            myTree.setAllowMultipleSelect(true);
            myTree.setSpeedSearchConverter(node -> node.getValue() == null ? "" : node.getValue().toString());
            myTree.addSelectListener(event -> selectionChanged(this));
            myTree.addExpandListener(event -> updateOccurrences(this));
            myTree.addContextMenuListener(UnifiedHierarchyBrowser.this::showContextMenu);
            myComponent = ScrollableLayout.create(myTree);

            DumbAwareAction.create(event -> navigateToSelected(true))
                .registerCustomShortcutSet(CommonShortcuts.ENTER, myTree, UnifiedHierarchyBrowser.this);
            new RefreshAction().registerCustomShortcutSet(
                ActionManager.getInstance().getAction(IdeActions.ACTION_REFRESH).getShortcutSet(),
                myTree,
                UnifiedHierarchyBrowser.this
            );
            ShortcutSet baseOnThis = BaseOnThisElementAction.findShortcutSet(myModel.getKind().getShortcutActionId());
            if (baseOnThis != null) {
                new BaseOnThisElementAction().registerCustomShortcutSet(baseOnThis, myTree, UnifiedHierarchyBrowser.this);
            }
        }

        private @Nullable HierarchyTreeStructure getStructure() {
            Built built = myBuilt;
            return built == null || built.revision() != myRevision ? null : built.structure();
        }

        @RequiredReadAction
        private @Nullable HierarchyTreeStructure getOrCreateStructure() {
            int revision = myRevision;
            Built built = myBuilt;
            if (built == null || built.revision() != revision) {
                built = new Built(revision, createStructure());
                myBuilt = built;
            }
            return built.structure();
        }

        @RequiredReadAction
        private @Nullable HierarchyTreeStructure createStructure() {
            PsiElement element = myBasePointer.getElement();
            if (element == null || !element.isValid() || !myModel.isApplicableElement(element)) {
                return null;
            }
            HierarchyScope scope = myModel.isScopeSupported() ? myScope : null;
            return myModel.createTreeStructure(new RequestImpl(myProject, element, myViewType, scope, Map.copyOf(myOptionStates)));
        }

        @RequiredUIAccess
        private void drop() {
            myRevision++;
            myShown = false;
            myTree.refreshAll();
        }

        @RequiredUIAccess
        private void rebuild() {
            myRevision++;
            myTree.refreshAll().whenCompleteAsync((result, error) -> selectBase(), getUIAccess());
        }

        /**
         * Selects and opens the element the hierarchy was asked for, it may be below the root.
         */
        @RequiredUIAccess
        private void selectBase() {
            TreeNode<NodeDescriptor> root = myDisposed ? null : myTree.getRootNode();
            if (root == null) {
                return;
            }
            int revision = myRevision;
            root.findChild(value -> true).thenComposeAsync(first -> {
                HierarchyTreeStructure structure = getStructure();
                if (first == null || structure == null) {
                    return CompletableFuture.completedFuture(null);
                }
                List<NodeDescriptor> path = new ArrayList<>();
                for (NodeDescriptor node = structure.getBaseDescriptor(); node != null; node = node.getParentDescriptor()) {
                    path.add(node);
                }
                Collections.reverse(path);
                return findNode(root, path, 0);
            }, getUIAccess()).whenCompleteAsync((node, error) -> {
                if (error != null) {
                    LOG.warn("The base of the hierarchy is not found", error);
                }
                if (node != null && !myDisposed && revision == myRevision) {
                    mySelectedByCode = true;
                    myTree.select(node);
                    myTree.expand(node);
                }
            }, getUIAccess());
        }

        private static CompletableFuture<@Nullable TreeNode<NodeDescriptor>> findNode(
            TreeNode<NodeDescriptor> parent,
            List<NodeDescriptor> path,
            int index
        ) {
            NodeDescriptor value = path.get(index);
            return parent.findChild(child -> child == value).thenCompose(
                node -> node == null || index == path.size() - 1
                    ? CompletableFuture.completedFuture(node)
                    : findNode(node, path, index + 1)
            );
        }
    }

    private final class HierarchyTreeModel implements TreeModel<NodeDescriptor> {
        private final HierarchyView myView;

        private HierarchyTreeModel(HierarchyView view) {
            myView = view;
        }

        @Override
        @RequiredReadAction
        public void buildChildren(
            Function<NodeDescriptor, TreeNode<NodeDescriptor>> nodeFactory,
            @Nullable NodeDescriptor parentValue
        ) {
            HierarchyTreeStructure structure = myView.getOrCreateStructure();
            if (structure == null) {
                return;
            }

            Object[] elements = parentValue == null
                ? new Object[]{structure.getRootElement()}
                : structure.getChildElements(parentValue.getElement());
            List<NodeDescriptor> descriptors = new ArrayList<>(elements.length);
            for (Object element : elements) {
                NodeDescriptor descriptor = structure.createDescriptor(element, parentValue);
                descriptor.update();
                descriptors.add(descriptor);
            }
            if (HierarchyBrowserManager.getInstance(myProject).getState().SORT_ALPHABETICALLY) {
                descriptors.sort(AlphaComparator.INSTANCE);
            }
            for (NodeDescriptor descriptor : descriptors) {
                addNode(nodeFactory, descriptor);
            }
        }

        private static void addNode(Function<NodeDescriptor, TreeNode<NodeDescriptor>> nodeFactory, NodeDescriptor descriptor) {
            List<TextPart> parts = new ArrayList<>();
            if (descriptor instanceof HierarchyNodeDescriptor hierarchyDescriptor) {
                SimpleColoredText text = new SimpleColoredText();
                hierarchyDescriptor.getHighlightedText().customize(text);
                for (int i = 0; i < text.getTexts().size(); i++) {
                    parts.add(new TextPart(text.getTexts().get(i), TextAttributeUtil.toTextAttribute(text.getAttributes().get(i))));
                }
            }
            else {
                parts.add(new TextPart(
                    StringUtil.notNullize(descriptor.getName()),
                    new TextAttribute(TextAttribute.STYLE_PLAIN, descriptor.getColor())
                ));
            }
            Image icon = descriptor.getIcon();

            TreeNode<NodeDescriptor> node = nodeFactory.apply(descriptor);
            if (!(descriptor instanceof HierarchyNodeDescriptor)) {
                node.setLeaf(true);
            }
            node.setRenderer((value, presentation) -> {
                presentation.withIcon(icon);
                for (TextPart part : parts) {
                    presentation.append(part.text(), part.attribute());
                }
            });
        }

        @Override
        public boolean isNeedBuildChildrenBeforeOpen(TreeNode<NodeDescriptor> node) {
            HierarchyTreeStructure structure = myView.getStructure();
            return structure != null && !structure.isAlwaysShowPlus();
        }

        @Override
        @RequiredUIAccess
        public boolean onDoubleClick(Tree<NodeDescriptor> tree, TreeNode<NodeDescriptor> node) {
            navigateToSelected(true);
            return false;
        }
    }

    // endregion

    // region selection

    @RequiredUIAccess
    private void selectionChanged(HierarchyView view) {
        if (myDisposed || view != myCurrentView) {
            return;
        }
        List<HierarchyNodeDescriptor> selection = new ArrayList<>();
        for (TreeNode<NodeDescriptor> node : view.myTree.getSelectedNodes()) {
            if (node.getValue() instanceof HierarchyNodeDescriptor descriptor) {
                selection.add(descriptor);
            }
        }
        mySelection = List.copyOf(selection);
        updateOccurrences(view);

        boolean selectedByCode = mySelectedByCode;
        mySelectedByCode = false;
        if (myScrollFuture != null) {
            myScrollFuture.cancel(false);
            myScrollFuture = null;
        }
        if (!selectedByCode && isAutoScrollToSource() && view.myTree.hasFocus()) {
            myScrollFuture = getUIAccess().getScheduler().schedule(() -> {
                if (!myDisposed && !myProject.isDisposed()) {
                    navigateToSelected(false);
                }
            }, SCROLL_DELAY_MILLIS, TimeUnit.MILLISECONDS);
        }
    }

    private boolean isAutoScrollToSource() {
        return HierarchyBrowserManager.getInstance(myProject).getState().IS_AUTOSCROLL_TO_SOURCE;
    }

    @RequiredUIAccess
    private void navigateToSelected(boolean requestFocus) {
        HierarchyView view = myCurrentView;
        List<HierarchyNodeDescriptor> selection = mySelection;
        if (view == null || selection.isEmpty()) {
            return;
        }
        myExecutor.execute(view.myTree, () -> getNavigatable(selection.getFirst())).whenCompleteAsync((navigatable, error) -> {
            if (navigatable != null && !myDisposed) {
                NavigationRunner.navigate(myProject, navigatable, requestFocus);
            }
        }, getUIAccess());
    }

    @RequiredReadAction
    private static @Nullable Navigatable getNavigatable(HierarchyNodeDescriptor descriptor) {
        if (!descriptor.isValid()) {
            return null;
        }
        if (descriptor instanceof Navigatable navigatable) {
            return navigatable;
        }
        return descriptor.getHierarchyElement() instanceof NavigatablePsiElement element && element.isValid() ? element : null;
    }

    /**
     * Finds the nodes around the selected one, so the actions have nothing to read when they are asked.
     */
    @RequiredUIAccess
    private void updateOccurrences(HierarchyView view) {
        TreeNode<NodeDescriptor> root = view.myTree.getRootNode();
        if (myDisposed || view != myCurrentView || root == null) {
            return;
        }
        int request = ++myOccurrencesRequest;
        List<TreeNode<NodeDescriptor>> nodes = new ArrayList<>();
        collectLoadedNodes(root, nodes);
        int selected = nodes.indexOf(view.myTree.getSelectedNode());

        myExecutor.execute(view.myTree, () -> {
            Occurrence next = findOccurrence(nodes, selected + 1, 1);
            Occurrence previous = findOccurrence(nodes, selected - 1, -1);
            return new Occurrences(
                next == null ? null : nodes.get(next.index()),
                next == null ? null : next.target(),
                previous == null ? null : nodes.get(previous.index()),
                previous == null ? null : previous.target()
            );
        }).whenCompleteAsync((occurrences, error) -> {
            if (request == myOccurrencesRequest && !myDisposed) {
                myOccurrences = occurrences == null ? Occurrences.NONE : occurrences;
            }
        }, getUIAccess());
    }

    private static void collectLoadedNodes(TreeNode<NodeDescriptor> parent, List<TreeNode<NodeDescriptor>> out) {
        for (TreeNode<NodeDescriptor> child : parent.getLoadedChildren()) {
            out.add(child);
            collectLoadedNodes(child, out);
        }
    }

    @RequiredReadAction
    private @Nullable Occurrence findOccurrence(List<TreeNode<NodeDescriptor>> nodes, int from, int step) {
        for (int i = from; i >= 0 && i < nodes.size(); i += step) {
            Navigatable target = createOccurrenceTarget(nodes.get(i).getValue());
            if (target != null) {
                return new Occurrence(i, target);
            }
        }
        return null;
    }

    @RequiredReadAction
    private @Nullable Navigatable createOccurrenceTarget(@Nullable NodeDescriptor node) {
        PsiElement element = node instanceof HierarchyNodeDescriptor descriptor ? descriptor.getOpenFileElement() : null;
        VirtualFile file = element == null || !element.isValid() ? null : PsiUtilCore.getVirtualFile(element);
        if (file == null) {
            return null;
        }
        return OpenFileDescriptorFactory.getInstance(myProject).newBuilder(file).offset(element.getTextOffset()).build();
    }

    // endregion

    // region components and data

    @RequiredUIAccess
    private @Nullable Component createLegend() {
        List<HierarchyLegendEntry> legend = myModel.getLegend();
        if (legend.isEmpty()) {
            return null;
        }
        VerticalLayout layout = VerticalLayout.create();
        for (HierarchyLegendEntry entry : legend) {
            Label label = Label.create(entry.text());
            label.setImage(entry.icon());
            layout.add(label);
        }
        return layout;
    }

    private ActionGroup createToolbarActions() {
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        if (myViewTypes.size() > 1) {
            for (HierarchyViewType viewType : myViewTypes.values()) {
                group.add(new ChangeViewTypeAction(viewType));
            }
        }
        group.add(new AlphaSortAction());
        for (HierarchyOption option : myModel.getOptions()) {
            group.add(new ToggleOptionAction(option));
        }
        if (myModel.isScopeSupported()) {
            group.add(new ChangeScopeAction());
        }
        group.add(new RefreshAction());
        group.add(new AutoScrollToSourceAction());
        group.add(ActionManager.getInstance().getAction(IdeActions.ACTION_EXPAND_ALL));
        group.add(ToolWindowActions.getPinAction());
        group.add(new CloseAction());
        group.add(new ContextHelpAction(HELP_ID));
        return group.build();
    }

    @RequiredUIAccess
    private void showContextMenu(ContextMenuEvent event) {
        String groupId = myModel.getPopupActionGroupId();
        if (StringUtil.isEmpty(groupId)) {
            return;
        }
        ActionManager actionManager = ActionManager.getInstance();
        if (!(actionManager.getAction(groupId) instanceof ActionGroup group)) {
            LOG.warn("Hierarchy popup action group is not registered: " + groupId);
            return;
        }
        ActionPopupMenu menu = actionManager.createActionPopupMenu(myModel.getKind().getPopupPlace(), group);
        menu.setTargetComponent(event.getComponent());
        menu.show(event.getComponent(), event.getInputDetails().getX(), event.getInputDetails().getY());
    }

    @Override
    public void uiDataSnapshot(DataSink sink) {
        sink.set(Project.KEY, myProject);
        sink.set(HierarchyBrowser.KEY, this);
        sink.set(HelpManager.HELP_ID, HELP_ID);
        sink.set(OccurenceNavigator.KEY, myOccurenceNavigator);

        HierarchyView view = myCurrentView;
        if (view != null) {
            sink.set(PlatformDataKeys.TREE_EXPANDER, TreeExpander.of(view.myTree));
        }

        List<HierarchyNodeDescriptor> selection = mySelection;
        sink.lazy(PsiElement.KEY, () -> {
            PsiElement element = selection.isEmpty() ? null : selection.getFirst().getHierarchyElement();
            return element != null && element.isValid() ? element : null;
        });
        sink.lazy(PsiElement.KEY_OF_ARRAY, () -> {
            List<PsiElement> elements = new ArrayList<>();
            for (HierarchyNodeDescriptor descriptor : selection) {
                PsiElement element = descriptor.getHierarchyElement();
                if (element != null) {
                    elements.add(element);
                }
            }
            return PsiUtilCore.toPsiElementArray(elements);
        });
        sink.lazy(Navigatable.KEY, () -> selection.isEmpty() ? null : getNavigatable(selection.getFirst()));
        sink.lazy(Navigatable.KEY_OF_ARRAY, () -> selection.stream()
            .map(UnifiedHierarchyBrowser::getNavigatable)
            .filter(Objects::nonNull)
            .toArray(Navigatable[]::new));
        if (selection.size() == 1 && selection.getFirst().canBeDeleted()) {
            sink.set(DeleteProvider.KEY, PsiActionSupportFactory.getInstance().createPsiBasedDeleteProvider());
        }

        myModel.uiDataSnapshot(sink, selection);
    }

    // endregion

    private final class MyPsiTreeChangeListener extends PsiTreeChangeAdapter {
        @Override
        public void childAdded(PsiTreeChangeEvent event) {
            updateLater();
        }

        @Override
        public void childRemoved(PsiTreeChangeEvent event) {
            updateLater();
        }

        @Override
        public void childReplaced(PsiTreeChangeEvent event) {
            updateLater();
        }

        @Override
        public void childMoved(PsiTreeChangeEvent event) {
            updateLater();
        }

        @Override
        public void childrenChanged(PsiTreeChangeEvent event) {
            updateLater();
        }

        @Override
        public void propertyChanged(PsiTreeChangeEvent event) {
            updateLater();
        }
    }

    private final class MyFileStatusListener implements FileStatusListener {
        @Override
        public void fileStatusesChanged() {
            getUIAccess().giveIfNeed(UnifiedHierarchyBrowser.this::updateLater);
        }

        @Override
        public void fileStatusChanged(VirtualFile virtualFile) {
            getUIAccess().giveIfNeed(UnifiedHierarchyBrowser.this::updateLater);
        }
    }

    private final class MyOccurenceNavigator implements OccurenceNavigator {
        @Override
        public boolean hasNextOccurence() {
            return myOccurrences.nextTarget() != null;
        }

        @Override
        public boolean hasPreviousOccurence() {
            return myOccurrences.previousTarget() != null;
        }

        @Override
        @RequiredUIAccess
        public @Nullable OccurenceInfo goNextOccurence() {
            return go(myOccurrences.next(), myOccurrences.nextTarget());
        }

        @Override
        @RequiredUIAccess
        public @Nullable OccurenceInfo goPreviousOccurence() {
            return go(myOccurrences.previous(), myOccurrences.previousTarget());
        }

        @RequiredUIAccess
        private @Nullable OccurenceInfo go(@Nullable TreeNode<NodeDescriptor> node, @Nullable Navigatable target) {
            HierarchyView view = myCurrentView;
            if (node == null || target == null || view == null) {
                return null;
            }
            // they are around the old place until the new node is selected
            myOccurrences = Occurrences.NONE;
            mySelectedByCode = true;
            view.myTree.select(node);
            return new OccurenceInfo(target, -1, -1);
        }

        @Override
        public String getNextOccurenceActionName() {
            return myModel.getKind().getNextOccurrenceText().get();
        }

        @Override
        public String getPreviousOccurenceActionName() {
            return myModel.getKind().getPreviousOccurrenceText().get();
        }
    }

    // region actions

    private final class AlphaSortAction extends ToggleAction {
        private AlphaSortAction() {
            super(
                LanguageEditorLocalize.actionSortAlphabetically(),
                LanguageEditorLocalize.actionSortAlphabetically(),
                PlatformIconGroup.objectbrowserSorted()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent event) {
            return HierarchyBrowserManager.getInstance(myProject).getState().SORT_ALPHABETICALLY;
        }

        @Override
        @RequiredUIAccess
        public void setSelected(AnActionEvent event, boolean flag) {
            HierarchyBrowserManager.getInstance(myProject).getState().SORT_ALPHABETICALLY = flag;
            for (HierarchyView view : myViews.values()) {
                view.myTree.refreshAll();
            }
        }
    }

    private final class ToggleOptionAction extends ToggleAction {
        private final HierarchyOption myOption;

        private ToggleOptionAction(HierarchyOption option) {
            super(option.getText(), LocalizeValue.empty(), option.getIcon());
            myOption = option;
        }

        @Override
        public boolean isSelected(AnActionEvent event) {
            return myOptionStates.getOrDefault(myOption.getId(), myOption.getDefaultValue());
        }

        @Override
        @RequiredUIAccess
        public void setSelected(AnActionEvent event, boolean flag) {
            myOptionStates.put(myOption.getId(), flag);
            HierarchyBrowserManager.getInstance(myProject).getState().OPTIONS.put(myOption.getId(), flag);
            refresh(true);
        }
    }

    private final class RefreshAction extends DumbAwareAction {
        private RefreshAction() {
            super(LanguageEditorLocalize.actionRefresh(), LanguageEditorLocalize.actionRefresh(), PlatformIconGroup.actionsRefresh());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent event) {
            refresh(false);
        }
    }

    private final class AutoScrollToSourceAction extends DumbAwareToggleAction {
        private AutoScrollToSourceAction() {
            super(
                UILocalize.autoscrollToSourceActionName(),
                UILocalize.autoscrollToSourceActionDescription(),
                PlatformIconGroup.generalAutoscrolltosource()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent event) {
            return isAutoScrollToSource();
        }

        @Override
        @RequiredUIAccess
        public void setSelected(AnActionEvent event, boolean flag) {
            HierarchyBrowserManager.getInstance(myProject).getState().IS_AUTOSCROLL_TO_SOURCE = flag;
            if (flag) {
                navigateToSelected(false);
            }
        }
    }

    private final class CloseAction extends CloseTabToolbarAction {
        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent event) {
            Content content = myContent;
            if (content != null) {
                Objects.requireNonNull(content.getManager()).removeContent(content, true);
            }
        }

        @Override
        public void update(AnActionEvent event) {
            event.getPresentation().setVisible(myContent != null);
        }
    }

    private final class ChangeScopeAction extends ComboBoxAction {
        @Override
        public void update(AnActionEvent event) {
            HierarchyView view = myCurrentView;
            Presentation presentation = event.getPresentation();
            presentation.setEnabled(view != null && myModel.isScopeApplicable(view.myViewType));
            presentation.setText(
                view == null
                    ? LanguageEditorLocalize.labelScope()
                    : LocalizeValue.join(LanguageEditorLocalize.labelScope(), LocalizeValue.space(), view.myScope.getPresentableName())
            );
        }

        @Override
        protected ActionGroup createPopupActionGroup(DataContext context) {
            ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
            for (HierarchyScope scope : getValidScopes()) {
                group.add(DumbAwareAction.create(scope.getPresentableName(), event -> selectScope(scope)));
            }
            group.add(DumbAwareAction.create(LanguageEditorLocalize.hierarchyScopeConfigure(), event -> configureScopes()));
            return group.build();
        }

        private List<HierarchyScope> getValidScopes() {
            List<HierarchyScope> result = new ArrayList<>();
            result.add(ProductionHierarchyScope.INSTANCE);
            result.add(TestHierarchyScope.INSTANCE);
            result.add(AllHierarchyScope.INSTANCE);
            result.add(ThisClassHierarchyScope.INSTANCE);
            for (NamedScopesHolder holder : NamedScopesHolder.getAllNamedScopeHolders(myProject)) {
                // predefined scopes already included
                for (NamedScope scope : holder.getEditableScopes()) {
                    result.add(new NamedHierarchyScope(scope));
                }
            }
            return result;
        }

        @RequiredUIAccess
        private void selectScope(HierarchyScope scope) {
            HierarchyView view = myCurrentView;
            if (view == null) {
                return;
            }
            view.myScope = scope;
            HierarchyBrowserManager.getInstance(myProject).getState().SCOPE = scope.getId();
            // scope is kept per type so other views doesn't need to be refreshed
            refresh(true);
        }

        @RequiredUIAccess
        private void configureScopes() {
            myProject.getApplication()
                .getInstance(FindApiInternal.class)
                .openScopeConfigurable(myProject, null)
                .whenCompleteAsync((result, error) -> {
                    HierarchyView view = myCurrentView;
                    if (!myDisposed && view != null && !getValidScopes().contains(view.myScope)) {
                        selectScope(AllHierarchyScope.INSTANCE);
                    }
                }, getUIAccess());
        }
    }

    // endregion
}
