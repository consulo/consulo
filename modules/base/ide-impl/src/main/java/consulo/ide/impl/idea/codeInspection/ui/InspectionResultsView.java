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
import consulo.application.Application;
import consulo.application.HelpManager;
import consulo.application.ReadAction;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.application.dumb.DumbAware;
import consulo.codeEditor.EditorColors;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.util.TextRange;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.impl.internal.OpenFileDescriptorImpl;
import consulo.ide.impl.idea.codeInspection.ex.EditInspectionToolsSettingsAction;
import consulo.ide.impl.idea.codeInspection.ex.GlobalInspectionContextImpl;
import consulo.ide.impl.idea.codeInspection.ex.InspectionRVContentProvider;
import consulo.ide.impl.idea.codeInspection.ex.QuickFixAction;
import consulo.ide.impl.idea.codeInspection.ui.actions.ExportHTMLAction;
import consulo.ide.impl.idea.codeInspection.ui.actions.InspectionsOptionsToolbarAction;
import consulo.ide.impl.idea.codeInspection.ui.actions.InvokeQuickFixAction;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileImpl;
import consulo.language.editor.inspection.CommonProblemDescriptor;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.ProblemDescriptorBase;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.reference.RefElement;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.inspection.scheme.InspectionProfile;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.inspection.scheme.LocalInspectionToolWrapper;
import consulo.language.editor.inspection.scheme.Tools;
import consulo.language.editor.internal.inspection.ScopeToolState;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.ui.scope.AnalysisUIOptions;
import consulo.language.file.inject.VirtualFileWindow;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRunner;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowId;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.event.details.KeyCode;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.ex.OccurenceNavigator;
import consulo.ui.ex.TreeExpander;
import consulo.ui.ex.action.*;
import consulo.ui.ex.popup.JBPopup;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The results of an inspection: the problems, and the description of the selected one.
 * <p>
 * The nodes are built in background, and the tree gets them all together.
 *
 * @author max
 */
public class InspectionResultsView implements Disposable, UiDataProvider {
    private static final Logger LOG = Logger.getInstance(InspectionResultsView.class);

    public static final Key<InspectionResultsView> DATA_KEY = Key.create("inspectionView");

    private static final String HELP_ID = "reference.toolWindows.inspections";
    private static final int ONLINE_UPDATE_DELAY_MILLIS = 500;
    private static final int MAX_PROBLEMS_FOR_ONLINE_UPDATE = 1000;

    /**
     * The problems around the selected node.
     */
    private record Occurrences(@Nullable Occurrence next, @Nullable Occurrence previous) {
        private static final Occurrences NONE = new Occurrences(null, null);
    }

    private record Occurrence(InspectionTreeNode node, Navigatable target, int index, int count) {
    }

    private record Content(InspectionTreeNode root, boolean resultsFound, List<InspectionToolWrapper> tools) {
    }

    private final Project myProject;
    private final InspectionTree myTree;
    private final TreeExpander myTreeExpander;
    private final Browser myBrowser;
    private final AnalysisScope myScope;
    private final GlobalInspectionContextImpl myGlobalInspectionContext;
    private final InspectionRVContentProvider myProvider;
    private final MyOccurenceNavigator myOccurrenceNavigator = new MyOccurenceNavigator();
    private final AnAction myIncludeAction;
    private final AnAction myExcludeAction;
    private final DockLayout myRootLayout;
    private final List<ActionToolbar> myToolbars = new ArrayList<>();
    private final Set<QuickFixAction> myFixesWithShortcut = Collections.newSetFromMap(new IdentityHashMap<>());

    // one at a time, the content of a tool is not made for two readers
    private final ExecutorService myUpdateExecutor;
    private final AtomicBoolean myOnlineUpdateRequested = new AtomicBoolean();

    private volatile InspectionProfile myInspectionProfile;
    // the inspection still runs, only the tools which work file by file have complete results
    private volatile boolean myOnline;
    private volatile boolean myTooBigForOnlineUpdate;
    private volatile boolean myDisposed;
    private Occurrences myOccurrences = Occurrences.NONE;
    private int myOccurrencesRequest;
    private boolean myRerun = false;

