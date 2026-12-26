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
package consulo.ide.impl.idea.ide.util.scopeChooser;

import consulo.application.ReadAction;
import consulo.application.progress.EmptyProgressIndicator;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.component.ProcessCanceledException;
import consulo.content.scope.ComplementPackageSet;
import consulo.content.scope.InvalidPackageSet;
import consulo.content.scope.NamedScopesHolder;
import consulo.content.scope.PackageSet;
import consulo.content.scope.PackageSetFactory;
import consulo.dataContext.DataContext;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ide.impl.idea.packageDependencies.DependencyUISettings;
import consulo.ide.impl.idea.packageDependencies.ui.FileTreeModelBuilder;
import consulo.ide.impl.idea.packageDependencies.ui.Marker;
import consulo.ide.impl.idea.packageDependencies.ui.PackageDependenciesNode;
import consulo.ide.impl.idea.packageDependencies.ui.PatternDialectProvider;
import consulo.ide.impl.psi.search.scope.packageSet.IntersectionPackageSet;
import consulo.ide.impl.psi.search.scope.packageSet.UnionPackageSet;
import consulo.ide.localize.IdeLocalize;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.ModuleManager;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.Button;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.TextAttribute;
import consulo.ui.TextBoxWithExpandAction;
import consulo.ui.TextItemPresentation;
import consulo.ui.Tree;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.ActionPopupMenu;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.ComboBoxAction;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.ToggleAction;
import consulo.ui.ex.tree.ApplicationTreeExecutorFactory;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.style.ComponentColors;
import consulo.ui.util.FormBuilder;
import consulo.ui.util.LightDarkColorValue;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Edits the pattern of a scope, by hand or by including and excluding the nodes of the project tree, which shows what the pattern covers.
 */
class ScopeEditorPanel {
    private static final Logger LOG = Logger.getInstance(ScopeEditorPanel.class);

    private static final int UPDATE_DELAY = 300;

    private static final String UNION = "||";

    private static final ColorValue WHOLE_INCLUDED =
        new LightDarkColorValue(new RGBColor(10, 119, 0), new RGBColor(0xA5, 0xC2, 0x5C));
    private static final ColorValue PARTIAL_INCLUDED =
        new LightDarkColorValue(new RGBColor(0, 50, 160), new RGBColor(0x58, 0x9D, 0xF6));

    /**
     * A node of the project tree. The nodes are made anew for every change of the pattern, and are the same for the tree when they are at
     * the same place of it - so the tree stays opened as it was.
     */
    private record Item(PackageDependenciesNode node, @Nullable Item parent) {
        @Override
        public boolean equals(@Nullable Object o) {
            return this == o
                || o instanceof Item that
                && node.getClass() == that.node.getClass()
                && node.toString().equals(that.node.toString())
                && Objects.equals(parent, that.parent);
        }

        @Override
        public int hashCode() {
            return node.toString().hashCode();
        }
    }

    private class ItemTreeModel implements TreeModel<Item> {
        @Override
        public void buildChildren(Function<Item, TreeNode<Item>> nodeFactory, @Nullable Item parentValue) {
            PackageDependenciesNode parent = parentValue == null ? myRoot : parentValue.node();
            if (parent == null) {
                return;
            }

            parent.sortChildren();
            for (int i = 0; i < parent.getChildCount(); i++) {
                PackageDependenciesNode child = (PackageDependenciesNode) parent.getChildAt(i);
                TreeNode<Item> node = nodeFactory.apply(new Item(child, parentValue));
                node.setLeaf(child.getChildCount() == 0);
                node.setRenderer(ScopeEditorPanel::render);
            }
        }
    }

    private final Project myProject;
    private NamedScopesHolder myHolder;

    private final TextBoxWithExpandAction myPatternBox;
    private final Label myStatusLabel;
    private final Tree<Item> myTree;
    private final Button myIncludeButton;
    private final Button myIncludeRecursivelyButton;
    private final Button myExcludeButton;
    private final Button myExcludeRecursivelyButton;
    private final HorizontalLayout myLegendLayout;
    private final DockLayout myTreeLayout;

    private @Nullable PackageSet myCurrentScope;
    private LocalizeValue myErrorMessage = LocalizeValue.empty();

    private @RequiredUIAccess Consumer<@Nullable PackageSet> myScopeListener = scope -> {
    };

    private volatile @Nullable PackageDependenciesNode myRoot;

    private boolean myDisposed;
    private int myUpdateStamp;
    private @Nullable Future<?> myUpdateFuture;
    private @Nullable ProgressIndicator myUpdateIndicator;

