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
package consulo.ide.impl.idea.usages.impl;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.HelpManager;
import consulo.application.ReadAction;
import consulo.application.internal.ProgressWrapper;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.component.extension.ExtensionPoint;
import consulo.component.messagebus.MessageBusConnection;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.editor.PlatformDataKeys;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiInvalidElementAccessException;
import consulo.localize.LocalizeValue;
import consulo.navigation.ItemPresentation;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRunner;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.project.event.DumbModeListener;
import consulo.ui.Component;
import consulo.ui.MessageBoxes;
import consulo.ui.TextAttribute;
import consulo.ui.TextEffect;
import consulo.ui.TextItemPresentation;
import consulo.ui.Tree;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.ex.CopyProvider;
import consulo.ui.ex.OccurenceNavigator;
import consulo.ui.ex.TextCopyProvider;
import consulo.ui.ex.TreeExpander;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.ActionPopupMenu;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.CommonActionsManager;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.CustomActionsSchema;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.ExporterToTextFile;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.content.Content;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.undoRedo.CommandProcessor;
import consulo.usage.Usage;
import consulo.usage.UsageInfo2UsageAdapter;
import consulo.usage.UsageInfo;
import consulo.usage.UsageSearcher;
import consulo.usage.UsageTarget;
import consulo.usage.UsageView;
import consulo.usage.UsageViewContentManager;
import consulo.usage.UsageViewManager;
import consulo.usage.UsageViewPresentation;
import consulo.usage.UsageViewSettings;
import consulo.usage.impl.internal.UsageContextPanels;
import consulo.usage.internal.UsageDataUtil;
import consulo.usage.internal.UsageViewElementsListener;
import consulo.usage.localize.UsageLocalize;
import consulo.usage.rule.PsiElementUsage;
import consulo.usage.rule.UsageFilteringRuleListener;
import consulo.usage.rule.UsageInFile;
import consulo.usage.rule.UsageInFiles;
import consulo.util.lang.Pair;
import consulo.virtualFileSystem.ReadonlyStatusHandler;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The usage view of the unified frontends: the searched targets, then the usages, grouped and filtered by the rules which are turned on,
 * with a preview of the selected usage.
 *
 * @author VISTALL
 * @since 2026-11-10
 */
public class UnifiedUsageViewImpl implements UsageViewInternal {
    private static final int EXPAND_ALL_LIMIT = 1000;
    private static final int UPDATE_DELAY_MILLIS = 300;

    private final Project myProject;
    private final UsageViewPresentation myPresentation;
    private final UsageTarget[] myTargets;
    private final @Nullable Supplier<UsageSearcher> myUsageSearcherFactory;
    private final UIAccess myUIAccess;

    private final UnifiedUsageTargetsGroup myTargetsGroup;
    private final Map<UsageTarget, UnifiedUsagePresentation> myTargetPresentations = new LinkedHashMap<>();
    private final UnifiedUsageTree myUsageTree;
    private final UsageNavigator myUsageNavigator = new UsageNavigator();

    private final List<AnAction> myLowerPaneActions = new ArrayList<>();
    private final List<ExcludeListener> myExcludeListeners = new ArrayList<>();
    private final AtomicBoolean myRefreshScheduled = new AtomicBoolean();
    private final AtomicBoolean myUpdateScheduled = new AtomicBoolean();

    private volatile boolean mySearchInProgress = true;
    private volatile boolean myDisposed;
    private volatile boolean myChangesDetected;
    private volatile @Nullable ProgressIndicator myAssociatedProgress;
    private @Nullable Runnable myRerunAction;
    private @Nullable BooleanSupplier myRerunEnabled;
    private @Nullable Content myContent;

    private @Nullable Tree<Object> myTree;
    private @Nullable DockLayout myRootLayout;
    private @Nullable TwoComponentSplitLayout mySplitLayout;
    private @Nullable UsageContextPanels myContextPanels;
    private @Nullable Component myAdditionalComponent;
    private @Nullable DockLayout myLowerPane;

    public UnifiedUsageViewImpl(
        Project project,
        UsageViewPresentation presentation,
        UsageTarget[] targets,
        @Nullable Supplier<UsageSearcher> usageSearcherFactory
    ) {
        myProject = project;
        myPresentation = presentation;
        myTargets = targets;
        myUsageSearcherFactory = usageSearcherFactory;
        myUIAccess = project.getUIAccess();

        myTargetsGroup = new UnifiedUsageTargetsGroup(LocalizeValue.of(presentation.getTargetsNodeText()));
        myUsageTree = new UnifiedUsageTree(this, targets, () -> DumbService.isDumb(project), createRules());

        ReadAction.run(() -> {
            for (UsageTarget target : targets) {
                updateTargetPresentation(target);
            }
        });

        UsageModelTracker modelTracker = new UsageModelTracker(project);
        Disposer.register(this, modelTracker);
        modelTracker.addListener(isPropertyChange -> {
            if (!isPropertyChange) {
                myChangesDetected = true;
            }
            schedulePresentationsUpdate();
        }, this);

        MessageBusConnection connection = project.getMessageBus().connect(this);
        connection.subscribe(UsageFilteringRuleListener.class, this::rulesChanged);
        connection.subscribe(DumbModeListener.class, new DumbModeListener() {
            @Override
            public void exitDumbMode() {
                // some of the rules need the index
                rulesChanged();
            }
        });
    }

    private UnifiedUsageTree.Rules createRules() {
        UsageViewSettings settings = UsageViewSettings.getInstance();
        return new UnifiedUsageTree.Rules(
            UsageViewRules.getActiveGroupingRules(myProject, settings),
            UsageViewRules.getActiveFilteringRules(myProject),
            myPresentation.isMergeDupLinesAvailable() && settings.isFilterDuplicatedLine()
        );
    }