    @RequiredUIAccess
    public InspectionResultsView(
        Project project,
        InspectionProfile inspectionProfile,
        AnalysisScope scope,
        GlobalInspectionContextImpl globalInspectionContext,
        InspectionRVContentProvider provider
    ) {
        myProject = project;
        myInspectionProfile = inspectionProfile;
        myScope = scope;
        myGlobalInspectionContext = globalInspectionContext;
        myProvider = provider;
        // it is not in a tool window until there is something to show
        Disposer.register(project, this);
        myUpdateExecutor = Application.get()
            .getInstance(ApplicationConcurrency.class)
            .createBoundedApplicationPoolExecutor("Inspection results", 1, this);

        myTree = new InspectionTree(project, globalInspectionContext, this);
        myTreeExpander = TreeExpander.of(myTree.getComponent());
        myBrowser = new Browser(this);

        TwoComponentSplitLayout splitLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        splitLayout.setProportion(Math.round(AnalysisUIOptions.getInstance(myProject).SPLITTER_PROPORTION * 100));
        splitLayout.setFirstComponent(ScrollableLayout.create(myTree.getComponent()));
        splitLayout.setSecondComponent(myBrowser.getComponent());
        splitLayout.addSplitProportionChangedListener(
            event -> myGlobalInspectionContext.setSplitterProportion(event.getProportion() / 100f)
        );

        myIncludeAction = new IncludeAction();
        myExcludeAction = new ExcludeAction();

        HorizontalLayout toolbars = HorizontalLayout.create();
        toolbars.add(createToolbar(createLeftActions()));
        toolbars.add(createToolbar(createRightActions()));

        myRootLayout = DockLayout.create();
        myRootLayout.left(toolbars);
        myRootLayout.center(splitLayout);
        myRootLayout.putUserData(UiDataProvider.KEY, this);

        initTreeListeners();
        new RerunAction().registerCustomShortcutSet(CommonShortcuts.getRerun(), myRootLayout, this);
    }

    public Component getUIComponent() {
        return myRootLayout;
    }

    private UIAccess getUIAccess() {
        return myProject.getUIAccess();
    }

    // region components

    @RequiredUIAccess
    private void initTreeListeners() {
        myTree.getComponent().addSelectListener(event -> selectionChanged());
        myTree.getComponent().addDoubleClickListener(event -> navigateToSelected(true));
        myTree.getComponent().addContextMenuListener(this::showContextMenu);

        DumbAwareAction.create(event -> navigateToSelected(false))
            .registerCustomShortcutSet(CommonShortcuts.ENTER, myTree.getComponent(), this);
        myIncludeAction.registerCustomShortcutSet(CommonShortcuts.INSERT, myTree.getComponent(), this);
        myExcludeAction.registerCustomShortcutSet(
            new CustomShortcutSet(KeyStroke.pressed(KeyCode.DELETE)),
            myTree.getComponent(),
            this
        );
    }

    private ActionGroup createRightActions() {
        AnalysisUIOptions options = myGlobalInspectionContext.getUIOptions();
        return ActionGroup.newImmutableBuilder()
            .add(options.createGroupBySeverityAction(this::updateLater))
            .add(options.createGroupByDirectoryAction(this::updateLater))
            .add(options.createFilterResolvedItemsAction(this::updateLater))
            .add(options.createShowOutdatedProblemsAction(this::updateLater))
            .add(options.createShowDiffOnlyAction(this::updateLater))
            .add(new EditSettingsAction())
            .add(new InvokeQuickFixAction(this))
            .add(new InspectionsOptionsToolbarAction(this))
            .build();
    }

    private ActionGroup createLeftActions() {
        CommonActionsManager actionsManager = CommonActionsManager.getInstance();
        return ActionGroup.newImmutableBuilder()
            .add(new RerunAction())
            .add(new CloseAction())
            .add(actionsManager.createExpandAllAction(myTreeExpander))
            .add(actionsManager.createCollapseAllAction(myTreeExpander))
            .add(actionsManager.createPrevOccurenceAction(myOccurrenceNavigator))
            .add(actionsManager.createNextOccurenceAction(myOccurrenceNavigator))
            .add(myGlobalInspectionContext.createToggleAutoscrollAction())
            .add(new ExportHTMLAction(this))
            .add(new ContextHelpAction(HELP_ID))
            .build();
    }

