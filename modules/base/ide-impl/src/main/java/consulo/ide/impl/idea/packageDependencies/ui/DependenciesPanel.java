/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package consulo.ide.impl.idea.packageDependencies.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.HelpManager;
import consulo.application.dumb.DumbAware;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.progress.Task;
import consulo.content.scope.NamedScope;
import consulo.content.scope.PackageSet;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ide.impl.idea.analysis.PerformAnalysisInBackgroundOption;
import consulo.ide.impl.idea.packageDependencies.BackwardDependenciesBuilder;
import consulo.ide.impl.idea.packageDependencies.DependenciesBuilder;
import consulo.ide.impl.idea.packageDependencies.DependenciesToolWindow;
import consulo.ide.impl.idea.packageDependencies.DependencyUISettings;
import consulo.ide.impl.idea.packageDependencies.ForwardDependenciesBuilder;
import consulo.ide.impl.idea.packageDependencies.actions.AnalyzeDependenciesHandler;
import consulo.ide.impl.idea.packageDependencies.actions.BackwardDependenciesHandler;
import consulo.ide.setting.ShowSettingsUtil;
import consulo.language.editor.packageDependency.DependencyRule;
import consulo.language.editor.packageDependency.DependencyValidationManager;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.localize.AnalysisScopeLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiFileSystemItem;
import consulo.language.psi.PsiManager;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.ModuleManager;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRunner;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.project.macro.ProjectPathMacroManager;
import consulo.ui.Component;
import consulo.ui.HtmlView;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.Tree;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.ex.action.*;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.style.StandardColors;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.jdom.JDOMUtil;
import consulo.util.lang.StringUtil;
import consulo.util.lang.SystemProperties;
import consulo.util.lang.xml.XmlStringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jdom.Document;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The files at the left depend on the files at the right, or are used by them. The usages of what is selected are below.
 */
public class DependenciesPanel implements Disposable, UiDataProvider {
    private static final Logger LOG = Logger.getInstance(DependenciesPanel.class);

    private static final String HELP_ID = "dependency.viewer.tool.window";

    /**
     * What the right tree shows for the files selected at the left.
     *
     * @param violatedRules the text about the rules which these files break, empty if there are none
     */
    private record RightContent(PackageDependenciesNode root, LocalizeValue violatedRules) {
    }

    private final Project myProject;
    // they are read in background while an action changes them
    private final Map<PsiFile, Set<PsiFile>> myDependencies = new ConcurrentHashMap<>();
    private volatile Map<VirtualFile, Map<DependencyRule, Set<PsiFile>>> myIllegalDependencies = Map.of();
    private final List<DependenciesBuilder> myBuilders;
    private final Set<PsiFile> myExcluded;
    private final DependencyPanelSettings mySettings = new DependencyPanelSettings();

    private final boolean myForward;
    private final AnalysisScope myScopeOfInterest;
    private final int myTransitiveBorder;

    private final DependenciesTree myLeftTree;
    private final DependenciesTree myRightTree;
    private final DependenciesUsagesPanel myUsagesPanel;
    private final Label myViolatedRulesLabel = Label.create();
    private final DockLayout myRootLayout;

    private @Nullable Content myContent;
    private int myRightTreeRequest;
    private volatile boolean myDisposed;

    @RequiredUIAccess
    public DependenciesPanel(Project project, List<DependenciesBuilder> builders, Set<PsiFile> excluded) {
        myProject = project;
        myBuilders = builders;
        myExcluded = excluded;
        DependenciesBuilder main = myBuilders.get(0);
        myForward = !main.isBackward();
        myScopeOfInterest = main.getScopeOfInterest();
        myTransitiveBorder = main.getTransitiveBorder();
        for (DependenciesBuilder builder : builders) {
            myDependencies.putAll(builder.getDependencies());
        }
        exclude(excluded);

        myUsagesPanel = new DependenciesUsagesPanel(myProject, myBuilders);
        Disposer.register(this, myUsagesPanel);
        myLeftTree = new DependenciesTree(project, this);
        myRightTree = new DependenciesTree(project, this);

        TwoComponentSplitLayout treeSplitLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        treeSplitLayout.setFirstComponent(createTreeComponent(myLeftTree, false));
        treeSplitLayout.setSecondComponent(createTreeComponent(myRightTree, true));

        myViolatedRulesLabel.setForegroundColor(StandardColors.RED);
        myViolatedRulesLabel.setVisible(false);
        DockLayout treesLayout = DockLayout.create(Space.NONE);
        treesLayout.center(treeSplitLayout);
        treesLayout.bottom(myViolatedRulesLabel);

        TwoComponentSplitLayout splitLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.VERTICAL);
        splitLayout.setFirstComponent(treesLayout);
        splitLayout.setSecondComponent(myUsagesPanel.getUIComponent());