    @RequiredReadAction
    private static UnifiedUsagePresentation createTargetPresentation(UsageTarget target) {
        if (!target.isValid()) {
            return UnifiedUsagePresentation.of(null, "", null, false, false);
        }
        ItemPresentation presentation = target.getPresentation();
        return UnifiedUsagePresentation.of(
            presentation == null ? null : presentation.getIcon(),
            presentation == null ? String.valueOf(target.getName()) : presentation.getPresentableText().get(),
            null,
            true,
            target.isReadOnly()
        );
    }

    @Override
    @RequiredUIAccess
    public Content addContent(UsageViewPresentation presentation) {
        Content content = UsageViewContentManager.getInstance(myProject).addContent(
            presentation.getTabText(),
            presentation.getTabName(),
            presentation.getToolwindowTitle(),
            true,
            getUIComponent(),
            presentation.isOpenInNewTab(),
            true
        );
        content.putUserData(UsageView.USAGE_VIEW_KEY, this);
        myContent = content;
        return content;
    }

    @Override
    @RequiredUIAccess
    public Component getUIComponent() {
        DockLayout rootLayout = myRootLayout;
        if (rootLayout != null) {
            return rootLayout;
        }

        Tree<Object> tree = Tree.create(new UsageTreeModel());
        tree.setAllowMultipleSelect(true);
        tree.setSpeedSearchConverter(node -> toSearchText(node.getValue()));
        tree.addSelectListener(event -> updatePreview());
        DumbAwareAction.create(e -> navigateToSelected(false)).registerCustomShortcutSet(CommonShortcuts.ENTER, tree, this);
        tree.addContextMenuListener(this::showContextMenu);
        myTree = tree;

        TwoComponentSplitLayout splitLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        splitLayout.setFirstComponent(ScrollableLayout.create(tree));
        splitLayout.addSplitProportionChangedListener(
            event -> UsageViewSettings.getInstance().setPreviewUsagesSplitterProportion(event.getProportion() / 100f)
        );
        mySplitLayout = splitLayout;
        updatePreviewPanel();

        rootLayout = DockLayout.create();
        rootLayout.center(splitLayout);
        rootLayout.left(createToolbar(rootLayout, tree).getUIComponent());
        rootLayout.putUserData(UiDataProvider.KEY, this::uiDataSnapshot);
        myRootLayout = rootLayout;

        if (myPresentation.isShowCancelButton()) {
            myLowerPaneActions.add(0, DumbAwareAction.create(UsageLocalize.usageViewCancelButton(), e -> close()));
        }
        rebuildLowerPane();
        return rootLayout;
    }

    @RequiredUIAccess
    private ActionToolbar createToolbar(Component target, Tree<Object> tree) {
        CommonActionsManager actionsManager = CommonActionsManager.getInstance();
        TreeExpander treeExpander = new UsageTreeExpander(tree);

        ActionGroup.Builder group = ActionGroup.newImmutableBuilder()
            .add(ActionManager.getInstance().getAction("UsageView.Rerun"))
            .add(actionsManager.createPrevOccurenceAction(myUsageNavigator))
            .add(actionsManager.createNextOccurenceAction(myUsageNavigator))
            .addSeparator()
            .add(createGroupByGroup(tree));
        for (AnAction action : UsageViewRules.createFilteringActions(myProject, this)) {
            group.add(withShortcut(action, tree));
        }
        group.add(withShortcut(actionsManager.createExpandAllAction(treeExpander), tree))
            .add(withShortcut(actionsManager.createCollapseAllAction(treeExpander), tree))
            .addSeparator()
            .add(new PreviewUsageAction(myPresentation, this::updatePreviewPanel));
        if (ShowUsageViewSettingsAction.isAvailable(myTargets)) {
            group.addSeparator().add(withShortcut(new ShowUsageViewSettingsAction(myProject, myTargets), tree));
        }

        ActionToolbar toolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(ActionPlaces.USAGE_VIEW_TOOLBAR, group.build(), ActionToolbar.Style.VERTICAL);
        toolbar.setTargetUIComponent(target);
        toolbar.updateActionsAsync();
        return toolbar;
    }

    @RequiredUIAccess
    private ActionGroup createGroupByGroup(Tree<Object> tree) {
        ActionGroup.Builder builder = ActionGroup.newImmutableBuilder().text(UsageLocalize.actionGroupByTitle()).setPopup();
        List<AnAction> groupingActions = UsageViewRules.createGroupingActions(myProject, this);
        if (!groupingActions.isEmpty()) {
            builder.addSeparator(UsageLocalize.actionGroupByTitle());
            for (AnAction action : groupingActions) {
                builder.add(withShortcut(action, tree));
            }
            builder.addSeparator();
        }
        if (myPresentation.isMergeDupLinesAvailable()) {
            builder.add(withShortcut(new MergeSameLineUsagesAction(), tree));
        }
        ActionGroup group = builder.build();
        group.getTemplatePresentation().setIcon(PlatformIconGroup.actionsGroupby());
        return group;
    }

    /**
     * Lets the shortcut of the action work while the tree is focused.
     */
    @RequiredUIAccess
    private AnAction withShortcut(AnAction action, Tree<Object> tree) {
        action.registerCustomShortcutSet(tree, this);
        return action;
    }

