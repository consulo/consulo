// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.inlay.setting;

import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.editor.inlay.setting.InlayExcludeList;
import consulo.language.editor.inlay.setting.InlayProviderSettingsModel;
import consulo.language.editor.inlay.setting.InlaySettingsOption;
import consulo.language.editor.localize.LanguageEditorLocalize;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBoxTree;
import consulo.ui.CheckBoxTreePolicy;
import consulo.ui.Component;
import consulo.ui.HtmlLabel;
import consulo.ui.Hyperlink;
import consulo.ui.Space;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The providers of hints with a check box for each, and what the selected one offers next to them.
 */
final class InlaySettingsPanel {
    private static final int TREE_PROPORTION = 40;

    // hints of a provider can all be off while it is on
    private static final CheckBoxTreePolicy CHECK_POLICY = new CheckBoxTreePolicy(true, true, true, false);

    private static final class Model implements TreeModel<InlaySettingsItem> {
        private final List<InlaySettingsItem> myItems;

        private Model(List<InlaySettingsItem> items) {
            myItems = items;
        }

        @Override
        public void buildChildren(
            Function<InlaySettingsItem, TreeNode<InlaySettingsItem>> nodeFactory,
            @Nullable InlaySettingsItem parent
        ) {
            for (InlaySettingsItem item : parent == null ? myItems : parent.getChildren()) {
                TreeNode<InlaySettingsItem> node = nodeFactory.apply(item);
                node.setLeaf(item.getChildren().isEmpty());
                node.setRenderer((value, presentation) -> presentation.append(value.getName()));
            }
        }

        /**
         * A check box reaches only the rows the tree knows.
         */
        @Override
        public boolean isNeedBuildChildrenBeforeOpen(TreeNode<InlaySettingsItem> node) {
            return true;
        }
    }

    private final Project myProject;
    private final EditorBoxBuilderFactory myEditorBoxBuilderFactory;
    private final DialogService myDialogService;
    private final Disposable myUIDisposable;

    private final List<InlaySettingsItem> myItems;
    private final CheckBoxTree<InlaySettingsItem> myTree;
    private final DockLayout myDetails = DockLayout.create(Space.LARGE);
    private final TwoComponentSplitLayout myLayout;

    private @Nullable InlaySettingsItem myShownItem;
    private @Nullable InlayHintsPreview myPreview;
    private @Nullable Disposable myDetailsDisposable;
    private boolean myUpdatingChecks;
    private CheckBoxTreePolicy myCheckPolicy = CheckBoxTreePolicy.INDEPENDENT;

    @RequiredUIAccess
    InlaySettingsPanel(
        Application application,
        Project project,
        EditorBoxBuilderFactory editorBoxBuilderFactory,
        DialogService dialogService,
        Disposable uiDisposable
    ) {
        myProject = project;
        myEditorBoxBuilderFactory = editorBoxBuilderFactory;
        myDialogService = dialogService;
        myUIDisposable = uiDisposable;
        myItems = InlaySettingsItem.create(application, project);

        myTree = CheckBoxTree.create(new Model(myItems));
        myTree.setSpeedSearchInClosedNodes(true);
        myTree.setSpeedSearchConverter(node -> node.getValue() instanceof InlaySettingsItem item ? item.getName().get() : "");
        myTree.addSelectListener(event -> showSelected());
        myTree.addCheckListener(event -> {
            if (!myUpdatingChecks) {
                checkChanged(event.getValue());
            }
        });
        Disposer.register(uiDisposable, myTree.destroyHook());

        myDetails.paddingBuilder().leftSet(Space.LARGE).topSet(Space.SMALL).apply();

        myLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        myLayout.setFirstComponent(ScrollableLayout.create(myTree));
        myLayout.setSecondComponent(myDetails);
        myLayout.setProportion(TREE_PROPORTION);

        reset();
        myTree.expandAll(1);
        enableCheckPolicy();
    }

    /**
     * A row which is built while the policy is on is checked together with the one above it, whatever its value is.
     */
    @RequiredUIAccess
    private void enableCheckPolicy() {
        TreeNode<InlaySettingsItem> root = myTree.getRootNode();
        if (root != null) {
            // finds nothing, but builds all the rows
            root.findChildDeep(item -> false).whenCompleteAsync((node, error) -> {
                myCheckPolicy = CHECK_POLICY;
                myTree.setCheckPolicy(CHECK_POLICY);
            }, UIAccess.current());
        }
    }

    Component getComponent() {
        return myLayout;
    }

    Component getPreferredFocusedComponent() {
        return myTree;
    }

    /**
     * All the changes of a click are in the tree already when the first of them is told.
     */
    @RequiredUIAccess
    private void checkChanged(InlaySettingsItem item) {
        InlayProviderSettingsModel model = item.getModel();
        if (model != null) {
            boolean enabled = false;
            for (InlaySettingsItem owner = item; owner != null; owner = owner.getParent()) {
                if (owner.getModel() == model && owner.getOption() == null) {
                    enabled = myTree.isChecked(owner);
                    if (enabled) {
                        // the options of a provider which is off keep their values for the time it is on again
                        readOptions(owner);
                    }
                }
            }
            model.setEnabled(enabled);
        }

        uncheckEmptyParents(item);
        updatePreview();
    }

    private void readOptions(InlaySettingsItem provider) {
        for (InlaySettingsItem child : provider.getChildren()) {
            InlaySettingsOption option = child.getOption();
            if (option != null) {
                option.setValue(myTree.isChecked(child));
            }
        }
    }