    @RequiredUIAccess
    private Component createToolbar(ActionGroup group) {
        ActionToolbar toolbar =
            ActionToolbarFactory.getInstance().createActionToolbar(ActionPlaces.CODE_INSPECTION, group, ActionToolbar.Style.VERTICAL);
        toolbar.setTargetUIComponent(myTree.getComponent());
        myToolbars.add(toolbar);
        return toolbar.getUIComponent();
    }

    @RequiredUIAccess
    private void showContextMenu(ContextMenuEvent event) {
        if (myTree.getSelectedNodes().isEmpty()) {
            return;
        }

        InspectionToolWrapper toolWrapper = myTree.getSelectedToolWrapper();
        myTree.getExecutor()
            .execute(myTree.getComponent(), () -> toolWrapper == null ? null : myProvider.getQuickFixes(toolWrapper, myTree))
            .whenCompleteAsync((quickFixes, error) -> {
                if (error != null) {
                    LOG.warn("Quick fixes are not collected", error);
                }
                if (!myDisposed) {
                    showContextMenu(event, toolWrapper, quickFixes);
                }
            }, getUIAccess());
    }

    @RequiredUIAccess
    private void showContextMenu(
        ContextMenuEvent event,
        @Nullable InspectionToolWrapper toolWrapper,
        @Nullable QuickFixAction @Nullable [] quickFixes
    ) {
        ActionManager actionManager = ActionManager.getInstance();
        ActionGroup.Builder actions = ActionGroup.newImmutableBuilder();
        actions.add(actionManager.getAction(IdeActions.ACTION_EDIT_SOURCE));
        actions.add(actionManager.getAction(IdeActions.ACTION_FIND_USAGES));

        actions.add(myIncludeAction);
        actions.add(myExcludeAction);

        actions.addSeparator();

        if (toolWrapper != null) {
            if (quickFixes != null) {
                for (QuickFixAction quickFix : quickFixes) {
                    if (quickFix != null) {
                        actions.add(quickFix);
                    }
                }
            }

            //options
            actions.addSeparator();
            actions.add(new EditSettingsAction());
            for (AnAction action : new InspectionsOptionsToolbarAction(this).createActions()) {
                actions.add(action);
            }
        }

        actions.addSeparator();
        actions.add(actionManager.getAction(IdeActions.GROUP_VERSION_CONTROLS));

        ActionPopupMenu menu = actionManager.createActionPopupMenu(ActionPlaces.CODE_INSPECTION, actions.build());
        menu.setTargetComponent(myTree.getComponent());
        menu.show(event.getComponent(), event.getInputDetails().getX(), event.getInputDetails().getY());
    }

    @RequiredUIAccess
    public static void showPopup(AnActionEvent e, JBPopup popup) {
        if (e.getUIEvent() != null) {
            popup.showUnderneathOf(e);
        }
        else {
            popup.showInBestPositionFor(e.getDataContext());
        }
    }

    // endregion

    // region content

    /**
     * To be called before the inspection starts: until {@link #inspectionFinished()} only the problems of the tools which work
     * file by file are shown.
     */
    public void inspectionStarted() {
        myOnline = true;
    }

    /**
     * @return a future with {@code true} if there are problems to show, it is done on the UI thread
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> inspectionFinished() {
        myOnline = false;
        return update();
    }

    /**
     * Shows what is found so far. May be called often and from any thread.
     */
    public void updateOnline() {
        if (!myOnline || myTooBigForOnlineUpdate || myDisposed || !myOnlineUpdateRequested.compareAndSet(false, true)) {
            return;
        }
        getUIAccess().getScheduler().schedule(() -> {
            myOnlineUpdateRequested.set(false);
            if (!myOnline || myDisposed) {
                return;
            }
            update().whenCompleteAsync((resultsFound, error) -> {
                if (Boolean.TRUE.equals(resultsFound) && !myDisposed) {
                    myGlobalInspectionContext.addView(this);
                }
            }, getUIAccess());
        }, ONLINE_UPDATE_DELAY_MILLIS, TimeUnit.MILLISECONDS);
    }