    @RequiredUIAccess
    ScopeEditorPanel(Project project, NamedScopesHolder holder, Disposable parentDisposable) {
        myProject = project;
        myHolder = holder;

        myPatternBox = TextBoxWithExpandAction.create(
            PlatformIconGroup.actionsShow(),
            IdeLocalize.labelScopePattern().map(text -> text.replace("&", "").replace(":", "")).get(),
            ScopeEditorPanel::splitPattern,
            patterns -> StringUtil.join(patterns, UNION)
        );
        myPatternBox.addValueListener(event -> onPatternChanged());

        myStatusLabel = Label.create(LocalizeValue.empty());

        myTree = Tree.create(
            new ItemTreeModel(),
            project.getApplication().getInstance(ApplicationTreeExecutorFactory.class).forBackgroundThreadWithReadAction(parentDisposable)
        );
        myTree.setAllowMultipleSelect(true);
        myTree.setSpeedSearchConverter(node -> {
            Item item = node.getValue();
            return item == null ? "" : item.node().toString();
        });
        myTree.addSelectListener(event -> updateButtons());
        myTree.addContextMenuListener(this::showContextMenu);
        Disposer.register(parentDisposable, myTree.destroyHook());

        myIncludeButton = Button.create(IdeLocalize.buttonInclude(), event -> includeSelected(false));
        myIncludeRecursivelyButton = Button.create(IdeLocalize.buttonIncludeRecursively(), event -> includeSelected(true));
        myExcludeButton = Button.create(IdeLocalize.buttonExclude(), event -> excludeSelected(false));
        myExcludeRecursivelyButton = Button.create(IdeLocalize.buttonExcludeRecursively(), event -> excludeSelected(true));

        VerticalLayout buttonsLayout = VerticalLayout.create();
        buttonsLayout.add(myIncludeButton);
        buttonsLayout.add(myIncludeRecursivelyButton);
        buttonsLayout.add(myExcludeButton);
        buttonsLayout.add(myExcludeRecursivelyButton);

        DockLayout toolbarLayout = DockLayout.create();
        toolbarLayout.left(createToolbar());
        toolbarLayout.right(myStatusLabel);


        Label recursivelyIncludedLabel = Label.create(IdeLocalize.scopeEditorLegendRecursivelyIncludedLabel());
        recursivelyIncludedLabel.setForegroundColor(WHOLE_INCLUDED);
        Label partlyIncludedLabel = Label.create(IdeLocalize.scopeEditorLegendPartlyIncludedLabel());
        partlyIncludedLabel.setForegroundColor(PARTIAL_INCLUDED);

        myLegendLayout = HorizontalLayout.create(Space.LARGE);
        myLegendLayout.add(recursivelyIncludedLabel);
        myLegendLayout.add(partlyIncludedLabel);

        myTreeLayout = DockLayout.create(Space.MEDIUM);
        myTreeLayout.top(toolbarLayout);
        myTreeLayout.center(ScrollableLayout.create(myTree));
        myTreeLayout.right(buttonsLayout);
        myTreeLayout.bottom(myLegendLayout);

        updateButtons();
        updateLegend();

        Disposer.register(parentDisposable, () -> {
            myDisposed = true;
            cancelUpdate();
            FileTreeModelBuilder.clearCaches(project);
        });
    }

    /**
     * @param form the rows above the pattern, which becomes the last one
     */
    @RequiredUIAccess
    Component createComponent(FormBuilder form) {
        form.addLabeled(IdeLocalize.labelScopePattern(), myPatternBox);

        DockLayout root = DockLayout.create(Space.MEDIUM);
        root.top(form.build());
        root.center(myTreeLayout);
        return root;
    }

    /**
     * Called for every edit of the scope, but not for {@link #setScope(PackageSet)}.
     */
    void setScopeListener(@RequiredUIAccess Consumer<@Nullable PackageSet> scopeListener) {
        myScopeListener = scopeListener;
    }

    @Nullable PackageSet getScope() {
        return myCurrentScope;
    }

    @RequiredUIAccess
    void setScope(@Nullable PackageSet scope) {
        myCurrentScope = scope;
        myErrorMessage = LocalizeValue.empty();
        myPatternBox.setValue(scope == null ? "" : scope.getText(), false);
        updateTree(0);
    }

    /**
     * The holder the names of other scopes in the pattern are looked for in.
     */
    @RequiredUIAccess
    void setHolder(NamedScopesHolder holder) {
        myHolder = holder;
        updateTree(UPDATE_DELAY);
    }

    private static List<String> splitPattern(@Nullable String pattern) {
        return StringUtil.isEmpty(pattern) ? List.of() : StringUtil.split(pattern, UNION);
    }