    /**
     * A row which only holds others together is on as long as one of them is.
     */
    @RequiredUIAccess
    private void uncheckEmptyParents(InlaySettingsItem item) {
        InlaySettingsItem parent = item.getParent();
        while (parent != null
            && parent.getModel() == null
            && myTree.isChecked(parent)
            && parent.getChildren().stream().noneMatch(myTree::isChecked)) {
            myTree.setChecked(parent, false);
            parent = parent.getParent();
        }
    }

    @RequiredUIAccess
    private void showSelected() {
        TreeNode<InlaySettingsItem> node = myTree.getSelectedNode();
        InlaySettingsItem item = node == null ? null : node.getValue();
        if (item == myShownItem) {
            return;
        }

        clearDetails();
        myShownItem = item;
        if (item == null) {
            return;
        }

        Disposable disposable = Disposable.newDisposable("InlaySettingsPanel");
        Disposer.register(myUIDisposable, disposable);
        myDetailsDisposable = disposable;

        VerticalLayout header = VerticalLayout.create(Space.LARGE);
        if (item.getDescription().isNotEmpty()) {
            header.add(HtmlLabel.create(item.getDescription()));
        }

        InlayProviderSettingsModel model = item.getModel();
        if (model != null && item.getOption() == null) {
            Component component = model.createComponent(disposable);
            if (component != null) {
                header.add(component);
            }
            InlayExcludeList excludeList = model.getExcludeList();
            if (excludeList != null) {
                header.add(Hyperlink.create(
                    LanguageEditorLocalize.settingsInlayJavaExcludeList(),
                    event -> showExcludeList(excludeList)
                ));
            }
        }
        myDetails.top(header);

        if (model != null) {
            model.setChangeListener(this::updatePreview);
        }
        showPreview(item, disposable);
    }

    /**
     * Shows the first preview there is for the item: its own one, or for a language and a provider without one that of
     * the rows below it.
     *
     * @return false when there is none
     */
    @RequiredUIAccess
    private boolean showPreview(InlaySettingsItem item, Disposable disposable) {
        InlayProviderSettingsModel model = item.getModel();
        String text = model == null ? null : model.getPreviewText(item.getOption());
        if (text != null) {
            myPreview = new InlayHintsPreview(myProject, myEditorBoxBuilderFactory, model, item.getOption(), text, disposable);
            myDetails.center(myPreview.getComponent());
            return true;
        }

        if (item.getParent() != null) {
            for (InlaySettingsItem child : item.getChildren()) {
                if (showPreview(child, disposable)) {
                    return true;
                }
            }
        }
        return false;
    }

    @RequiredUIAccess
    private void clearDetails() {
        InlaySettingsItem shown = myShownItem;
        InlayProviderSettingsModel model = shown == null ? null : shown.getModel();
        if (model != null) {
            model.setChangeListener(() -> {
            });
        }
        myShownItem = null;
        myPreview = null;
        myDetails.removeAll();

        Disposable disposable = myDetailsDisposable;
        if (disposable != null) {
            myDetailsDisposable = null;
            Disposer.dispose(disposable);
        }
    }

    @RequiredUIAccess
    private void updatePreview() {
        InlayHintsPreview preview = myPreview;
        if (preview != null) {
            preview.update();
        }
    }

    @RequiredUIAccess
    private void showExcludeList(InlayExcludeList excludeList) {
        InlayExcludeListDescriptor descriptor = new InlayExcludeListDescriptor(excludeList, myEditorBoxBuilderFactory);
        myDialogService.build(myLayout, descriptor).showAsync().whenComplete((value, error) -> {
            if (error == null) {
                excludeList.setPatterns(descriptor.getPatterns());
            }
        });
    }

    private void forEachModel(Consumer<InlayProviderSettingsModel> consumer) {
        for (InlaySettingsItem root : myItems) {
            root.accept(item -> {
                InlayProviderSettingsModel model = item.getModel();
                if (model != null && item.getOption() == null) {
                    consumer.accept(model);
                }
            });
        }
    }

    boolean isModified() {
        boolean[] modified = {false};
        forEachModel(model -> modified[0] |= model.isModified());
        return modified[0];
    }

    void apply() {
        forEachModel(model -> {
            if (model.isModified()) {
                model.apply();
            }
        });
    }

    @RequiredUIAccess
    void reset() {
        forEachModel(InlayProviderSettingsModel::reset);

        myUpdatingChecks = true;
        try {
            myTree.setCheckPolicy(CheckBoxTreePolicy.INDEPENDENT);
            for (InlaySettingsItem root : myItems) {
                root.accept(item -> myTree.setChecked(item, item.isShown()));
            }
            myTree.setCheckPolicy(myCheckPolicy);
        }
        finally {
            myUpdatingChecks = false;
        }

        // the controls of the shown provider are made from the values
        if (myShownItem != null) {
            clearDetails();
            showSelected();
        }
    }

    @Nullable Runnable enableSearch(String option) {
        String text = option.trim();
        InlaySettingsItem found = text.isEmpty() ? null : find(text);
        return found == null ? null : () -> select(found);
    }

    private @Nullable InlaySettingsItem find(String text) {
        InlaySettingsItem[] found = {null};
        for (InlaySettingsItem root : myItems) {
            root.accept(item -> {
                LocalizeValue name = item.getName();
                if (found[0] == null && StringUtil.containsIgnoreCase(name.get(), text)) {
                    found[0] = item;
                }
            });
        }
        return found[0];
    }

    @RequiredUIAccess
    private void select(InlaySettingsItem item) {
        TreeNode<InlaySettingsItem> root = myTree.getRootNode();
        if (root == null) {
            return;
        }
        root.findChildDeep(value -> value == item).whenCompleteAsync((node, error) -> {
            if (node != null) {
                myTree.select(node);
            }
        }, UIAccess.current());
    }
}