    private void updateLater() {
        getUIAccess().giveIfNeed(this::update);
    }

    /**
     * Collects the problems again.
     *
     * @return a future with {@code true} if there are problems to show, it is done on the UI thread
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> update() {
        if (myDisposed) {
            return CompletableFuture.completedFuture(false);
        }
        boolean online = myOnline;
        InspectionProfile profile = myInspectionProfile;
        CompletableFuture<Boolean> result = CompletableFuture
            .supplyAsync(
                () -> ReadAction.nonBlocking(() -> new ContentBuilder(profile, online).build()).expireWith(this).executeSynchronously(),
                myUpdateExecutor
            )
            .thenApplyAsync(content -> {
                // the inspection was finished meanwhile, another update brings everything
                if (!myDisposed && online == myOnline) {
                    show(content);
                }
                return content.resultsFound();
            }, getUIAccess());
        result.whenComplete((ignored, error) -> {
            if (error != null && !myDisposed) {
                LOG.error(error);
            }
        });
        return result;
    }

    /**
     * To be called when problems were fixed, excluded or included.
     */
    @RequiredUIAccess
    public void updateResolved() {
        if (myDisposed) {
            return;
        }
        if (myGlobalInspectionContext.getUIOptions().FILTER_RESOLVED_ITEMS) {
            update();
        }
        else {
            myTree.refresh();
        }
    }

    @RequiredUIAccess
    private void show(Content content) {
        myTooBigForOnlineUpdate = content.root().getProblemCount() > MAX_PROBLEMS_FOR_ONLINE_UPDATE;
        for (InspectionToolWrapper tool : content.tools()) {
            registerActionShortcuts(myGlobalInspectionContext.getPresentation(tool));
        }
        myTree.setRoot(content.root()).whenCompleteAsync((ignored, error) -> {
            if (error != null) {
                LOG.warn("The tree is not updated", error);
            }
            if (!myDisposed) {
                updateOccurrences();
                syncBrowser();
            }
        }, getUIAccess());
    }

    @RequiredUIAccess
    private void registerActionShortcuts(InspectionToolPresentation presentation) {
        QuickFixAction[] fixes = presentation.getQuickFixes(RefEntity.EMPTY_ELEMENTS_ARRAY);
        if (fixes == null) {
            return;
        }
        for (QuickFixAction fix : fixes) {
            if (fix != null && fix.getShortcutSet().getShortcuts().length > 0 && myFixesWithShortcut.add(fix)) {
                fix.registerCustomShortcutSet(fix.getShortcutSet(), myRootLayout, this);
            }
        }
    }

    private final class ContentBuilder {
        private final InspectionProfile myProfile;
        private final boolean myOnlyLocalTools;
        private final boolean myGroupedBySeverity = myGlobalInspectionContext.getUIOptions().GROUP_BY_SEVERITY;
        private final boolean myShowStructure = myGlobalInspectionContext.getUIOptions().SHOW_STRUCTURE;
        private final InspectionTreeNode myRoot = new InspectionRootNode(myProject);
        private final Map<HighlightDisplayLevel, InspectionSeverityGroupNode> mySeverityGroupNodes = new HashMap<>();
        // the level is null when the tools are not grouped by it
        private final Map<@Nullable HighlightDisplayLevel, Map<String, InspectionGroupNode>> myGroups = new HashMap<>();

        private ContentBuilder(InspectionProfile profile, boolean onlyLocalTools) {
            myProfile = profile;
            myOnlyLocalTools = onlyLocalTools;
        }

