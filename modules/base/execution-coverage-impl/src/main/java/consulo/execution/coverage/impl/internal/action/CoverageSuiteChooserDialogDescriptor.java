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
package consulo.execution.coverage.impl.internal.action;

import consulo.application.Application;
import consulo.application.util.DateFormatUtil;
import consulo.disposer.Disposable;
import consulo.execution.coverage.CoverageEngine;
import consulo.execution.coverage.CoverageFileProvider;
import consulo.execution.coverage.CoverageRunner;
import consulo.execution.coverage.CoverageSuite;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.DefaultCoverageFileProvider;
import consulo.execution.coverage.impl.internal.CoverageDataManagerImpl;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.fileChooser.FileChooser;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.CheckBoxTree;
import consulo.ui.CheckBoxTreePolicy;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.WidthAndHeight;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.dialog.Dialog;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogCancelAction;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.PlaceholderLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.util.collection.ArrayUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * The known coverage suites grouped by the runner which made them, the checked ones are shown on OK.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
public class CoverageSuiteChooserDialogDescriptor extends DialogDescriptor {
    public static final String TREE_ID = "coverage.suites";
    public static final String DIFFERENT_ENGINES_MESSAGE_ID = "coverage.different.engines";

    private static final Comparator<CoverageSuite> BY_NAME =
        Comparator.comparing(CoverageSuite::getPresentableName, String.CASE_INSENSITIVE_ORDER);

    /**
     * @param children groups or suites
     */
    private record Group(LocalizeValue name, List<Object> children) {
    }

    private static class SuitesTreeModel implements TreeModel<Object> {
        private List<Group> myGroups = List.of();

        @Override
        public void buildChildren(Function<Object, TreeNode<Object>> nodeFactory, @Nullable Object parentValue) {
            List<?> children = parentValue == null ? myGroups : parentValue instanceof Group group ? group.children() : List.of();
            for (Object child : children) {
                TreeNode<Object> node = nodeFactory.apply(child);
                node.setRenderer(CoverageSuiteChooserDialogDescriptor::render);
                node.setLeaf(child instanceof CoverageSuite);
            }
        }
    }

    private final Project myProject;
    private final CoverageDataManagerImpl myCoverageManager;
    private final SuitesTreeModel myTreeModel = new SuitesTreeModel();
    private @Nullable CheckBoxTree<Object> myTree;
    private @Nullable PlaceholderLayout myTreeLayout;
    private @Nullable ActionToolbar myToolbar;