    @RequiredUIAccess
    private void onPatternChanged() {
        String text = StringUtil.notNullize(myPatternBox.getValue());
        myErrorMessage = LocalizeValue.empty();

        PackageSet scope = new InvalidPackageSet(text);
        if (!StringUtil.isEmpty(text)) {
            try {
                scope = PackageSetFactory.getInstance().compile(text);
            }
            catch (Exception e) {
                LOG.debug(e);
                myErrorMessage = LocalizeValue.of(StringUtil.capitalize(StringUtil.notNullize(e.getMessage())));
                showStatus(myErrorMessage, true);
            }
        }
        scopeChanged(scope);
    }

    @RequiredUIAccess
    private void scopeChanged(@Nullable PackageSet scope) {
        myCurrentScope = scope;
        myScopeListener.accept(scope);
        updateTree(UPDATE_DELAY);
    }

    @RequiredUIAccess
    private void showStatus(LocalizeValue text, boolean error) {
        myStatusLabel.setText(text);
        myStatusLabel.setForegroundColor(error ? ComponentColors.ERROR_FOREGROUND : ComponentColors.TEXT_FOREGROUND);
    }

    // region tree

    private static void render(Item item, TextItemPresentation presentation) {
        PackageDependenciesNode node = item.node();
        presentation.withIcon(node.getIcon());

        LocalizeValue text = LocalizeValue.of(node.toString());
        if (node.hasMarked() && !DependencyUISettings.getInstance().UI_FILTER_LEGALS) {
            presentation.append(text, new TextAttribute(TextAttribute.STYLE_PLAIN, node.hasUnmarked() ? PARTIAL_INCLUDED : WHOLE_INCLUDED));
        }
        else {
            presentation.append(text);
        }

        String comment = node.getComment();
        if (!StringUtil.isEmpty(comment)) {
            presentation.append(LocalizeValue.of(" (" + comment + ")"), TextAttribute.GRAYED);
        }
    }

    private static @Nullable PatternDialectProvider getDialectProvider() {
        return PatternDialectProvider.findById(DependencyUISettings.getInstance().getScopeType());
    }

    private void cancelUpdate() {
        Future<?> future = myUpdateFuture;
        if (future != null) {
            future.cancel(false);
        }
        ProgressIndicator indicator = myUpdateIndicator;
        if (indicator != null) {
            indicator.cancel();
        }
        myUpdateFuture = null;
        myUpdateIndicator = null;
    }

    /**
     * Builds the tree for the current scope in background, dropping the one which is being built.
     */
    @RequiredUIAccess
    private void updateTree(int delay) {
        cancelUpdate();
        if (myDisposed) {
            return;
        }

        UIAccess uiAccess = UIAccess.current();
        int stamp = ++myUpdateStamp;
        PackageSet scope = myCurrentScope;
        NamedScopesHolder holder = myHolder;
        Marker marker = file -> scope != null && scope.contains(file, myProject, holder);
        ProgressIndicator indicator = new EmptyProgressIndicator();
        myUpdateIndicator = indicator;
        myUpdateFuture = AppExecutorUtil.getAppScheduledExecutorService().schedule(
            () -> buildTree(marker, indicator, model -> uiAccess.give(() -> {
                if (!myDisposed && stamp == myUpdateStamp) {
                    treeBuilt(model);
                }
            })),
            delay,
            TimeUnit.MILLISECONDS
        );
    }

    private void buildTree(
        Marker marker,
        ProgressIndicator indicator,
        Consumer<consulo.ide.impl.idea.packageDependencies.ui.TreeModel> consumer
    ) {
        try {
            ProgressManager.getInstance().runProcess(
                () -> ReadAction.run(() -> {
                    PatternDialectProvider provider = getDialectProvider();
                    if (provider != null && !myProject.isDisposed()) {
                        consumer.accept(provider.createTreeModel(myProject, marker));
                    }
                }),
                indicator
            );
        }
        catch (ProcessCanceledException ignored) {
            // a newer scope is on the way, or the page is closed
        }
        catch (Throwable e) {
            LOG.error(e);
        }
    }

    @RequiredUIAccess
    private void treeBuilt(consulo.ide.impl.idea.packageDependencies.ui.TreeModel model) {
        myUpdateFuture = null;
        myUpdateIndicator = null;

        if (myErrorMessage.isEmpty()) {
            showStatus(IdeLocalize.labelScopeContainsFiles(model.getMarkedFileCount(), model.getTotalFileCount()), false);
        }

        myRoot = (PackageDependenciesNode) model.getRoot();
        myTree.refreshAll().whenCompleteAsync((ignored, error) -> {
            if (!myDisposed) {
                updateButtons();
            }
        }, UIAccess.current());
    }