        @RequiredReadAction
        private Content build() {
            List<InspectionToolWrapper> shownTools = new ArrayList<>();
            for (Tools currentTools : List.copyOf(myGlobalInspectionContext.getTools().values())) {
                HighlightDisplayKey key = currentTools.getDefaultState().getTool().getHighlightDisplayKey();
                for (ScopeToolState state : currentTools.getTools()) {
                    InspectionToolWrapper toolWrapper = state.getTool();
                    if (myOnlyLocalTools && !(toolWrapper instanceof LocalInspectionToolWrapper)) {
                        continue;
                    }
                    if (myProvider.checkReportedProblems(myGlobalInspectionContext, toolWrapper)) {
                        addTool(
                            toolWrapper,
                            ((InspectionProfileImpl) myProfile).getErrorLevel(key, state.getScope(myProject), myProject)
                        );
                        shownTools.add(toolWrapper);
                    }
                }
            }
            myRoot.sortChildrenDeep(InspectionResultsViewComparator.getInstance());
            return new Content(myRoot, !shownTools.isEmpty(), shownTools);
        }

        @RequiredReadAction
        private void addTool(InspectionToolWrapper toolWrapper, HighlightDisplayLevel errorLevel) {
            InspectionTreeNode parentNode = getToolParentNode(toolWrapper.getJoinedGroupPath().get(), errorLevel);
            InspectionNode toolNode = new InspectionNode(toolWrapper);
            myProvider.appendToolNodeContent(myGlobalInspectionContext, toolNode, parentNode, myShowStructure);
            myGlobalInspectionContext.getPresentation(toolWrapper)
                .createToolNode(myGlobalInspectionContext, toolNode, myProvider, parentNode, myShowStructure);
        }

        private InspectionTreeNode getToolParentNode(String groupName, HighlightDisplayLevel errorLevel) {
            InspectionTreeNode parent = myGroupedBySeverity
                ? mySeverityGroupNodes.computeIfAbsent(errorLevel, this::createSeverityNode)
                : myRoot;
            if (groupName.isEmpty()) {
                return parent;
            }
            return myGroups.computeIfAbsent(myGroupedBySeverity ? errorLevel : null, level -> new HashMap<>())
                .computeIfAbsent(groupName, name -> {
                    InspectionGroupNode group = new InspectionGroupNode(name);
                    parent.add(group);
                    return group;
                });
        }

        private InspectionSeverityGroupNode createSeverityNode(HighlightDisplayLevel level) {
            InspectionSeverityGroupNode node = new InspectionSeverityGroupNode(myProject, level);
            myRoot.add(node);
            return node;
        }
    }

    // endregion

    // region selection

    @RequiredUIAccess
    private void selectionChanged() {
        syncBrowser();
        updateOccurrences();
        if (!myTree.takeSelectedByCode() && isAutoScrollMode()) {
            navigateToSelected(false);
        }
    }

    @RequiredUIAccess
    private boolean isAutoScrollMode() {
        String activeToolWindowId = ToolWindowManager.getInstance(myProject).getActiveToolWindowId();
        return myGlobalInspectionContext.getUIOptions().AUTOSCROLL_TO_SOURCE
            && (activeToolWindowId == null || activeToolWindowId.equals(ToolWindowId.INSPECTION));
    }

    @RequiredUIAccess
    private void navigateToSelected(boolean requestFocus) {
        List<InspectionTreeNode> nodes = myTree.getSelectedNodes();
        if (nodes.size() != 1) {
            return;
        }
        InspectionTreeNode node = nodes.getFirst();
        myTree.getExecutor().execute(myTree.getComponent(), () -> getNavigatable(node)).whenCompleteAsync((navigatable, error) -> {
            if (navigatable != null && !myDisposed) {
                NavigationRunner.navigate(myProject, navigatable, requestFocus);
            }
        }, getUIAccess());
    }

    @RequiredUIAccess
    private void syncBrowser() {
        List<InspectionTreeNode> nodes = myTree.getSelectedNodes();
        if (nodes.size() != 1) {
            myBrowser.showEmpty();
            return;
        }

        InspectionTreeNode node = nodes.getFirst();
        if (node instanceof RefElementNode || node instanceof ProblemDescriptionNode) {
            myBrowser.showPageFor(node);
        }
        else if (node instanceof InspectionNode inspectionNode) {
            myBrowser.showDescription(inspectionNode.getToolWrapper());
        }
        else {
            myBrowser.showEmpty();
        }
    }