    public CoverageSuiteChooserDialogDescriptor(Project project, CoverageDataManagerImpl coverageManager) {
        super(ExecutionCoverageLocalize.chooseCoverageSuiteToDisplay());
        myProject = project;
        myCoverageManager = coverageManager;
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(40, 28);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        CheckBoxTree<Object> tree = CheckBoxTree.create(myTreeModel);
        myTree = tree;
        tree.setId(TREE_ID);
        tree.setAllowMultipleSelect(true);
        tree.setCheckPolicy(CheckBoxTreePolicy.INDEPENDENT);
        tree.setCheckableFilter(value -> value instanceof CoverageSuite);
        tree.setSpeedSearchConverter(node -> getName(node.getValue()).get());
        tree.addSelectListener(event -> updateToolbar());

        AddSuiteAction addAction = new AddSuiteAction();
        addAction.registerCustomShortcutSet(CommonShortcuts.getInsert(), tree, uiDisposable);
        DeleteSuiteAction deleteAction = new DeleteSuiteAction();
        deleteAction.registerCustomShortcutSet(CommonShortcuts.getDelete(), tree, uiDisposable);

        ActionToolbar toolbar = ActionToolbarFactory.getInstance().createActionToolbar(
            ActionPlaces.UNKNOWN,
            ActionGroup.newImmutableBuilder().add(addAction).add(deleteAction).build(),
            ActionToolbar.Style.HORIZONTAL
        );
        toolbar.setTargetUIComponent(tree);
        myToolbar = toolbar;

        PlaceholderLayout treeLayout = PlaceholderLayout.create();
        treeLayout.setPlaceholder(Label.create(ExecutionCoverageLocalize.noCoverageSuitesConfigured()));
        treeLayout.setContent(ScrollableLayout.create(tree));
        treeLayout.setPlaceholderVisibility(() -> myTreeModel.myGroups.isEmpty());
        myTreeLayout = treeLayout;

        CoverageSuitesBundle currentBundle = myCoverageManager.getCurrentSuitesBundle();
        if (currentBundle != null) {
            for (CoverageSuite suite : currentBundle.getSuites()) {
                tree.setChecked(suite, true);
            }
        }
        updateTree(Set.of(), null);

        DockLayout layout = DockLayout.create(Space.NONE);
        layout.top(toolbar.getUIComponent());
        layout.center(treeLayout);
        return layout;
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component getPreferredFocusedComponent() {
        return myTree;
    }

    @Override
    protected DialogOkAction createOkAction() {
        return new DialogOkAction(ExecutionCoverageLocalize.coverageDataShowSelectedButton());
    }

    @Override
    public AnAction[] createActions(boolean inverseOrder) {
        AnAction[] actions = {createOkAction(), new NoCoverageAction(), new DialogCancelAction()};
        return inverseOrder ? ArrayUtil.reverseArray(actions) : actions;
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        if (!(action instanceof DialogOkAction)) {
            return true;
        }

        Set<CoverageSuite> suites = getCheckedSuites();
        Set<CoverageEngine> engines = new HashSet<>();
        for (CoverageSuite suite : suites) {
            engines.add(suite.getCoverageEngine());
        }
        if (engines.size() > 1) {
            MessageBoxes.okError(ExecutionCoverageLocalize.cannotShowCoverageReportsFromDifferentEngines())
                .id(DIFFERENT_ENGINES_MESSAGE_ID)
                .title(getTitle())
                .showAsync(window);
            return false;
        }
        myCoverageManager.chooseSuitesBundle(
            suites.isEmpty() ? null : new CoverageSuitesBundle(suites.toArray(CoverageSuite[]::new))
        );
        return true;
    }

    private static LocalizeValue getName(@Nullable Object value) {
        return switch (value) {
            case Group group -> group.name();
            case CoverageSuite suite -> LocalizeValue.of(suite.getPresentableName());
            case null, default -> LocalizeValue.empty();
        };
    }

    private static void render(Object value, TextItemPresentation presentation) {
        presentation.append(getName(value));
        if (value instanceof CoverageSuite suite) {
            presentation.append(
                LocalizeValue.of(" (" + DateFormatUtil.formatPrettyDateTime(suite.getLastCoverageTimeStamp()) + ")"),
                TextAttribute.GRAYED
            );
        }
    }

    /**
     * @return whether the data are in a file of this machine, rather than fetched from elsewhere
     */
    private static boolean isLocal(CoverageSuite suite) {
        return suite.getCoverageDataFileProvider() instanceof DefaultCoverageFileProvider provider
            && DefaultCoverageFileProvider.class.getName().equals(provider.getSourceProvider());
    }

    private static List<Group> createGroups(CoverageSuite[] suites) {
        TreeMap<String, List<CoverageSuite>> byRunner = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (CoverageSuite suite : suites) {
            CoverageFileProvider provider = suite.getCoverageDataFileProvider();
            if (!isLocal(suite) || provider.ensureFileExists()) {
                byRunner.computeIfAbsent(suite.getRunner().getPresentableName(), ignored -> new ArrayList<>()).add(suite);
            }
        }

        List<Group> groups = new ArrayList<>();
        byRunner.forEach((runnerName, runnerSuites) -> {
            runnerSuites.sort(BY_NAME);
            List<Object> local = new ArrayList<>();
            List<Object> remote = new ArrayList<>();
            for (CoverageSuite suite : runnerSuites) {
                (isLocal(suite) ? local : remote).add(suite);
            }

            List<Object> children = local;
            if (!remote.isEmpty()) {
                children = new ArrayList<>();
                if (!local.isEmpty()) {
                    children.add(new Group(ExecutionCoverageLocalize.localSuitesNode(), local));
                }
                children.add(new Group(ExecutionCoverageLocalize.remoteSuitesNode(), remote));
            }
            groups.add(new Group(ExecutionCoverageLocalize.coverageDataRunnerName(runnerName), children));
        });
        return groups;
    }

    /**
     * Shows the suites the manager knows now.
     *
     * @param checkedSuites are checked once the tree is built, the check marks of the old nodes are gone with them
     */
    @RequiredUIAccess
    private void updateTree(Set<CoverageSuite> checkedSuites, @Nullable CoverageSuite toSelect) {
        CheckBoxTree<Object> tree = Objects.requireNonNull(myTree);
        myTreeModel.myGroups = createGroups(myCoverageManager.getSuites());
        Objects.requireNonNull(myTreeLayout).testPlaceholder();

        UIAccess uiAccess = UIAccess.current();
        tree.refreshAll()
            .thenComposeAsync(ignored -> tree.expandAll(), uiAccess)
            .whenCompleteAsync((ignored, error) -> {
                for (CoverageSuite suite : checkedSuites) {
                    tree.setChecked(suite, true);
                }

                TreeNode<Object> rootNode = tree.getRootNode();
                if (toSelect != null && rootNode != null) {
                    rootNode.findChildDeep(toSelect::equals).whenCompleteAsync((node, findError) -> {
                        if (node != null) {
                            tree.select(node);
                        }
                        updateToolbar();
                    }, uiAccess);
                }
                else {
                    updateToolbar();
                }
            }, uiAccess);
    }

    @RequiredUIAccess
    private void updateToolbar() {
        ActionToolbar toolbar = myToolbar;
        if (toolbar != null) {
            toolbar.updateActionsAsync();
        }
    }

    private Set<CoverageSuite> getCheckedSuites() {
        Set<CoverageSuite> suites = new HashSet<>(List.of(myCoverageManager.getSuites()));
        Set<CoverageSuite> checked = new HashSet<>();
        for (Object value : Objects.requireNonNull(myTree).getCheckedValues()) {
            if (value instanceof CoverageSuite suite && suites.contains(suite)) {
                checked.add(suite);
            }
        }
        return checked;
    }

    private List<CoverageSuite> getSelectedLocalSuites() {
        List<CoverageSuite> suites = new ArrayList<>();
        for (TreeNode<Object> node : Objects.requireNonNull(myTree).getSelectedNodes()) {
            if (node.getValue() instanceof CoverageSuite suite && isLocal(suite)) {
                suites.add(suite);
            }
        }
        return suites;
    }

    private static @Nullable CoverageRunner findRunner(VirtualFile file) {
        String extension = file.getExtension();
        return Application.get().getExtensionPoint(CoverageRunner.class)
            .findFirstSafe(runner -> Objects.equals(extension, runner.getDataFileExtension()));
    }

    private class NoCoverageAction extends DumbAwareAction {
        private NoCoverageAction() {
            super(ExecutionCoverageLocalize.coverageDataNoCoverageButton());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            myCoverageManager.chooseSuitesBundle(null);
            e.getRequiredData(Dialog.KEY).doOkAction(getOkValue());
        }
    }

    private class AddSuiteAction extends DumbAwareAction {
        private AddSuiteAction() {
            super(CommonLocalize.buttonAdd(), CommonLocalize.buttonAdd(), PlatformIconGroup.generalAdd());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            FileChooserDescriptor descriptor = new FileChooserDescriptor(true, false, false, false, false, false) {
                @RequiredUIAccess
                @Override
                public boolean isFileSelectable(VirtualFile file) {
                    return findRunner(file) != null;
                }
            };
            FileChooser.chooseFile(descriptor, myProject, null).whenCompleteAsync((file, error) -> {
                CoverageRunner runner = file == null ? null : findRunner(file);
                if (runner == null) {
                    return;
                }
                CoverageSuite suite = myCoverageManager.addExternalCoverageSuite(
                    file.getName(),
                    file.getTimeStamp(),
                    runner,
                    new DefaultCoverageFileProvider(file.getPath())
                );
                Set<CoverageSuite> checked = getCheckedSuites();
                checked.add(suite);
                updateTree(checked, suite);
            }, UIAccess.current());
        }
    }

    private class DeleteSuiteAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private DeleteSuiteAction() {
            super(CommonLocalize.buttonDelete(), CommonLocalize.buttonDelete(), PlatformIconGroup.generalRemove());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            Set<CoverageSuite> checked = getCheckedSuites();
            for (CoverageSuite suite : getSelectedLocalSuites()) {
                checked.remove(suite);
                myCoverageManager.removeCoverageSuite(suite, myTree);
            }
            updateTree(checked, null);
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(!getSelectedLocalSuites().isEmpty());
        }
    }
}