    // endregion

    // region including and excluding

    @RequiredUIAccess
    private List<PackageSet> getSelectedSets(boolean recursively) {
        PatternDialectProvider provider = getDialectProvider();
        if (provider == null) {
            return List.of();
        }

        List<PackageSet> result = new ArrayList<>();
        for (TreeNode<Item> treeNode : myTree.getSelectedNodes()) {
            Item item = treeNode.getValue();
            PackageSet set = item == null ? null : provider.createPackageSet(item.node(), recursively);
            if (set != null) {
                result.add(set);
            }
        }
        return result;
    }

    @RequiredUIAccess
    private void updateButtons() {
        boolean canInclude = !getSelectedSets(false).isEmpty();
        myIncludeButton.setEnabled(canInclude);
        myExcludeButton.setEnabled(canInclude);

        boolean canIncludeRecursively = !getSelectedSets(true).isEmpty();
        myIncludeRecursivelyButton.setEnabled(canIncludeRecursively);
        myExcludeRecursivelyButton.setEnabled(canIncludeRecursively);
    }

    @RequiredUIAccess
    private void includeSelected(boolean recursively) {
        changeScope(getSelectedSets(recursively), ScopeEditorPanel::include);
    }

    @RequiredUIAccess
    private void excludeSelected(boolean recursively) {
        changeScope(getSelectedSets(recursively), ScopeEditorPanel::exclude);
    }

    private interface ScopeChange {
        @Nullable PackageSet apply(@Nullable PackageSet current, PackageSet set);
    }

    @RequiredUIAccess
    private void changeScope(List<PackageSet> sets, ScopeChange change) {
        if (sets.isEmpty()) {
            return;
        }

        PackageSet scope = myCurrentScope;
        for (PackageSet set : sets) {
            scope = change.apply(scope, set);
        }

        myErrorMessage = LocalizeValue.empty();
        myPatternBox.setValue(scope == null ? "" : scope.getText(), false);
        scopeChanged(scope);
    }

    static @Nullable PackageSet include(@Nullable PackageSet current, PackageSet set) {
        if (isEmpty(current)) {
            return set;
        }
        if (current instanceof InvalidPackageSet) {
            return new UnionPackageSet(current, set);
        }

        boolean[] append = {true};
        PackageSet simplified = processComplementaryScope(current, set, true, append);
        if (!append[0]) {
            return simplified;
        }
        return simplified == null ? set : new UnionPackageSet(simplified, set);
    }

    static @Nullable PackageSet exclude(@Nullable PackageSet current, PackageSet set) {
        if (isEmpty(current)) {
            return new ComplementPackageSet(set);
        }
        if (current instanceof InvalidPackageSet) {
            return new IntersectionPackageSet(current, new ComplementPackageSet(set));
        }

        boolean[] append = {true};
        PackageSet simplified = processComplementaryScope(current, set, false, append);
        if (!append[0]) {
            return simplified;
        }
        return simplified == null
            ? new ComplementPackageSet(set)
            : new IntersectionPackageSet(simplified, new ComplementPackageSet(set));
    }

    private static boolean isEmpty(@Nullable PackageSet set) {
        return set == null || set instanceof InvalidPackageSet && StringUtil.isEmpty(set.getText());
    }

    static @Nullable PackageSet processComplementaryScope(
        PackageSet current,
        PackageSet added,
        boolean checkComplementSet,
        boolean[] append
    ) {
        String text = added.getText();
        if (current instanceof ComplementPackageSet complementPackageSet
            && Objects.equals(complementPackageSet.getComplementarySet().getText(), text)) {
            if (checkComplementSet) {
                append[0] = false;
            }
            return null;
        }

        if (Objects.equals(current.getText(), text)) {
            if (!checkComplementSet) {
                append[0] = false;
            }
            return null;
        }

        if (current instanceof UnionPackageSet unionPackageSet) {
            PackageSet left = processComplementaryScope(unionPackageSet.getFirstSet(), added, checkComplementSet, append);
            PackageSet right = processComplementaryScope(unionPackageSet.getSecondSet(), added, checkComplementSet, append);
            if (left == null) {
                return right;
            }
            if (right == null) {
                return left;
            }
            return new UnionPackageSet(left, right);
        }

        if (current instanceof IntersectionPackageSet intersectionPackageSet) {
            PackageSet left = processComplementaryScope(intersectionPackageSet.getFirstSet(), added, checkComplementSet, append);
            PackageSet right = processComplementaryScope(intersectionPackageSet.getSecondSet(), added, checkComplementSet, append);
            if (left == null) {
                return right;
            }
            if (right == null) {
                return left;
            }
            return new IntersectionPackageSet(left, right);
        }

        return current;
    }