    /**
     * Finds the problems around the selected one, so the actions have nothing to read when they are asked.
     */
    @RequiredUIAccess
    private void updateOccurrences() {
        int request = ++myOccurrencesRequest;
        List<InspectionTreeNode> selected = myTree.getSelectedNodes();
        InspectionTreeNode root = myTree.getRoot();
        InspectionTreeNode node = selected.isEmpty() ? root : selected.getFirst();
        myTree.getExecutor().execute(myTree.getComponent(), () -> findOccurrences(root, node)).whenCompleteAsync((occurrences, error) -> {
            if (request == myOccurrencesRequest && !myDisposed) {
                myOccurrences = occurrences == null ? Occurrences.NONE : occurrences;
                for (ActionToolbar toolbar : myToolbars) {
                    toolbar.updateActionsAsync();
                }
            }
        }, getUIAccess());
    }

    @RequiredReadAction
    private Occurrences findOccurrences(InspectionTreeNode root, InspectionTreeNode selected) {
        List<InspectionTreeNode> nodes = new ArrayList<>();
        int[] selectedIndex = {0};
        root.traverse(node -> {
            if (node == selected) {
                selectedIndex[0] = nodes.size();
            }
            if (node instanceof ProblemDescriptionNode || node instanceof RefElementNode elementNode && !elementNode.hasDescriptorsUnder()) {
                nodes.add(node);
            }
        });
        int index = selectedIndex[0];
        // an inner node stands before the problems in it
        boolean onOccurrence = index < nodes.size() && nodes.get(index) == selected;
        return new Occurrences(findOccurrence(nodes, onOccurrence ? index + 1 : index, 1), findOccurrence(nodes, index - 1, -1));
    }

    @RequiredReadAction
    private @Nullable Occurrence findOccurrence(List<InspectionTreeNode> nodes, int start, int step) {
        for (int i = start; i >= 0 && i < nodes.size(); i += step) {
            InspectionTreeNode node = nodes.get(i);
            Navigatable target = getNavigatable(node);
            if (target != null) {
                return new Occurrence(node, target, i + 1, nodes.size());
            }
        }
        return null;
    }

    @RequiredReadAction
    private static @Nullable PsiElement getPsiElement(RefElementNode node) {
        RefEntity refElement = node.getElement();
        if (refElement == null) {
            return null;
        }
        RefEntity item = refElement.getRefManager().getRefinedElement(refElement);
        PsiElement psiElement = item.isValid() && item instanceof RefElement element ? element.getPsiElement() : null;
        if (psiElement == null) {
            return null;
        }
        CommonProblemDescriptor problem = node.getProblem();
        if (problem != null) {
            psiElement = problem instanceof ProblemDescriptor problemDescriptor ? problemDescriptor.getPsiElement() : null;
        }
        return psiElement != null && psiElement.isValid() ? psiElement : null;
    }

    @RequiredReadAction
    private @Nullable Navigatable getNavigatable(InspectionTreeNode node) {
        if (node instanceof RefElementNode elementNode) {
            PsiElement psiElement = getPsiElement(elementNode);
            return psiElement == null ? null : getSelectedNavigatable(elementNode.getProblem(), psiElement);
        }
        return node instanceof ProblemDescriptionNode descriptionNode && descriptionNode.isValid()
            ? getSelectedNavigatable(descriptionNode.getDescriptor())
            : null;
    }

    @RequiredReadAction
    private @Nullable Navigatable getSelectedNavigatable(@Nullable CommonProblemDescriptor descriptor) {
        PsiElement psiElement = descriptor instanceof ProblemDescriptor problemDescriptor ? problemDescriptor.getPsiElement() : null;
        return getSelectedNavigatable(descriptor, psiElement);
    }