    @RequiredUIAccess
    private void showContextMenu(ContextMenuEvent event) {
        CustomActionsSchema.getCorrectedActionAsync(IdeActions.GROUP_USAGE_VIEW_POPUP).whenCompleteAsync((action, error) -> {
            Tree<Object> tree = myTree;
            if (myDisposed || tree == null || !(action instanceof ActionGroup group)) {
                return;
            }
            ActionPopupMenu menu = ActionManager.getInstance().createActionPopupMenu(ActionPlaces.USAGE_VIEW_POPUP, group);
            menu.setTargetComponent(tree);
            menu.show(event.getComponent(), event.getInputDetails().getX(), event.getInputDetails().getY());
        }, myUIAccess);
    }

    @RequiredUIAccess
    private void rebuildLowerPane() {
        DockLayout rootLayout = myRootLayout;
        if (rootLayout == null) {
            return;
        }
        DockLayout oldLowerPane = myLowerPane;
        if (oldLowerPane != null) {
            rootLayout.remove(oldLowerPane);
            myLowerPane = null;
        }
        if (myLowerPaneActions.isEmpty() && myAdditionalComponent == null) {
            return;
        }

        DockLayout lowerPane = DockLayout.create();
        if (myAdditionalComponent != null) {
            lowerPane.center(myAdditionalComponent);
        }
        if (!myLowerPaneActions.isEmpty()) {
            ActionToolbar toolbar = ActionToolbarFactory.getInstance().createActionToolbar(
                "UsageViewLowerPane",
                ActionGroup.newImmutableBuilder().addAll(myLowerPaneActions).build(),
                ActionToolbar.Style.BUTTON
            );
            toolbar.setTargetUIComponent(rootLayout);
            toolbar.updateActionsAsync();
            lowerPane.bottom(toolbar.getUIComponent());
        }
        myLowerPane = lowerPane;
        rootLayout.bottom(lowerPane);
    }

    @RequiredUIAccess
    private void uiDataSnapshot(DataSink sink) {
        sink.set(UsageView.USAGE_VIEW_KEY, this);
        sink.set(Project.KEY, myProject);
        sink.set(HelpManager.HELP_ID, UsageViewImpl.HELP_ID);
        sink.set(OccurenceNavigator.KEY, myUsageNavigator);
        sink.set(CopyProvider.KEY, new UsageCopyProvider());
        sink.set(PlatformDataKeys.EXPORTER_TO_TEXT_FILE, new UsageTextExporter());

        Tree<Object> tree = myTree;
        if (tree == null) {
            return;
        }
        sink.set(PlatformDataKeys.TREE_EXPANDER, new UsageTreeExpander(tree));

        List<Navigatable> navigatables = new ArrayList<>();
        List<UsageTarget> targets = new ArrayList<>();
        for (Object value : getSelectedValues()) {
            if (toNavigatable(value) instanceof Navigatable navigatable) {
                navigatables.add(navigatable);
            }
            if (value instanceof UsageTarget target) {
                targets.add(target);
            }
        }
        if (!navigatables.isEmpty()) {
            sink.set(Navigatable.KEY_OF_ARRAY, navigatables.toArray(Navigatable.EMPTY_ARRAY));
        }
        if (navigatables.size() == 1) {
            sink.set(Navigatable.KEY, navigatables.get(0));
        }
        UsageTarget[] targetArray = targets.isEmpty() ? null : targets.toArray(UsageTarget.EMPTY_ARRAY);
        if (targetArray != null) {
            sink.set(UsageView.USAGE_TARGETS_KEY, targetArray);
        }

        Set<Usage> selected = getSelectedUsages();
        Usage[] usageArray = selected.isEmpty() ? null : selected.toArray(Usage.EMPTY_ARRAY);
        if (usageArray != null) {
            sink.set(UsageView.USAGES_KEY, usageArray);
        }
        VirtualFile[] files = UsageDataUtil.provideVirtualFileArray(usageArray, targetArray);
        if (files != null) {
            sink.set(VirtualFile.KEY_OF_ARRAY, files);
        }
        sink.lazy(PsiElement.KEY_OF_ARRAY, () -> {
            List<PsiElement> elements = new ArrayList<>();
            for (Usage usage : selected) {
                PsiElement element = usage instanceof PsiElementUsage elementUsage ? elementUsage.getElement() : null;
                if (element != null) {
                    elements.add(element);
                }
            }
            return elements.toArray(PsiElement.ARRAY_FACTORY::create);
        });

        // a group knows its module, directory or class
        if (navigatables.size() == 1 && navigatables.get(0) instanceof UiDataProvider provider) {
            sink.uiDataSnapshot(provider);
        }
    }

    private static @Nullable Navigatable toNavigatable(Object value) {
        if (value instanceof UnifiedUsageLeaf leaf) {
            return leaf.getUsage();
        }
        if (value instanceof UnifiedUsageGroupNode group) {
            return group.getGroup();
        }
        return value instanceof UsageTarget target ? target : null;
    }

    @RequiredUIAccess
    private List<Object> getSelectedValues() {
        Tree<Object> tree = myTree;
        if (tree == null) {
            return List.of();
        }
        List<Object> values = new ArrayList<>();
        for (TreeNode<Object> node : tree.getSelectedNodes()) {
            Object value = node.getValue();
            if (value != null) {
                values.add(value);
            }
        }
        return values;
    }

    /**
     * @return whether there was something to navigate to
     */
    @RequiredUIAccess
    private boolean navigateToSelected(boolean requestFocus) {
        List<Object> values = getSelectedValues();
        if (values.size() != 1 || values.get(0) instanceof UnifiedUsageGroupNode) {
            return false;
        }
        Navigatable navigatable = toNavigatable(values.get(0));
        if (navigatable == null || !navigatable.calcNavigateOptions().canNavigate()) {
            return false;
        }
        NavigationRunner.navigate(myProject, navigatable, requestFocus).whenCompleteAsync((result, error) -> {
            if (error == null && !myProject.isDisposed() && navigatable instanceof Usage usage && usage.isValid()) {
                usage.highlightInEditor();
            }
        }, myUIAccess);
        return true;
    }