    // endregion

    // region actions

    @RequiredUIAccess
    private void updateLegend() {
        boolean visible = !DependencyUISettings.getInstance().UI_FILTER_LEGALS;
        myLegendLayout.setVisible(visible);
    }

    @RequiredUIAccess
    private Component createToolbar() {
        Runnable update = () -> updateTree(0);

        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        group.add(new FlattenPackagesAction(update));
        List<PatternDialectProvider> providers = myProject.getApplication().getExtensionList(PatternDialectProvider.class);
        for (PatternDialectProvider provider : providers) {
            for (AnAction action : provider.createActions(myProject, update)) {
                group.add(action);
            }
        }
        group.add(new ShowFilesAction(update));
        if (ModuleManager.getInstance(myProject).getModules().length > 1) {
            group.add(new ShowModulesAction(update));
            group.add(new ShowModuleGroupsAction(update));
        }
        group.add(new ShowIncludedOnlyAction());
        if (providers.size() > 1) {
            group.add(new ChooseScopeTypeAction());
        }

        ActionToolbar toolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(ActionPlaces.UNKNOWN, group.build(), ActionToolbar.Style.HORIZONTAL);
        toolbar.setTargetUIComponent(myTree);
        return toolbar.getUIComponent();
    }

    @RequiredUIAccess
    private void showContextMenu(ContextMenuEvent event) {
        ActionGroup group = ActionGroup.newImmutableBuilder()
            .add(new ChangeScopeAction(IdeLocalize.buttonInclude(), myIncludeButton, () -> includeSelected(false)))
            .add(new ChangeScopeAction(IdeLocalize.buttonIncludeRecursively(), myIncludeRecursivelyButton, () -> includeSelected(true)))
            .add(new ChangeScopeAction(IdeLocalize.buttonExclude(), myExcludeButton, () -> excludeSelected(false)))
            .add(new ChangeScopeAction(IdeLocalize.buttonExcludeRecursively(), myExcludeRecursivelyButton, () -> excludeSelected(true)))
            .build();

        ActionPopupMenu menu = ActionManager.getInstance().createActionPopupMenu(ActionPlaces.UNKNOWN, group);
        menu.setTargetComponent(myTree);
        menu.show(event.getComponent(), event.getInputDetails().getX(), event.getInputDetails().getY());
    }

    /**
     * Does the same as a button of the panel, and is enabled with it.
     */
    private static class ChangeScopeAction extends DumbAwareAction {
        private final @RequiredUIAccess Runnable myAction;

        private ChangeScopeAction(LocalizeValue text, Button button, @RequiredUIAccess Runnable action) {
            super(text);
            myAction = action;
            getTemplatePresentation().setEnabled(button.isEnabled());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            myAction.run();
        }
    }

    private class ShowIncludedOnlyAction extends ToggleAction {
        private ShowIncludedOnlyAction() {
            super(
                IdeLocalize.actionShowIncludedOnly(),
                IdeLocalize.actionDescriptionShowIncludedOnly(),
                PlatformIconGroup.generalFilter()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent e) {
            return DependencyUISettings.getInstance().UI_FILTER_LEGALS;
        }

        @RequiredUIAccess
        @Override
        public void setSelected(AnActionEvent e, boolean state) {
            DependencyUISettings.getInstance().UI_FILTER_LEGALS = state;
            updateLegend();
            updateTree(0);
        }
    }

    private class ChooseScopeTypeAction extends ComboBoxAction {
        @Override
        protected ActionGroup createPopupActionGroup(DataContext context) {
            ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
            myProject.getApplication().getExtensionPoint(PatternDialectProvider.class).forEach(provider -> group.add(
                new DumbAwareAction(LocalizeValue.of(provider.getDisplayName()), LocalizeValue.empty(), provider.getIcon()) {
                    @RequiredUIAccess
                    @Override
                    public void actionPerformed(AnActionEvent e) {
                        DependencyUISettings.getInstance().setScopeType(provider.getId());
                        updateTree(0);
                    }
                }
            ));
            return group.build();
        }

        @Override
        public void update(AnActionEvent e) {
            super.update(e);
            PatternDialectProvider provider = getDialectProvider();
            if (provider != null) {
                e.getPresentation().setText(LocalizeValue.of(provider.getDisplayName()));
                e.getPresentation().setIcon(provider.getIcon());
            }
        }
    }

    // endregion
}