    @RequiredReadAction
    private @Nullable Navigatable getSelectedNavigatable(@Nullable CommonProblemDescriptor descriptor, @Nullable PsiElement psiElement) {
        if (descriptor instanceof ProblemDescriptorBase problemDescriptor) {
            Navigatable navigatable = problemDescriptor.getNavigatable();
            if (navigatable != null) {
                return navigatable;
            }
        }
        if (psiElement == null || !psiElement.isValid()) {
            return null;
        }
        PsiFile containingFile = psiElement.getContainingFile();
        VirtualFile virtualFile = containingFile == null ? null : containingFile.getVirtualFile();

        if (virtualFile != null) {
            int startOffset = psiElement.getTextOffset();
            if (descriptor instanceof ProblemDescriptorBase problemDescriptor) {
                TextRange textRange = problemDescriptor.getTextRangeForNavigation();
                if (textRange != null) {
                    if (virtualFile instanceof VirtualFileWindow virtualFileWindow) {
                        virtualFile = virtualFileWindow.getDelegate();
                    }
                    startOffset = textRange.getStartOffset();
                }
            }
            return new OpenFileDescriptorImpl(myProject, virtualFile, startOffset);
        }
        return null;
    }

    @RequiredUIAccess
    void navigateTo(VirtualFile file, int startOffset, int endOffset) {
        UIAccess uiAccess = getUIAccess();
        FileEditorManager.getInstance(myProject)
            .openTextEditorAsync(new OpenFileDescriptorImpl(myProject, file, startOffset), true)
            .whenCompleteAsync((editor, error) -> {
                if (error != null || editor == null || myProject.isDisposed() || editor.isDisposed()) {
                    return;
                }
                HighlightManager.getInstance(myProject)
                    .addRangeHighlight(editor, startOffset, endOffset, EditorColors.SEARCH_RESULT_ATTRIBUTES, true, null);
            }, uiAccess);
    }

    @RequiredReadAction
    private PsiElement[] collectPsiElements() {
        List<PsiElement> psiElements = new ArrayList<>();
        for (RefEntity refElement : myTree.getSelectedElements()) {
            PsiElement psiElement = refElement instanceof RefElement element ? element.getPsiElement() : null;
            if (psiElement != null && psiElement.isValid()) {
                psiElements.add(psiElement);
            }
        }
        return PsiUtilCore.toPsiElementArray(psiElements);
    }

    // endregion

    @Override
    public void uiDataSnapshot(DataSink sink) {
        sink.set(Project.KEY, myProject);
        sink.set(HelpManager.HELP_ID, HELP_ID);
        sink.set(DATA_KEY, this);
        sink.set(OccurenceNavigator.KEY, myOccurrenceNavigator);

        List<InspectionTreeNode> nodes = myTree.getSelectedNodes();
        if (nodes.size() > 1) {
            sink.lazy(PsiElement.KEY_OF_ARRAY, this::collectPsiElements);
        }
        else if (nodes.size() == 1) {
            InspectionTreeNode node = nodes.getFirst();
            sink.lazy(Navigatable.KEY, () -> getNavigatable(node));
            sink.lazy(PsiElement.KEY, () -> node instanceof RefElementNode elementNode ? getPsiElement(elementNode) : null);
        }
    }

    @Override
    public void dispose() {
        myDisposed = true;
    }

    public Project getProject() {
        return myProject;
    }

    public InspectionTree getTree() {
        return myTree;
    }

    public GlobalInspectionContextImpl getGlobalInspectionContext() {
        return myGlobalInspectionContext;
    }

    public InspectionRVContentProvider getProvider() {
        return myProvider;
    }

    public AnalysisScope getScope() {
        return myScope;
    }

    public @Nullable String getCurrentProfileName() {
        return myInspectionProfile.getDisplayName();
    }

    public InspectionProfile getCurrentProfile() {
        return myInspectionProfile;
    }

    public void updateCurrentProfile() {
        String name = myInspectionProfile.getName();
        myInspectionProfile = (InspectionProfile) myInspectionProfile.getProfileManager().getProfile(name);
    }

    public boolean isProfileDefined() {
        return myInspectionProfile.isEditable();
    }

    public boolean isSingleToolInSelection() {
        return myTree.getSelectedToolWrapper() != null;
    }

    public boolean isRerun() {
        boolean rerun = myRerun;
        myRerun = false;
        return rerun;
    }

    private final class MyOccurenceNavigator implements OccurenceNavigator {
        @Override
        public boolean hasNextOccurence() {
            return myOccurrences.next() != null;
        }