    /**
     * Shows or hides the preview, as it is set for the views of this kind.
     */
    @RequiredUIAccess
    private void updatePreviewPanel() {
        TwoComponentSplitLayout splitLayout = mySplitLayout;
        if (splitLayout == null || myDisposed) {
            return;
        }

        UsageContextPanels contextPanels = myContextPanels;
        if (contextPanels == null) {
            contextPanels = new UsageContextPanels(this);
            Disposer.register(this, contextPanels);
            myContextPanels = contextPanels;
        }

        boolean show = PreviewUsageAction.isPreviewUsages(myPresentation);
        if (show == contextPanels.isShown()) {
            return;
        }
        contextPanels.setShown(show);
        splitLayout.setSecondComponent(show ? contextPanels.getUIComponent() : null);
        if (show) {
            splitLayout.setProportion(Math.round(UsageViewSettings.getInstance().getPreviewUsagesSplitterProportion() * 100));
            updatePreview();
        }
    }

    @RequiredUIAccess
    private void updatePreview() {
        UsageContextPanels contextPanels = myContextPanels;
        if (contextPanels == null || !contextPanels.isShown()) {
            return;
        }
        List<UsageInfo> infos = new ArrayList<>();
        for (Usage usage : getSelectedUsages()) {
            if (usage instanceof UsageInfo2UsageAdapter adapter) {
                Collections.addAll(infos, adapter.getMergedInfos());
            }
        }
        contextPanels.updateLayout(infos.isEmpty() ? null : infos);
    }

    @Override
    public UsageTarget[] getTargets() {
        return myTargets;
    }

    @Override
    public void appendUsage(Usage usage) {
        if (myDisposed || !usage.isValid()) {
            return;
        }

        ExtensionPoint<UsageViewElementsListener> listeners =
            myProject.getApplication().getExtensionPoint(UsageViewElementsListener.class);
        listeners.forEach(listener -> listener.beforeUsageAdded(this, usage));

        if (!myUsageTree.append(usage)) {
            return;
        }
        if (myPresentation.isExcludeAvailable() && listeners.anyMatchSafe(listener -> listener.isExcludedByDefault(this, usage))) {
            myUsageTree.setExcluded(List.of(usage), true);
        }
        scheduleRefresh();
    }