        ActionToolbar toolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar("DependenciesToolbar", createActions(), ActionToolbar.Style.HORIZONTAL);
        toolbar.setTargetUIComponent(treesLayout);

        myRootLayout = DockLayout.create(Space.NONE);
        myRootLayout.top(toolbar.getUIComponent());
        myRootLayout.center(splitLayout);
        myRootLayout.putUserData(UiDataProvider.KEY, this);
        new RerunAction().registerCustomShortcutSet(CommonShortcuts.getRerun(), myRootLayout, this);

        PsiFile singleFile = builders.size() == 1
            && main.getScope().getScopeType() == AnalysisScope.FILE
            && myDependencies.size() == 1 ? myDependencies.keySet().iterator().next() : null;
        rebuild(singleFile);
    }

    public Component getUIComponent() {
        return myRootLayout;
    }

    public void setContent(Content content) {
        myContent = content;
    }

    private UIAccess getUIAccess() {
        return myProject.getUIAccess();
    }

    // region components

    @RequiredUIAccess
    private Component createTreeComponent(DependenciesTree tree, boolean isRightTree) {
        Tree<PackageDependenciesNode> component = tree.getComponent();
        component.addSelectListener(event -> {
            if (isRightTree) {
                updateUsages();
            }
            else {
                updateRightTree();
            }
        });
        component.addDoubleClickListener(event -> {
            if (event.getValue().isLeaf()) {
                navigateToSelected(tree, true);
            }
        });
        component.addContextMenuListener(event -> showContextMenu(event, component, isRightTree));
        DumbAwareAction.create(event -> navigateToSelected(tree, false)).registerCustomShortcutSet(CommonShortcuts.ENTER, component, this);

        ScrollableLayout layout = ScrollableLayout.create(component);
        layout.putUserData(UiDataProvider.KEY, sink -> {
            PackageDependenciesNode node = tree.getSelectedNode();
            if (node != null) {
                sink.set(Navigatable.KEY, node);
                sink.lazy(PsiElement.KEY, () -> getValidElement(node));
            }
        });
        return layout;
    }

    @RequiredUIAccess
    private void navigateToSelected(DependenciesTree tree, boolean requestFocus) {
        PackageDependenciesNode node = tree.getSelectedNode();
        if (node != null) {
            NavigationRunner.navigate(myProject, node, requestFocus);
        }
    }

    @RequiredReadAction
    private static @Nullable PsiElement getValidElement(PackageDependenciesNode node) {
        PsiElement element = node.getPsiElement();
        return element != null && element.isValid() ? element : null;
    }

    private ActionGroup createActions() {
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        group.add(new CloseAction());
        group.add(new RerunAction());
        group.add(new FlattenPackagesAction());
        group.add(new ShowFilesAction());
        if (ModuleManager.getInstance(myProject).getModules().length > 1) {
            group.add(new ShowModulesAction());
            group.add(new ShowModuleGroupsAction());
        }
        group.add(new GroupByScopeTypeAction());
        group.add(new FilterLegalsAction());
        group.add(new MarkAsIllegalAction());
        group.add(new ChooseScopeTypeAction());
        group.add(new EditDependencyRulesAction());
        group.add(CommonActionsManager.getInstance().createExportToTextFileAction(new DependenciesExporterToTextFile()));
        group.add(new ContextHelpAction(HELP_ID));
        return group.build();
    }

    @RequiredUIAccess
    private void showContextMenu(ContextMenuEvent event, Component tree, boolean isRightTree) {
        ActionManager actionManager = ActionManager.getInstance();
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        group.add(actionManager.getAction(IdeActions.ACTION_EDIT_SOURCE));
        group.add(actionManager.getAction(IdeActions.GROUP_VERSION_CONTROLS));
        if (isRightTree) {
            group.add(actionManager.getAction(IdeActions.GROUP_ANALYZE));
            group.add(new AddToScopeAction());
            group.add(new SelectInLeftTreeAction());
            group.add(new ShowDetailedInformationAction());
        }
        else {
            group.add(new RemoveFromScopeAction());
        }

        ActionPopupMenu menu = actionManager.createActionPopupMenu("DependenciesPopup", group.build());
        menu.setTargetComponent(tree);
        menu.show(event.getComponent(), event.getInputDetails().getX(), event.getInputDetails().getY());
    }

    // endregion

    // region content

    private void exclude(Collection<PsiFile> excluded) {
        myDependencies.keySet().removeAll(excluded);
    }

    /**
     * Runs the task in background with a read lock.
     */
    private <T> CompletableFuture<T> compute(@RequiredReadAction Supplier<T> task) {
        return myLeftTree.getExecutor().execute(myLeftTree.getComponent(), task);
    }

    @RequiredUIAccess
    private void rebuild() {
        rebuild(null);
    }

    /**
     * Checks the rules again and builds both trees.
     *
     * @param toSelect what to select at the left then
     */
    @RequiredUIAccess
    private void rebuild(@Nullable PsiElement toSelect) {
        if (myDisposed) {
            return;
        }
        List<DependenciesBuilder> builders = List.copyOf(myBuilders);
        compute(() -> {
            Map<VirtualFile, Map<DependencyRule, Set<PsiFile>>> illegalDependencies = new HashMap<>();
            for (DependenciesBuilder builder : builders) {
                builder.getIllegalDependencies().forEach((file, rules) -> illegalDependencies.put(file.getVirtualFile(), rules));
            }
            myIllegalDependencies = illegalDependencies;
            return buildRoot(new HashSet<>(myDependencies.keySet()), illegalDependencies::containsKey);
        })
            .thenComposeAsync(root -> myLeftTree.setRoot(root).thenApply(ignored -> root), getUIAccess())
            .thenComposeAsync(root -> {
                if (toSelect != null) {
                    return selectInLeftTree(root, toSelect);
                }
                return myLeftTree.getSelectedNodes().isEmpty() && root.getChildCount() > 0
                    ? myLeftTree.select((PackageDependenciesNode) root.getChildAt(0))
                    : CompletableFuture.completedFuture(null);
            }, getUIAccess())
            .whenCompleteAsync((ignored, error) -> {
                if (error != null) {
                    logError(error);
                }
                updateRightTree();
            }, getUIAccess());
    }

    private void logError(Throwable error) {
        if (!myDisposed) {
            LOG.error(error);
        }
    }

    @RequiredReadAction
    private PackageDependenciesNode buildRoot(Set<PsiFile> files, Marker marker) {
        PatternDialectProvider provider = Objects.requireNonNull(PatternDialectProvider.findById(mySettings.SCOPE_TYPE));
        return (PackageDependenciesNode) provider.createTreeModel(myProject, files, marker, mySettings).getRoot();
    }

    @RequiredUIAccess
    private CompletableFuture<Void> selectInLeftTree(PackageDependenciesNode root, PsiElement element) {
        return compute(() -> {
            PsiManager manager = PsiManager.getInstance(myProject);
            Enumeration<?> nodes = root.breadthFirstEnumeration();
            while (nodes.hasMoreElements()) {
                PackageDependenciesNode node = (PackageDependenciesNode) nodes.nextElement();
                if (manager.areElementsEquivalent(node.getPsiElement(), element)) {
                    return node;
                }
            }
            return null;
        }).thenComposeAsync(
            node -> node == null || node == root ? CompletableFuture.completedFuture(null) : myLeftTree.select(node),
            getUIAccess()
        );
    }

    @RequiredUIAccess
    private void updateRightTree() {
        if (myDisposed) {
            return;
        }
        int request = ++myRightTreeRequest;
        List<PackageDependenciesNode> selected = myLeftTree.getSelectedNodes();
        compute(() -> createRightContent(getFiles(selected))).thenComposeAsync(content -> {
            if (request != myRightTreeRequest || myDisposed) {
                return CompletableFuture.completedFuture(null);
            }
            myViolatedRulesLabel.setText(content.violatedRules());
            myViolatedRulesLabel.setVisible(content.violatedRules().isNotEmpty());
            return myRightTree.setRoot(content.root()).thenRunAsync(this::updateUsages, getUIAccess());
        }, getUIAccess()).whenComplete((ignored, error) -> {
            if (error != null) {
                logError(error);
            }
        });
    }

    @RequiredReadAction
    private RightContent createRightContent(Set<PsiFile> scope) {
        Map<VirtualFile, Map<DependencyRule, Set<PsiFile>>> allIllegalDependencies = myIllegalDependencies;
        Set<PsiFile> dependencies = new HashSet<>();
        Set<VirtualFile> illegalDependencies = new HashSet<>();
        Set<String> rules = new LinkedHashSet<>();
        for (PsiFile file : scope) {
            allIllegalDependencies.getOrDefault(file.getVirtualFile(), Map.of()).forEach((rule, files) -> {
                rules.add(rule.getDisplayText());
                for (PsiFile illegalFile : files) {
                    illegalDependencies.add(illegalFile.getVirtualFile());
                }
            });
            for (PsiFile dependency : myDependencies.getOrDefault(file, Set.of())) {
                if (dependency != null && dependency.isValid()) {
                    dependencies.add(dependency);
                }
            }
        }
        dependencies.removeAll(scope);
        return new RightContent(
            buildRoot(dependencies, illegalDependencies::contains),
            rules.isEmpty()
                ? LocalizeValue.empty()
                : AnalysisScopeLocalize.statusBarRuleViolationMessage(rules.size(), String.join("; ", rules))
        );
    }

    @RequiredUIAccess
    private void updateUsages() {
        if (myDisposed) {
            return;
        }
        List<PackageDependenciesNode> searchIn = myLeftTree.getSelectedNodes();
        List<PackageDependenciesNode> searchFor = myRightTree.getSelectedNodes();
        if (searchIn.isEmpty() || searchFor.isEmpty()) {
            myUsagesPanel.setToInitialPosition();
        }
        else {
            myUsagesPanel.findUsages(() -> getFiles(searchIn), () -> getFiles(searchFor));
        }
    }

    @RequiredReadAction
    private Set<PsiFile> getFiles(List<PackageDependenciesNode> nodes) {
        Set<PsiFile> result = new HashSet<>();
        for (PackageDependenciesNode node : nodes) {
            node.fillFiles(result, !mySettings.UI_FLATTEN_PACKAGES);
        }
        return result;
    }

    @RequiredReadAction
    private void processDependencies(Set<PsiFile> searchIn, Set<PsiFile> searchFor, Predicate<List<PsiFile>> processor) {
        if (myTransitiveBorder == 0) {
            return;
        }
        for (DependenciesBuilder builder : List.copyOf(myBuilders)) {
            for (PsiFile from : searchIn) {
                for (PsiFile to : searchFor) {
                    List<List<PsiFile>> paths = builder.findPaths(from, to);
                    paths.sort(Comparator.comparingInt(List::size));
                    for (List<PsiFile> path : paths) {
                        if (!path.isEmpty()) {
                            path.add(0, from);
                            path.add(to);
                            if (!processor.test(path)) {
                                return;
                            }
                        }
                    }
                }
            }
        }
    }

    // endregion

    @Override
    public void uiDataSnapshot(DataSink sink) {
        sink.set(Project.KEY, myProject);
        sink.set(HelpManager.HELP_ID, HELP_ID);
        PackageDependenciesNode node = myRightTree.getSelectedNode();
        if (node != null) {
            sink.lazy(PsiElement.KEY, () -> getValidElement(node));
        }
    }

    @Override
    public void dispose() {
        myDisposed = true;
        FileTreeModelBuilder.clearCaches(myProject);
    }

    @RequiredUIAccess
    private void close() {
        if (myContent != null) {
            DependenciesToolWindow.getInstance(myProject).closeContent(myContent);
        }
        mySettings.copyToApplicationDependencySettings();
    }

    private final class CloseAction extends AnAction implements DumbAware {
        private CloseAction() {
            super(
                CommonLocalize.actionClose(),
                AnalysisScopeLocalize.actionCloseDependencyDescription(),
                PlatformIconGroup.actionsCancel()
            );
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            close();
        }
    }

    /**
     * Changes how the files are shown.
     */
    private abstract class SettingAction extends ToggleAction {
        private SettingAction(LocalizeValue text, LocalizeValue description, Image icon) {
            super(text, description, icon);
        }

        protected abstract void change(boolean flag);

        @RequiredUIAccess
        @Override
        public final void setSelected(AnActionEvent event, boolean flag) {
            change(flag);
            rebuild();
        }
    }

    private final class FlattenPackagesAction extends SettingAction {
        private FlattenPackagesAction() {
            super(
                AnalysisScopeLocalize.actionFlattenPackages(),
                AnalysisScopeLocalize.actionFlattenPackages(),
                PlatformIconGroup.objectbrowserFlattenpackages()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent event) {
            return mySettings.UI_FLATTEN_PACKAGES;
        }

        @Override
        protected void change(boolean flag) {
            DependencyUISettings.getInstance().UI_FLATTEN_PACKAGES = flag;
            mySettings.UI_FLATTEN_PACKAGES = flag;
        }
    }

    private final class ShowFilesAction extends SettingAction {
        private ShowFilesAction() {
            super(
                AnalysisScopeLocalize.actionShowFiles(),
                AnalysisScopeLocalize.actionShowFilesDescription(),
                PlatformIconGroup.filetypesUnknown()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent event) {
            return mySettings.UI_SHOW_FILES;
        }

        @Override
        protected void change(boolean flag) {
            DependencyUISettings.getInstance().UI_SHOW_FILES = flag;
            mySettings.UI_SHOW_FILES = flag;
        }
    }

    private final class ShowModulesAction extends SettingAction {
        private ShowModulesAction() {
            super(
                AnalysisScopeLocalize.actionShowModules(),
                AnalysisScopeLocalize.actionShowModulesDescription(),
                PlatformIconGroup.actionsGroupbymodule()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent event) {
            return mySettings.UI_SHOW_MODULES;
        }

        @Override
        protected void change(boolean flag) {
            DependencyUISettings.getInstance().UI_SHOW_MODULES = flag;
            mySettings.UI_SHOW_MODULES = flag;
        }
    }

    private final class ShowModuleGroupsAction extends SettingAction {
        private ShowModuleGroupsAction() {
            super(
                LocalizeValue.localizeTODO("Show module groups"),
                LocalizeValue.localizeTODO("Show module groups"),
                PlatformIconGroup.actionsGroupbymodulegroup()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent event) {
            return mySettings.UI_SHOW_MODULE_GROUPS;
        }

        @Override
        protected void change(boolean flag) {
            DependencyUISettings.getInstance().UI_SHOW_MODULE_GROUPS = flag;
            mySettings.UI_SHOW_MODULE_GROUPS = flag;
        }

        @Override
        public void update(AnActionEvent e) {
            super.update(e);
            e.getPresentation().setEnabled(mySettings.UI_SHOW_MODULES);
        }
    }

    private final class GroupByScopeTypeAction extends SettingAction {
        private GroupByScopeTypeAction() {
            super(
                AnalysisScopeLocalize.actionGroupByScopeType(),
                AnalysisScopeLocalize.actionGroupByScopeTypeDescription(),
                PlatformIconGroup.actionsGroupbytestproduction()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent event) {
            return mySettings.UI_GROUP_BY_SCOPE_TYPE;
        }

        @Override
        protected void change(boolean flag) {
            DependencyUISettings.getInstance().UI_GROUP_BY_SCOPE_TYPE = flag;
            mySettings.UI_GROUP_BY_SCOPE_TYPE = flag;
        }
    }

    private final class FilterLegalsAction extends SettingAction {
        private FilterLegalsAction() {
            super(
                AnalysisScopeLocalize.actionShowIllegalsOnly(),
                AnalysisScopeLocalize.actionShowIllegalsOnlyDescription(),
                PlatformIconGroup.generalFilter()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent event) {
            return mySettings.UI_FILTER_LEGALS;
        }

        @Override
        protected void change(boolean flag) {
            DependencyUISettings.getInstance().UI_FILTER_LEGALS = flag;
            mySettings.UI_FILTER_LEGALS = flag;
        }
    }

    private final class EditDependencyRulesAction extends AnAction {
        private EditDependencyRulesAction() {
            super(
                AnalysisScopeLocalize.actionEditRules(),
                AnalysisScopeLocalize.actionEditRulesDescription(),
                PlatformIconGroup.generalSettings()
            );
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            ShowSettingsUtil.getInstance()
                .editConfigurable(myRootLayout, new DependencyConfigurable(myProject))
                .whenCompleteAsync((value, error) -> {
                    if (error == null) {
                        rebuild();
                    }
                }, getUIAccess());
        }
    }

    private class DependenciesExporterToTextFile implements ExporterToTextFile {
        @Override
        public String getReportText() {
            Element rootElement = new Element("root");
            rootElement.setAttribute("isBackward", String.valueOf(!myForward));
            List<PsiFile> files = new ArrayList<>(myDependencies.keySet());
            Collections.sort(files, (f1, f2) -> {
                VirtualFile virtualFile1 = f1.getVirtualFile();
                VirtualFile virtualFile2 = f2.getVirtualFile();
                if (virtualFile1 != null && virtualFile2 != null) {
                    return virtualFile1.getPath().compareToIgnoreCase(virtualFile2.getPath());
                }
                return 0;
            });
            for (PsiFile file : files) {
                Element fileElement = new Element("file");
                fileElement.setAttribute("path", file.getVirtualFile().getPath());
                for (PsiFile dep : myDependencies.get(file)) {
                    Element depElement = new Element("dependency");
                    depElement.setAttribute("path", dep.getVirtualFile().getPath());
                    fileElement.addContent(depElement);
                }
                rootElement.addContent(fileElement);
            }
            ProjectPathMacroManager.getInstance(myProject).collapsePaths(rootElement);
            return JDOMUtil.writeDocument(new Document(rootElement), SystemProperties.getLineSeparator());
        }

        @Override
        public String getDefaultFilePath() {
            return "";
        }

        @Override
        public void exportedTo(String filePath) {
        }

        @Override
        public boolean canExport() {
            return true;
        }
    }


    private class RerunAction extends LegacyAnAction {
        private RerunAction() {
            super(CommonLocalize.actionRerun(), AnalysisScopeLocalize.actionRerunDependency(), PlatformIconGroup.actionsRerun());
        }

        @Override
        public void update(AnActionEvent e) {
            boolean enabled = true;
            for (DependenciesBuilder builder : List.copyOf(myBuilders)) {
                enabled &= builder.getScope().isValid();
            }
            e.getPresentation().setEnabled(enabled);
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            close();
            List<AnalysisScope> scopes = new ArrayList<>();
            for (DependenciesBuilder builder : myBuilders) {
                AnalysisScope scope = builder.getScope();
                scope.invalidate();
                scopes.add(scope);
            }
            if (myForward) {
                new AnalyzeDependenciesHandler(myProject, scopes, myTransitiveBorder, myExcluded).analyze();
            }
            else {
                new BackwardDependenciesHandler(myProject, scopes, myScopeOfInterest, myExcluded).analyze();
            }
        }
    }

    /**
     * An action on what is selected in the trees. Whether it is possible is found in background.
     */
    private abstract class SelectionAction extends AnAction implements AnActionWithAsyncUpdate {
        private SelectionAction(LocalizeValue text, LocalizeValue description, @Nullable Image icon) {
            super(text, description, icon);
        }

        @RequiredReadAction
        protected abstract boolean isEnabled();

        @Override
        public Coroutine<?, ?> updateAsync(AnActionEvent e) {
            return ActionSafeReadLock.run(e, presentation -> {
            }, presentation -> presentation.setEnabled(isEnabled())).toCoroutine();
        }
    }

    private final class ShowDetailedInformationAction extends SelectionAction {
        private ShowDetailedInformationAction() {
            super(LocalizeValue.localizeTODO("Show indirect dependencies"), LocalizeValue.empty(), null);
        }

        @RequiredReadAction
        @Override
        protected boolean isEnabled() {
            boolean[] found = {false};
            processDependencies(getFiles(myLeftTree.getSelectedNodes()), getFiles(myRightTree.getSelectedNodes()), path -> {
                found[0] = true;
                return false;
            });
            return found[0];
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            List<PackageDependenciesNode> left = myLeftTree.getSelectedNodes();
            List<PackageDependenciesNode> right = myRightTree.getSelectedNodes();
            DataContext dataContext = e.getDataContext();
            compute(() -> {
                List<String> lines = new ArrayList<>();
                processDependencies(getFiles(left), getFiles(right), path -> {
                    lines.add(XmlStringUtil.escapeString(StringUtil.join(path, PsiFileSystemItem::getName, " -> ")));
                    return true;
                });
                return String.join("<br>", lines);
            }).thenAcceptAsync(text -> {
                HtmlView view = HtmlView.create();
                view.setSizeToContent(true);
                view.render(new HtmlView.RenderData(XmlStringUtil.wrapInHtml(text))).thenRunAsync(
                    () -> JBPopupFactory.getInstance()
                        .createComponentPopupBuilder(view, view)
                        .setTitle("Dependencies")
                        .setMovable(true)
                        .createPopup()
                        .showInBestPositionFor(dataContext),
                    getUIAccess()
                );
            }, getUIAccess());
        }
    }

    private final class RemoveFromScopeAction extends SelectionAction {
        private RemoveFromScopeAction() {
            super(LocalizeValue.localizeTODO("Remove from scope"), LocalizeValue.empty(), null);
        }

        @RequiredReadAction
        @Override
        protected boolean isEnabled() {
            return !getFiles(myLeftTree.getSelectedNodes()).isEmpty();
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            List<PackageDependenciesNode> left = myLeftTree.getSelectedNodes();
            compute(() -> getFiles(left)).thenAcceptAsync(files -> {
                myExcluded.addAll(files);
                exclude(files);
                rebuild();
            }, getUIAccess());
        }
    }

    private final class AddToScopeAction extends SelectionAction {
        private AddToScopeAction() {
            super(LocalizeValue.localizeTODO("Add to scope"), LocalizeValue.empty(), null);
        }

        @RequiredReadAction
        @Override
        protected boolean isEnabled() {
            return getScope(myRightTree.getSelectedNodes()) != null;
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            List<PackageDependenciesNode> right = myRightTree.getSelectedNodes();
            compute(() -> getScope(right)).thenAcceptAsync(scope -> {
                if (scope != null) {
                    analyze(scope);
                }
            }, getUIAccess());
        }

        @RequiredUIAccess
        private void analyze(AnalysisScope scope) {
            DependenciesBuilder builder = myForward
                ? new ForwardDependenciesBuilder(myProject, scope, myTransitiveBorder)
                : new BackwardDependenciesBuilder(myProject, scope, myScopeOfInterest);
            ProgressManager.getInstance().run(new Task.Backgroundable(
                myProject,
                AnalysisScopeLocalize.packageDependenciesProgressTitle(),
                true,
                new PerformAnalysisInBackgroundOption(myProject)
            ) {
                @Override
                public void run(ProgressIndicator indicator) {
                    builder.analyze();
                }

                @RequiredUIAccess
                @Override
                public void onSuccess() {
                    myBuilders.add(builder);
                    myDependencies.putAll(builder.getDependencies());
                    exclude(myExcluded);
                    rebuild();
                }
            });
        }

        @RequiredReadAction
        private @Nullable AnalysisScope getScope(List<PackageDependenciesNode> nodes) {
            Set<PsiFile> selectedFiles = getFiles(nodes);
            selectedFiles.removeAll(myDependencies.keySet());

            List<VirtualFile> files = new ArrayList<>();
            ProjectFileIndex fileIndex = ProjectRootManager.getInstance(myProject).getFileIndex();
            for (PsiFile psiFile : selectedFiles) {
                VirtualFile file = psiFile.getVirtualFile();
                if (file != null && fileIndex.isInContent(file)) {
                    files.add(file);
                }
            }
            return files.isEmpty() ? null : new AnalysisScope(myProject, files);
        }
    }

    private final class SelectInLeftTreeAction extends SelectionAction {
        private SelectInLeftTreeAction() {
            super(
                AnalysisScopeLocalize.actionSelectInLeftTree(),
                AnalysisScopeLocalize.actionSelectInLeftTreeDescription(),
                null
            );
        }

        @RequiredReadAction
        @Override
        protected boolean isEnabled() {
            PackageDependenciesNode node = myRightTree.getSelectedNode();
            return node != null && node.canSelectInLeftTree(myDependencies);
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            PackageDependenciesNode node = myRightTree.getSelectedNode();
            if (node == null) {
                return;
            }
            compute(() -> getValidElement(node)).thenAcceptAsync(element -> {
                if (element != null) {
                    DependencyUISettings.getInstance().UI_FILTER_LEGALS = false;
                    mySettings.UI_FILTER_LEGALS = false;
                    rebuild(element);
                }
            }, getUIAccess());
        }
    }

    private final class MarkAsIllegalAction extends SelectionAction {
        /**
         * @param hasDirectDependencies whether something at the left depends on something at the right not only through other files
         */
        private record NewRule(PackageSet left, PackageSet right, boolean hasDirectDependencies) {
        }

        private MarkAsIllegalAction() {
            super(
                AnalysisScopeLocalize.markDependencyIllegalText(),
                AnalysisScopeLocalize.markDependencyIllegalText(),
                PlatformIconGroup.actionsLightning()
            );
        }

        @RequiredReadAction
        private @Nullable PackageSet createPackageSet(@Nullable PackageDependenciesNode node) {
            PatternDialectProvider provider = PatternDialectProvider.findById(mySettings.SCOPE_TYPE);
            if (node == null || provider == null) {
                return null;
            }
            PackageSet packageSet = provider.createPackageSet(node, true);
            return packageSet == null ? provider.createPackageSet(node, false) : packageSet;
        }

        @RequiredReadAction
        @Override
        protected boolean isEnabled() {
            return createPackageSet(myLeftTree.getSelectedNode()) != null && createPackageSet(myRightTree.getSelectedNode()) != null;
        }

        @RequiredReadAction
        private boolean hasDirectDependencies(Set<PsiFile> searchIn, Set<PsiFile> searchFor) {
            if (myTransitiveBorder == 0) {
                return true;
            }
            for (DependenciesBuilder builder : List.copyOf(myBuilders)) {
                for (PsiFile from : searchIn) {
                    for (PsiFile to : searchFor) {
                        for (List<PsiFile> path : builder.findPaths(from, to)) {
                            if (path.isEmpty()) {
                                return true;
                            }
                        }
                    }
                }
            }
            return false;
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            PackageDependenciesNode leftNode = myLeftTree.getSelectedNode();
            PackageDependenciesNode rightNode = myRightTree.getSelectedNode();
            if (leftNode == null || rightNode == null) {
                return;
            }
            compute(() -> {
                PackageSet left = createPackageSet(leftNode);
                PackageSet right = createPackageSet(rightNode);
                return left == null || right == null
                    ? null
                    : new NewRule(left, right, hasDirectDependencies(getFiles(List.of(leftNode)), getFiles(List.of(rightNode))));
            }).thenAcceptAsync(this::addRule, getUIAccess());
        }

        @RequiredUIAccess
        private void addRule(@Nullable NewRule rule) {
            if (rule == null) {
                return;
            }
            if (!rule.hasDirectDependencies()) {
                MessageBoxes.okError(LocalizeValue.localizeTODO(
                        "Rule was not added.\n There is no direct dependency between '" + rule.left().getText() + "'" +
                            " and '" + rule.right().getText() + "'"
                    ))
                    .title(AnalysisScopeLocalize.markDependencyIllegalText())
                    .showAsync(myProject);
                return;
            }
            DependencyValidationManager.getInstance(myProject).addRule(new DependencyRule(
                new NamedScope.UnnamedScope(rule.left()),
                new NamedScope.UnnamedScope(rule.right()),
                true
            ));
            rebuild();
        }
    }

    private final class ChooseScopeTypeAction extends ComboBoxAction {
        @Override
        protected ActionGroup createPopupActionGroup(DataContext context) {
            ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
            myProject.getApplication().getExtensionPoint(PatternDialectProvider.class).forEach(
                provider -> group.add(DumbAwareAction.create(LocalizeValue.of(provider.getDisplayName()), event -> {
                    mySettings.SCOPE_TYPE = provider.getId();
                    DependencyUISettings.getInstance().setScopeType(provider.getId());
                    rebuild();
                }))
            );
            return group.build();
        }

        @Override
        public void update(AnActionEvent e) {
            super.update(e);
            PatternDialectProvider provider = PatternDialectProvider.findById(mySettings.SCOPE_TYPE);
            if (provider != null) {
                e.getPresentation().setText(LocalizeValue.of(provider.getDisplayName()));
                e.getPresentation().setIcon(provider.getIcon());
            }
        }
    }

    public static class DependencyPanelSettings {
        public boolean UI_FLATTEN_PACKAGES = true;
        public boolean UI_SHOW_FILES = false;
        public boolean UI_SHOW_MODULES = true;
        public boolean UI_SHOW_MODULE_GROUPS = true;
        public boolean UI_FILTER_LEGALS = false;
        public boolean UI_GROUP_BY_SCOPE_TYPE = true;
        public String SCOPE_TYPE;
        public boolean UI_COMPACT_EMPTY_MIDDLE_PACKAGES = true;
        public boolean UI_FILTER_OUT_OF_CYCLE_PACKAGES = true;

        public DependencyPanelSettings() {
            DependencyUISettings settings = DependencyUISettings.getInstance();
            UI_FLATTEN_PACKAGES = settings.UI_FLATTEN_PACKAGES;
            UI_SHOW_FILES = settings.UI_SHOW_FILES;
            UI_SHOW_MODULES = settings.UI_SHOW_MODULES;
            UI_SHOW_MODULE_GROUPS = settings.UI_SHOW_MODULE_GROUPS;
            UI_FILTER_LEGALS = settings.UI_FILTER_LEGALS;
            UI_GROUP_BY_SCOPE_TYPE = settings.UI_GROUP_BY_SCOPE_TYPE;
            SCOPE_TYPE = settings.getScopeType();
            UI_COMPACT_EMPTY_MIDDLE_PACKAGES = settings.UI_COMPACT_EMPTY_MIDDLE_PACKAGES;
            UI_FILTER_OUT_OF_CYCLE_PACKAGES = settings.UI_FILTER_OUT_OF_CYCLE_PACKAGES;
        }

        public void copyToApplicationDependencySettings() {
            DependencyUISettings settings = DependencyUISettings.getInstance();
            settings.UI_FLATTEN_PACKAGES = UI_FLATTEN_PACKAGES;
            settings.UI_SHOW_FILES = UI_SHOW_FILES;
            settings.UI_SHOW_MODULES = UI_SHOW_MODULES;
            settings.UI_SHOW_MODULE_GROUPS = UI_SHOW_MODULE_GROUPS;
            settings.UI_FILTER_LEGALS = UI_FILTER_LEGALS;
            settings.UI_GROUP_BY_SCOPE_TYPE = UI_GROUP_BY_SCOPE_TYPE;
            settings.setScopeType(SCOPE_TYPE);
            settings.UI_COMPACT_EMPTY_MIDDLE_PACKAGES = UI_COMPACT_EMPTY_MIDDLE_PACKAGES;
            settings.UI_FILTER_OUT_OF_CYCLE_PACKAGES = UI_FILTER_OUT_OF_CYCLE_PACKAGES;
        }
    }
}