        @Override
        public boolean hasPreviousOccurence() {
            return myOccurrences.previous() != null;
        }

        @RequiredUIAccess
        @Override
        public @Nullable OccurenceInfo goNextOccurence() {
            return go(myOccurrences.next());
        }

        @RequiredUIAccess
        @Override
        public @Nullable OccurenceInfo goPreviousOccurence() {
            return go(myOccurrences.previous());
        }

        @RequiredUIAccess
        private @Nullable OccurenceInfo go(@Nullable Occurrence occurrence) {
            if (occurrence == null) {
                return null;
            }
            // they are around the old place until the new problem is selected
            myOccurrences = Occurrences.NONE;
            myTree.select(occurrence.node());
            return new OccurenceInfo(occurrence.target(), occurrence.index(), occurrence.count());
        }

        @Override
        public String getNextOccurenceActionName() {
            return InspectionLocalize.inspectionActionGoNext().get();
        }

        @Override
        public String getPreviousOccurenceActionName() {
            return InspectionLocalize.inspectionActiongoPrev().get();
        }
    }

    private final class IncludeAction extends LegacyAnAction {
        private IncludeAction() {
            super(InspectionLocalize.inspectionsResultViewIncludeActionText());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            for (InspectionTreeNode node : myTree.getSelectedNodes()) {
                node.amnesty();
            }
            updateResolved();
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation()
                .setEnabled(!myTree.getSelectedNodes().isEmpty() && !myGlobalInspectionContext.getUIOptions().FILTER_RESOLVED_ITEMS);
        }
    }

    private final class ExcludeAction extends LegacyAnAction {
        private ExcludeAction() {
            super(InspectionLocalize.inspectionsResultViewExcludeActionText());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            for (InspectionTreeNode node : myTree.getSelectedNodes()) {
                node.ignoreElement();
            }
            updateResolved();
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(!myTree.getSelectedNodes().isEmpty());
        }
    }

    private class CloseAction extends AnAction implements DumbAware {
        private CloseAction() {
            super(CommonLocalize.actionClose(), LocalizeValue.empty(), PlatformIconGroup.actionsCancel());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            myGlobalInspectionContext.close(true);
        }
    }

    private class EditSettingsAction extends AnAction {
        private EditSettingsAction() {
            super(
                InspectionLocalize.inspectionActionEditSettings(),
                InspectionLocalize.inspectionActionEditSettings(),
                PlatformIconGroup.generalSettings()
            );
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            InspectionProjectProfileManager profileManager = InspectionProjectProfileManager.getInstance(myProject);
            InspectionToolWrapper toolWrapper = myTree.getSelectedToolWrapper();
            boolean profileIsDefined = isProfileDefined();
            InspectionProfile inspectionProfile = profileIsDefined ? myInspectionProfile : profileManager.getInspectionProfile();

            if (toolWrapper != null) {
                HighlightDisplayKey key = toolWrapper.getHighlightDisplayKey();
                new EditInspectionToolsSettingsAction(key).editToolSettings(
                    myProject,
                    (InspectionProfileImpl) inspectionProfile, profileIsDefined
                ).whenComplete((value, error) -> {
                    if (error != null) {
                        return;
                    }

                    if (profileIsDefined) {
                        updateCurrentProfile();
                    }
                });
            }
            else {
                EditInspectionToolsSettingsAction.editToolSettings(myProject, inspectionProfile, profileIsDefined, null).whenComplete((value, error) -> {
                    if (error != null) {
                        return;
                    }

                    if (profileIsDefined) {
                        updateCurrentProfile();
                    }
                });
            }
        }
    }

    private class RerunAction extends LegacyAnAction {
        private RerunAction() {
            super(
                InspectionLocalize.inspectionActionRerun(),
                InspectionLocalize.inspectionActionRerun(),
                PlatformIconGroup.actionsRerun()
            );
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(ReadAction.compute(myScope::isValid));
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            myRerun = true;
            if (myScope.isValid()) {
                AnalysisUIOptions.getInstance(myProject).save(myGlobalInspectionContext.getUIOptions());
                myGlobalInspectionContext.doInspections(myScope);
            }
        }
    }
}