    @Override
    public CompletableFuture<?> appendUsagesInBulk(Collection<? extends Usage> usages) {
        ReadAction.run(() -> {
            for (Usage usage : usages) {
                appendUsage(usage);
            }
        });
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public void removeUsage(Usage usage) {
        removeUsagesBulk(List.of(usage));
    }

    @Override
    public void removeUsagesBulk(Collection<Usage> usages) {
        myUsageTree.remove(usages);
        scheduleRefresh();
    }

    @Override
    public void includeUsages(Usage[] usages) {
        setExcluded(List.of(usages), false);
    }

    @Override
    public void excludeUsages(Usage[] usages) {
        setExcluded(List.of(usages), true);
    }

    private void setExcluded(Collection<Usage> usages, boolean excluded) {
        Set<Usage> changed = myUsageTree.setExcluded(usages, excluded);
        if (changed.isEmpty()) {
            return;
        }
        for (ExcludeListener listener : List.copyOf(myExcludeListeners)) {
            listener.fireExcluded(changed, excluded);
        }
        scheduleRefresh();
    }

    @Override
    public void addExcludeListener(Disposable disposable, ExcludeListener listener) {
        myExcludeListeners.add(listener);
        Disposer.register(disposable, () -> myExcludeListeners.remove(listener));
    }

    @Override
    public void selectUsages(Usage[] usages) {
        if (usages.length == 0) {
            return;
        }
        Usage usage = usages[0];
        myUIAccess.give(() -> refreshTree().whenCompleteAsync((result, error) -> selectUsage(usage), myUIAccess));
    }

    @RequiredUIAccess
    private void selectUsage(Usage usage) {
        UnifiedUsageLeaf leaf = myUsageTree.findLeaf(usage);
        if (leaf != null) {
            selectLeaf(leaf);
        }
    }

    /**
     * Opens the groups of the usage and selects it.
     */
    @RequiredUIAccess
    private void selectLeaf(UnifiedUsageLeaf leaf) {
        Tree<Object> tree = myTree;
        TreeNode<Object> root = tree == null ? null : tree.getRootNode();
        if (root == null) {
            return;
        }

        Deque<Object> path = new ArrayDeque<>();
        for (UnifiedUsageNode node = leaf; node.getParent() != null; node = node.getParent()) {
            path.addFirst(node);
        }
        CompletableFuture<TreeNode<Object>> found = CompletableFuture.completedFuture(root);
        for (Object value : path) {
            found = found.thenCompose(
                node -> node == null ? CompletableFuture.completedFuture(null) : node.findChild(child -> child == value)
            );
        }
        found.whenCompleteAsync((node, error) -> {
            if (node != null) {
                tree.select(node);
            }
        }, myUIAccess);
    }

    /**
     * Groups and filters the usages again. What was open and selected stays so, as far as the new groups have it.
     */
    private void rulesChanged() {
        if (myDisposed) {
            return;
        }
        ReadAction.nonBlocking(() -> myUsageTree.createLayout(createRules(), ProgressManager::checkCanceled))
            .expireWith(this)
            .coalesceBy(this, "rules")
            .submitDefault()
            .onSuccess(layout -> myUIAccess.give(() -> showLayout(layout)));
    }

    @RequiredUIAccess
    private void showLayout(UnifiedUsageTree.Layout layout) {
        Tree<Object> tree = myTree;
        if (myDisposed) {
            return;
        }

        Set<Usage> visible = tree == null ? Set.of() : getVisibleUsages(tree);
        Set<Usage> selected = getSelectedUsages();

        Set<Usage> missing = myUsageTree.setLayout(layout);
        if (!missing.isEmpty()) {
            ReadAction.nonBlocking(() -> missing.forEach(this::appendUsage)).expireWith(this).submitDefault();
        }
        if (tree == null) {
            return;
        }

        refreshTree().whenCompleteAsync((result, error) -> {
            TreeNode<Object> root = tree.getRootNode();
            if (myDisposed || root == null) {
                return;
            }
            Set<Object> groups = new HashSet<>();
            for (Usage usage : visible) {
                UnifiedUsageNode node = myUsageTree.findLeaf(usage);
                while (node != null && node.getParent() != null) {
                    node = node.getParent();
                    groups.add(node);
                }
            }
            expandGroups(tree, root, groups);
            if (selected.size() == 1) {
                selectUsage(selected.iterator().next());
            }
        }, myUIAccess);
    }

    @RequiredUIAccess
    private Set<Usage> getVisibleUsages(Tree<Object> tree) {
        Set<Usage> visible = new HashSet<>();
        for (List<TreeNode<Object>> path : tree.getExpandedPaths()) {
            if (path.get(path.size() - 1).getValue() instanceof UnifiedUsageGroupNode group) {
                for (UnifiedUsageNode child : myUsageTree.getChildren(group)) {
                    if (child instanceof UnifiedUsageLeaf leaf) {
                        visible.add(leaf.getUsage());
                    }
                }
            }
        }
        return visible;
    }

    @RequiredUIAccess
    private void expandGroups(Tree<Object> tree, TreeNode<Object> parent, Set<Object> groups) {
        for (TreeNode<Object> node : parent.getLoadedChildren()) {
            if (groups.contains(node.getValue())) {
                tree.expand(node).whenCompleteAsync((result, error) -> expandGroups(tree, node, groups), myUIAccess);
            }
        }
    }

    /**
     * The rows show the text of the files, which changes while the view is open.
     */
    private void schedulePresentationsUpdate() {
        if (myDisposed || !myUpdateScheduled.compareAndSet(false, true)) {
            return;
        }
        myUIAccess.getScheduler().schedule(() -> {
            myUpdateScheduled.set(false);
            if (myDisposed) {
                return;
            }
            ReadAction.nonBlocking(() -> {
                    myUsageTree.updatePresentations(ProgressManager::checkCanceled);
                    for (UsageTarget target : myTargets) {
                        updateTargetPresentation(target);
                    }
                })
                .withDocumentsCommitted(myProject)
                .expireWith(this)
                .coalesceBy(this, "presentations")
                .submitDefault()
                .onSuccess(result -> scheduleRefresh());
        }, UPDATE_DELAY_MILLIS, TimeUnit.MILLISECONDS);
    }

    @RequiredReadAction
    private void updateTargetPresentation(UsageTarget target) {
        UnifiedUsagePresentation presentation = createTargetPresentation(target);
        synchronized (myTargetPresentations) {
            myTargetPresentations.put(target, presentation);
        }
    }

    private void scheduleRefresh() {
        if (myDisposed || !myRefreshScheduled.compareAndSet(false, true)) {
            return;
        }
        myUIAccess.getScheduler().schedule(() -> myUIAccess.give(this::refreshTree), 100, TimeUnit.MILLISECONDS);
    }

    @RequiredUIAccess
    private CompletableFuture<?> refreshTree() {
        myRefreshScheduled.set(false);
        Tree<Object> tree = myTree;
        if (myDisposed || tree == null) {
            return CompletableFuture.completedFuture(null);
        }
        return tree.refreshAll();
    }

    @Override
    public void drainQueuedUsageNodes() {
        myUIAccess.give(this::refreshTree);
    }

    @Override
    public int getShownUsageCount() {
        return myUsageTree.getUsageCount();
    }

    @Override
    @RequiredUIAccess
    public void expandRoot() {
        refreshTree().whenCompleteAsync((result, error) -> {
            Tree<Object> tree = myTree;
            TreeNode<Object> root = myDisposed || tree == null ? null : tree.getRootNode();
            if (root == null) {
                return;
            }
            expandGroups(tree, root, Set.of(myTargetsGroup));
            List<TreeNode<Object>> topLevelNodes = root.getLoadedChildren();
            if (tree.getSelectedNode() == null && !topLevelNodes.isEmpty()) {
                tree.select(topLevelNodes.get(0));
            }
        }, myUIAccess);
    }

    /**
     * Opens and selects the first of the usages the search has found, unless the user has selected something already.
     */
    @RequiredUIAccess
    private void showFirstUsage() {
        refreshTree().whenCompleteAsync((result, error) -> {
            Tree<Object> tree = myTree;
            TreeNode<Object> root = myDisposed || tree == null ? null : tree.getRootNode();
            if (root == null) {
                return;
            }
            expandGroups(tree, root, Set.of(myTargetsGroup));
            if (UsageViewSettings.getInstance().isExpanded() && getUsagesCount() < EXPAND_ALL_LIMIT) {
                tree.expandAll(Integer.MAX_VALUE);
            }
            List<UnifiedUsageLeaf> leaves = myUsageTree.getLeaves(null);
            if (tree.getSelectedNode() == null && !leaves.isEmpty()) {
                selectLeaf(leaves.get(0));
            }
        }, myUIAccess);
    }

    @Override
    public void expandAll() {
        myUIAccess.give(() -> {
            Tree<Object> tree = myTree;
            if (tree != null) {
                refreshTree().whenCompleteAsync((result, error) -> tree.expandAll(Integer.MAX_VALUE), myUIAccess);
            }
        });
    }

    @Override
    public void close() {
        cancelCurrentSearch();
        Content content = myContent;
        if (content != null) {
            myUIAccess.give(() -> UsageViewContentManager.getInstance(myProject).closeContent(content));
        }
    }

    @Override
    public boolean isSearchInProgress() {
        return mySearchInProgress;
    }

    @Override
    public void setSearchInProgress(boolean searchInProgress) {
        mySearchInProgress = searchInProgress;
        // a view which was made of usages known before has no search to finish, it is opened by expandRoot()
        if (!searchInProgress && myAssociatedProgress != null) {
            myUIAccess.give(this::showFirstUsage);
        }
    }

    @Override
    public void searchFinished() {
        drainQueuedUsageNodes();
        setSearchInProgress(false);
    }

    @Override
    public boolean searchHasBeenCancelled() {
        ProgressIndicator progress = myAssociatedProgress;
        return progress != null && progress.isCanceled();
    }

    @Override
    public void cancelCurrentSearch() {
        ProgressIndicator progress = myAssociatedProgress;
        if (progress != null) {
            ProgressWrapper.unwrap(progress).cancel();
        }
    }

    @Override
    public void associateProgress(ProgressIndicator indicator) {
        myAssociatedProgress = indicator;
    }

    @Override
    public void waitForUpdateRequestsCompletion() {
    }

    @Override
    @RequiredUIAccess
    public void refreshUsages() {
        myUsageTree.clear();
        myChangesDetected = false;
        refreshTree();

        Runnable rerunAction = myRerunAction;
        if (rerunAction != null) {
            rerunAction.run();
            return;
        }
        UsageViewPresentation rerunPresentation = myPresentation.copy();
        rerunPresentation.setOpenInNewTab(false);
        UsageViewManager.getInstance(myProject).searchAndShowUsages(myTargets, myUsageSearcherFactory, true, false, rerunPresentation, null);
    }

    @Override
    public boolean canPerformReRun() {
        return ReadAction.compute(() -> {
            for (UsageTarget target : myTargets) {
                if (!target.isValid()) {
                    return false;
                }
            }
            BooleanSupplier rerunEnabled = myRerunEnabled;
            if (myRerunAction != null && rerunEnabled != null && rerunEnabled.getAsBoolean()) {
                return true;
            }
            try {
                return myUsageSearcherFactory != null && myUsageSearcherFactory.get() != null;
            }
            catch (PsiInvalidElementAccessException e) {
                return false;
            }
        });
    }

    @Override
    public void setRerunAction(@RequiredUIAccess Runnable rerunAction, BooleanSupplier enabled) {
        myRerunAction = rerunAction;
        myRerunEnabled = enabled;
    }

    @Override
    @RequiredUIAccess
    public void addButtonToLowerPane(AnAction action) {
        myLowerPaneActions.add(action);
        rebuildLowerPane();
    }

    @Override
    @RequiredUIAccess
    public void setAdditionalComponent(@Nullable Component component) {
        myAdditionalComponent = component;
        rebuildLowerPane();
    }

    @Override
    @RequiredUIAccess
    public void addPerformOperationAction(
        Runnable processRunnable,
        LocalizeValue commandName,
        LocalizeValue cannotMakeString,
        LocalizeValue actionText,
        boolean checkReadOnlyStatus
    ) {
        addButtonToLowerPane(() -> performOperation(processRunnable, commandName, cannotMakeString, checkReadOnlyStatus), actionText);
    }

    @RequiredUIAccess
    private void performOperation(
        Runnable processRunnable,
        LocalizeValue commandName,
        LocalizeValue cannotMakeString,
        boolean checkReadOnlyStatus
    ) {
        if (checkReadOnlyStatus && !checkReadonlyUsages()) {
            return;
        }
        PsiDocumentManager.getInstance(myProject).commitAllDocuments();
        if (cannotMakeString.isNotEmpty() && myChangesDetected) {
            LocalizeValue title = UsageLocalize.changesDetectedErrorTitle();
            if (canPerformReRun()) {
                MessageBoxes.okCancel()
                    .asError()
                    .title(title)
                    .text(LocalizeValue.join("\n\n", cannotMakeString, UsageLocalize.dialogRerunSearch()))
                    .showAsync(myProject)
                    .whenCompleteAsync((rerun, error) -> {
                        if (Boolean.TRUE.equals(rerun)) {
                            refreshUsages();
                        }
                    }, myUIAccess);
            }
            else {
                MessageBoxes.okError(cannotMakeString).title(title).showAsync(myProject);
            }
            return;
        }

        close();
        CommandProcessor.getInstance().newCommand()
            .project(myProject)
            .name(commandName)
            .run(processRunnable);
    }

    @RequiredUIAccess
    private boolean checkReadonlyUsages() {
        Set<VirtualFile> files = new HashSet<>();
        Set<Usage> excludedUsages = myUsageTree.getExcludedUsages();
        for (Usage usage : myUsageTree.getUsages()) {
            if (excludedUsages.contains(usage) || !usage.isReadOnly()) {
                continue;
            }
            if (usage instanceof UsageInFile usageInFile) {
                VirtualFile file = usageInFile.getFile();
                if (file != null && file.isValid()) {
                    files.add(file);
                }
            }
            if (usage instanceof UsageInFiles usageInFiles) {
                Collections.addAll(files, usageInFiles.getFiles());
            }
        }
        for (UsageTarget target : myTargets) {
            VirtualFile[] targetFiles = target.getFiles();
            if (targetFiles != null) {
                Collections.addAll(files, targetFiles);
            }
        }
        return files.isEmpty() || !ReadonlyStatusHandler.getInstance(myProject).ensureFilesWritable(files).hasReadonlyFiles();
    }

    @Override
    public UsageViewPresentation getPresentation() {
        return myPresentation;
    }

    @Override
    public Set<Usage> getExcludedUsages() {
        return myUsageTree.getExcludedUsages();
    }

    @Override
    @RequiredUIAccess
    public Set<Usage> getSelectedUsages() {
        Set<Usage> result = new LinkedHashSet<>();
        for (Object value : getSelectedValues()) {
            if (value instanceof UnifiedUsageLeaf leaf) {
                result.add(leaf.getUsage());
            }
            else if (value instanceof UnifiedUsageGroupNode group) {
                for (UnifiedUsageLeaf leaf : myUsageTree.getLeaves(group)) {
                    result.add(leaf.getUsage());
                }
            }
        }
        return result;
    }

    @Override
    public Set<Usage> getUsages() {
        return myUsageTree.getUsages();
    }

    @Override
    public List<Usage> getSortedUsages() {
        List<Usage> usages = new ArrayList<>(getUsages());
        usages.sort(UsageViewImpl.USAGE_COMPARATOR);
        return usages;
    }

    @Override
    @RequiredUIAccess
    public Component getUIPreferredFocusableComponent() {
        return myTree != null ? myTree : getUIComponent();
    }

    @Override
    public int getUsagesCount() {
        return myUsageTree.getUsageCount();
    }

    @Override
    public boolean isDisposed() {
        return myDisposed;
    }

    @Override
    @RequiredUIAccess
    public void select() {
        Tree<Object> tree = myTree;
        if (tree != null) {
            tree.focus();
        }
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    @Override
    public void dispose() {
        myDisposed = true;
        cancelCurrentSearch();
        myRerunAction = null;
        myRerunEnabled = null;
    }

    private void render(Object value, TextItemPresentation presentation) {
        if (value instanceof UnifiedUsageTargetsGroup group) {
            presentation.append(group.text(), TextAttribute.REGULAR_BOLD);
            return;
        }

        UnifiedUsagePresentation itemPresentation = getPresentation(value);
        if (itemPresentation == null) {
            return;
        }

        UnifiedUsageNode node = value instanceof UnifiedUsageNode usageNode ? usageNode : null;
        boolean excluded = node != null && myUsageTree.isExcluded(node);
        boolean topLevel = node != null && node.getParent() != null && node.getParent().getParent() == null;
        boolean readOnly = myPresentation.isShowReadOnlyStatusAsRed() && itemPresentation.readOnly();
        boolean readOnlyGroup = myPresentation.isShowReadOnlyStatusAsRed()
            && node instanceof UnifiedUsageGroupNode group
            && myUsageTree.hasReadOnlyUsages(group);

        presentation.withIcon(itemPresentation.icon());
        presentation.withTooltip(itemPresentation.tooltip());
        if (!itemPresentation.valid()) {
            presentation.append(LocalizeValue.join(UsageLocalize.nodeInvalid(), LocalizeValue.space()), TextAttribute.ERROR);
        }
        if (readOnly) {
            presentation.append(
                LocalizeValue.join(UsageLocalize.nodeReadonly(), LocalizeValue.space()),
                withExcluded(TextAttribute.ERROR, excluded)
            );
        }
        for (Pair<String, TextAttribute> fragment : itemPresentation.text()) {
            TextAttribute attribute = fragment.getSecond();
            if (readOnlyGroup) {
                attribute = topLevel ? TextAttribute.ERROR_BOLD : TextAttribute.ERROR;
            }
            else if (node instanceof UnifiedUsageGroupNode) {
                attribute = topLevel ? TextAttribute.REGULAR_BOLD : TextAttribute.REGULAR;
            }
            if (itemPresentation.statusColor() != null) {
                attribute = new TextAttribute(attribute.getStyle(), itemPresentation.statusColor());
            }
            presentation.append(fragment.getFirst(), withExcluded(attribute, excluded));
        }
        if (node instanceof UnifiedUsageGroupNode groupNode) {
            presentation.append(
                LocalizeValue.join(
                    LocalizeValue.of("  "),
                    UsageLocalize.usageViewCounter(myUsageTree.getShownUsageCount(groupNode))
                ),
                withExcluded(TextAttribute.GRAYED, excluded)
            );
        }
    }

    private static TextAttribute withExcluded(TextAttribute attribute, boolean excluded) {
        return excluded ? attribute.withEffect(TextEffect.STRIKEOUT) : attribute;
    }

    private @Nullable UnifiedUsagePresentation getPresentation(Object value) {
        if (value instanceof UnifiedUsageNode node) {
            return node.getPresentation();
        }
        synchronized (myTargetPresentations) {
            return value instanceof UsageTarget target ? myTargetPresentations.get(target) : null;
        }
    }

    private String toSearchText(@Nullable Object value) {
        if (value instanceof UnifiedUsageTargetsGroup group) {
            return group.text().get();
        }
        UnifiedUsagePresentation presentation = value == null ? null : getPresentation(value);
        return presentation == null ? "" : presentation.plainText();
    }

    private final class UsageTreeModel implements TreeModel<Object> {
        @Override
        public void buildChildren(Function<Object, TreeNode<Object>> nodeFactory, @Nullable Object parentValue) {
            if (parentValue instanceof UnifiedUsageTargetsGroup) {
                for (UsageTarget target : myTargets) {
                    addNode(nodeFactory, target, true);
                }
                return;
            }

            if (parentValue == null && myTargets.length > 0) {
                addNode(nodeFactory, myTargetsGroup, false);
            }
            if (parentValue == null || parentValue instanceof UnifiedUsageGroupNode) {
                for (UnifiedUsageNode node : myUsageTree.getChildren((UnifiedUsageGroupNode) parentValue)) {
                    addNode(nodeFactory, node, node instanceof UnifiedUsageLeaf);
                }
            }
        }

        private void addNode(Function<Object, TreeNode<Object>> nodeFactory, Object value, boolean leaf) {
            TreeNode<Object> node = nodeFactory.apply(value);
            node.setRenderer((item, presentation) -> render(item, presentation));
            node.setLeaf(leaf);
        }

        @Override
        @RequiredUIAccess
        public boolean onDoubleClick(Tree<Object> tree, TreeNode<Object> node) {
            return !navigateToSelected(true);
        }
    }

    /**
     * Whether everything is open is remembered for the next view.
     */
    private record UsageTreeExpander(Tree<Object> tree) implements TreeExpander {
        @Override
        public void expandAll() {
            tree.expandAll(Integer.MAX_VALUE);
            UsageViewSettings.getInstance().setExpanded(true);
        }

        @Override
        public boolean canExpand() {
            return true;
        }

        @Override
        public void collapseAll() {
            tree.collapseAll();
            UsageViewSettings.getInstance().setExpanded(false);
        }

        @Override
        public boolean canCollapse() {
            return true;
        }
    }

    private final class UsageCopyProvider extends TextCopyProvider {
        @Override
        @RequiredUIAccess
        public @Nullable Collection<String> getTextLinesToCopy() {
            List<String> lines = new ArrayList<>();
            for (Object value : getSelectedValues()) {
                lines.add(toSearchText(value));
            }
            return lines.isEmpty() ? null : lines;
        }
    }

    /**
     * The rows as they are shown, whether they are open or not.
     */
    private final class UsageTextExporter implements ExporterToTextFile {
        private static final String INDENT = "    ";

        @Override
        @RequiredUIAccess
        public String getReportText() {
            StringBuilder builder = new StringBuilder();
            if (myTargets.length > 0) {
                appendLine(builder, "", myTargetsGroup.text().get());
                for (UsageTarget target : myTargets) {
                    appendLine(builder, INDENT, toSearchText(target));
                }
            }
            appendNodes(builder, null, "");
            return builder.toString();
        }

        private void appendNodes(StringBuilder builder, @Nullable UnifiedUsageGroupNode parent, String indent) {
            for (UnifiedUsageNode node : myUsageTree.getChildren(parent)) {
                String text = toSearchText(node);
                if (node instanceof UnifiedUsageGroupNode group) {
                    text += "  (" + UsageLocalize.usagesN(myUsageTree.getShownUsageCount(group)).get() + ")";
                }
                if (myUsageTree.isExcluded(node)) {
                    text = "(" + UsageLocalize.usageExcluded().get() + ") " + text;
                }
                appendLine(builder, indent, text);
                if (node instanceof UnifiedUsageGroupNode group) {
                    appendNodes(builder, group, indent + INDENT);
                }
            }
        }

        private static void appendLine(StringBuilder builder, String indent, String text) {
            builder.append(indent).append(text).append('\n');
        }

        @Override
        public String getDefaultFilePath() {
            return UsageViewSettings.getInstance().getExportFileName();
        }

        @Override
        public void exportedTo(String filePath) {
            UsageViewSettings.getInstance().setExportFileName(filePath);
        }

        @Override
        public boolean canExport() {
            return !mySearchInProgress;
        }
    }

    /**
     * Goes over the usages which are not excluded, in the order of the rows.
     */
    private final class UsageNavigator implements OccurenceNavigator {
        @RequiredUIAccess
        private @Nullable OccurenceInfo find(boolean forward, boolean select) {
            List<Object> selected = getSelectedValues();
            UnifiedUsageNode from = !selected.isEmpty() && selected.get(0) instanceof UnifiedUsageNode node ? node : null;
            UnifiedUsageTree.Occurrence occurrence = myUsageTree.findOccurrence(from, forward);
            if (occurrence == null) {
                return null;
            }
            if (select) {
                selectLeaf(occurrence.leaf());
            }
            return new OccurenceInfo(occurrence.leaf().getUsage(), occurrence.number(), occurrence.count());
        }

        @Override
        @RequiredUIAccess
        public boolean hasNextOccurence() {
            return find(true, false) != null;
        }

        @Override
        @RequiredUIAccess
        public boolean hasPreviousOccurence() {
            return find(false, false) != null;
        }

        @Override
        @RequiredUIAccess
        public @Nullable OccurenceInfo goNextOccurence() {
            return find(true, true);
        }

        @Override
        @RequiredUIAccess
        public @Nullable OccurenceInfo goPreviousOccurence() {
            return find(false, true);
        }

        @Override
        public String getNextOccurenceActionName() {
            return UsageLocalize.actionNextOccurrence().get();
        }

        @Override
        public String getPreviousOccurenceActionName() {
            return UsageLocalize.actionPreviousOccurrence().get();
        }
    }
}
