/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.language.editor.impl.internal.template.setting;

import consulo.application.Application;
import consulo.configurable.ConfigurationException;
import consulo.dataContext.DataManager;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.editor.impl.internal.template.TemplateImpl;
import consulo.language.editor.impl.internal.template.TemplateSettingsImpl;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.template.TemplateOptionalProcessor;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.CheckBoxTree;
import consulo.ui.CheckBoxTreePolicy;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.DragAndDropTransferHandler;
import consulo.ui.InputBoxBuilder;
import consulo.ui.InputProblem;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.Tree;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.clipboard.DataTransfer;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.ActionPopupMenu;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.action.ShortcutSet;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.style.ComponentColors;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The groups with their templates, and the selected template next to them.
 */
final class LiveTemplatesPanel {
    private static final int TREE_PROPORTION = 35;

    // a group with a disabled template is not checked, and stays so until all its templates are checked with it
    private static final CheckBoxTreePolicy CHECK_POLICY = new CheckBoxTreePolicy(true, true, false, true);

    private final class Model implements TreeModel<Object> {
        @Override
        public void buildChildren(Function<Object, TreeNode<Object>> nodeFactory, @Nullable Object parent) {
            if (parent == null) {
                for (LiveTemplateGroupDraft group : myDrafts.getGroups()) {
                    nodeFactory.apply(group).setRenderer(LiveTemplatesPanel::render);
                }
            }
            else if (parent instanceof LiveTemplateGroupDraft group) {
                for (LiveTemplateDraft draft : group.getTemplates()) {
                    TreeNode<Object> node = nodeFactory.apply(draft);
                    node.setLeaf(true);
                    node.setRenderer(LiveTemplatesPanel::render);
                }
            }
        }

        /**
         * A check box of a group reaches only the templates the tree knows.
         */
        @Override
        public boolean isNeedBuildChildrenBeforeOpen(TreeNode<Object> node) {
            return true;
        }

        @Override
        public boolean onDoubleClick(Tree<Object> tree, TreeNode<Object> node) {
            if (node.getValue() instanceof LiveTemplateGroupDraft group) {
                renameGroup(group);
                return false;
            }
            return true;
        }
    }

    /**
     * Templates are moved to another group by dropping them on it, or on one of its templates.
     */
    private final class DropHandler implements DragAndDropTransferHandler<TreeNode<Object>> {
        @Override
        public @Nullable DataTransfer createTransfer(Component component) {
            return null;
        }

        @Override
        public @Nullable DataTransfer createDragTransfer(Component component, List<TreeNode<Object>> items, boolean move) {
            List<LiveTemplateDraft> drafts = getDrafts(items);
            return move && !drafts.isEmpty() ? DataTransfer.of(drafts.getFirst().getTemplate().getKey()) : null;
        }

        @RequiredUIAccess
        @Override
        public boolean drop(Component component, DropContext<TreeNode<Object>> context) {
            List<LiveTemplateDraft> drafts = getDrafts(context.getItems());
            Object target = context.getTarget().getValue();
            LiveTemplateGroupDraft group = target instanceof LiveTemplateDraft draft
                ? myDrafts.findGroup(draft)
                : target instanceof LiveTemplateGroupDraft targetGroup ? targetGroup : null;
            if (group == null || drafts.isEmpty() || group.getTemplates().containsAll(drafts)) {
                return false;
            }

            if (!context.isCheckOnly()) {
                moveTemplates(drafts, group.getName());
            }
            return true;
        }

        private List<LiveTemplateDraft> getDrafts(List<TreeNode<Object>> items) {
            List<LiveTemplateDraft> drafts = new ArrayList<>();
            for (TreeNode<Object> item : items) {
                if (!(item.getValue() instanceof LiveTemplateDraft draft)) {
                    return List.of();
                }
                drafts.add(draft);
            }
            return drafts;
        }
    }

    private final class PageAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private final BooleanSupplier myEnabled;
        private final Runnable myRunnable;

        private PageAction(LocalizeValue text, @Nullable Image icon, BooleanSupplier enabled, @RequiredUIAccess Runnable runnable) {
            super(text, LocalizeValue.empty(), icon);
            myEnabled = enabled;
            myRunnable = runnable;
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(myEnabled.getAsBoolean());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            syncSelection();
            // a shortcut works without an update of the action
            if (myEnabled.getAsBoolean()) {
                myRunnable.run();
            }
        }
    }

    private final EditorBoxBuilderFactory myEditorBoxBuilderFactory;
    private final DialogService myDialogService;
    private final TemplateSettingsImpl mySettings;
    private final List<TemplateOptionalProcessor> myProcessors;
    private final Disposable myUIDisposable;

    private final ComboBox<ExpandKey> myDefaultKeyBox = ComboBox.create(ExpandKey.FOR_ALL_TEMPLATES);
    private final CheckBoxTree<Object> myTree;
    private final ActionToolbar myToolbar;
    private final DockLayout myEditorHolder = DockLayout.create(Space.NONE);
    private @Nullable Component myHeldComponent;
    private final DockLayout myNoSelectionLayout = DockLayout.create(Space.NONE);
    private final DockLayout myLayout = DockLayout.create(Space.MEDIUM);

    private LiveTemplateDrafts myDrafts;
    private volatile List<Object> mySelected = List.of();
    private volatile boolean myDefaultsDeleted;
    private @Nullable LiveTemplateEditorPanel myEditorPanel;
    private boolean myUpdatingChecks;
    private int myUpdateCount;
    /**
     * The tree is updated in the background, the page can be closed before it is done.
     */
    private boolean myDisposed;

    @RequiredUIAccess
    LiveTemplatesPanel(
        Application application,
        TemplateSettingsImpl settings,
        EditorBoxBuilderFactory editorBoxBuilderFactory,
        DialogService dialogService,
        Disposable uiDisposable
    ) {
        mySettings = settings;
        myEditorBoxBuilderFactory = editorBoxBuilderFactory;
        myDialogService = dialogService;
        myUIDisposable = uiDisposable;
        Disposer.register(uiDisposable, () -> myDisposed = true);
        myProcessors = application.getExtensionPoint(TemplateOptionalProcessor.class).getExtensionList();
        myDrafts = new LiveTemplateDrafts(settings);

        myDefaultKeyBox.setTextRenderer(key -> key == null ? LocalizeValue.empty() : key.getTitle(ExpandKey.TAB));
        myDefaultKeyBox.setValue(ExpandKey.of(settings.getDefaultShortcutChar()), false);
        myDefaultKeyBox.addValueListener(event -> {
            LiveTemplateEditorPanel editorPanel = myEditorPanel;
            if (editorPanel != null) {
                editorPanel.updateDefaultKey();
            }
        });

        myTree = CheckBoxTree.create(new Model());
        myTree.setAllowMultipleSelect(true);
        myTree.setSpeedSearchInClosedNodes(true);
        myTree.setSpeedSearchConverter(node -> getSearchText(node.getValue()));
        myTree.addSelectListener(event -> selectionChanged());
        myTree.addCheckListener(event -> {
            if (!myUpdatingChecks && event.getValue() instanceof LiveTemplateDraft draft) {
                draft.getTemplate().setDeactivated(!event.isChecked());
                draft.touch();
            }
        });
        myTree.addContextMenuListener(this::showContextMenu);
        myTree.setTransferHandler(new DropHandler());
        Disposer.register(uiDisposable, myTree.destroyHook());

        ActionGroup actions = ActionGroup.newImmutableBuilder()
            .add(createAction(
                CommonLocalize.buttonAdd(),
                PlatformIconGroup.generalAdd(),
                CommonShortcuts.getInsert(),
                uiDisposable,
                () -> true,
                this::addNewTemplate
            ))
            .add(createAction(
                CommonLocalize.buttonRemove(),
                PlatformIconGroup.generalRemove(),
                RemoveAction.SHORTCUTS,
                uiDisposable,
                () -> !mySelected.isEmpty(),
                this::removeSelected
            ))
            .add(createAction(
                CodeInsightLocalize.actionAnactionbuttonTemplateListTextDuplicate(),
                PlatformIconGroup.actionsCopy(),
                null,
                uiDisposable,
                () -> getSingleSelected() instanceof LiveTemplateDraft,
                this::copySelected
            ))
            .add(createAction(
                CodeInsightLocalize.actionTemplatesRestoreDeletedDefaults(),
                PlatformIconGroup.actionsRollback(),
                null,
                uiDisposable,
                () -> myDefaultsDeleted,
                this::restoreDeleted
            ))
            .build();
        createAction(
            LocalizeValue.empty(),
            null,
            CommonShortcuts.ENTER,
            uiDisposable,
            () -> getSingleSelected() instanceof LiveTemplateDraft,
            this::focusEditor
        );
        createAction(
            CodeInsightLocalize.actionTextRename(),
            null,
            ActionManager.getInstance().getAction(IdeActions.ACTION_RENAME).getShortcutSet(),
            uiDisposable,
            () -> getSingleSelected() instanceof LiveTemplateGroupDraft,
            this::renameSelectedGroup
        );

        myToolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(ActionPlaces.UNKNOWN, actions, ActionToolbar.Style.HORIZONTAL);
        myToolbar.setTargetUIComponent(myTree);

        DockLayout templates = DockLayout.create(Space.NONE);
        templates.top(myToolbar.getUIComponent());
        templates.center(ScrollableLayout.create(myTree));

        Label noSelectionLabel = Label.create(CodeInsightLocalize.templatesNoSelection());
        noSelectionLabel.setForegroundColor(ComponentColors.DISABLED_TEXT);
        myNoSelectionLayout.top(noSelectionLabel);

        myEditorHolder.paddingBuilder().leftSet(Space.LARGE).topSet(Space.SMALL).apply();
        showInHolder(myNoSelectionLayout);

        TwoComponentSplitLayout splitLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        splitLayout.setFirstComponent(templates);
        splitLayout.setSecondComponent(myEditorHolder);
        splitLayout.setProportion(TREE_PROPORTION);

        Label defaultKeyLabel = Label.create(CodeInsightLocalize.templatesDialogShortcutChooserLabel());
        defaultKeyLabel.setTarget(myDefaultKeyBox);
        HorizontalLayout defaultKeyRow = HorizontalLayout.create(Space.MEDIUM);
        defaultKeyRow.add(defaultKeyLabel);
        defaultKeyRow.add(myDefaultKeyBox);

        myLayout.top(defaultKeyRow);
        myLayout.center(splitLayout);
    }

    Component getComponent() {
        return myLayout;
    }

    private AnAction createAction(
        LocalizeValue text,
        @Nullable Image icon,
        @Nullable ShortcutSet shortcutSet,
        Disposable uiDisposable,
        BooleanSupplier enabled,
        @RequiredUIAccess Runnable runnable
    ) {
        AnAction action = new PageAction(text, icon, enabled, runnable);
        if (shortcutSet != null) {
            action.registerCustomShortcutSet(shortcutSet, myTree, uiDisposable);
        }
        return action;
    }

    private static String getSearchText(@Nullable Object value) {
        return switch (value) {
            case LiveTemplateGroupDraft group -> group.getName();
            case LiveTemplateDraft draft -> {
                TemplateImpl template = draft.getTemplate();
                yield template.getKey() + " " + StringUtil.notNullize(template.getDescription()) + " " + template.getTemplateText();
            }
            case null, default -> "";
        };
    }

    private static void render(Object value, TextItemPresentation presentation) {
        if (value instanceof LiveTemplateGroupDraft group) {
            presentation.append(group.getName(), TextAttribute.REGULAR_BOLD);
        }
        else if (value instanceof LiveTemplateDraft draft) {
            TemplateImpl template = draft.getTemplate();
            presentation.append(template.getKey());
            if (!StringUtil.isEmpty(template.getDescription())) {
                presentation.append(" (" + template.getDescription() + ")", TextAttribute.GRAYED);
            }
        }
    }

    private @Nullable Object getSingleSelected() {
        List<Object> selected = mySelected;
        return selected.size() == 1 ? selected.getFirst() : null;
    }

    /**
     * @return empty when a group is selected too
     */
    private List<LiveTemplateDraft> getSelectedTemplates() {
        List<LiveTemplateDraft> drafts = new ArrayList<>();
        for (Object value : mySelected) {
            if (!(value instanceof LiveTemplateDraft draft)) {
                return List.of();
            }
            drafts.add(draft);
        }
        return drafts;
    }

    @RequiredUIAccess
    private void selectionChanged() {
        mySelected = readSelection();

        showSelected();
        myToolbar.updateActionsAsync();
    }

    @RequiredUIAccess
    private void showSelected() {
        LiveTemplateDraft draft = getSingleSelected() instanceof LiveTemplateDraft selected ? selected : null;
        if (draft == null) {
            mySettings.setLastSelectedTemplate(null, null);
        }
        else {
            TemplateImpl template = draft.getTemplate();
            mySettings.setLastSelectedTemplate(template.getGroupName(), template.getKey());
        }

        LiveTemplateEditorPanel editorPanel = myEditorPanel;
        if (draft == null) {
            showInHolder(myNoSelectionLayout);
            if (editorPanel != null) {
                editorPanel.show(null);
            }
            return;
        }
        if (editorPanel == null) {
            // the project is known only once the page is shown
            Project project = DataManager.getInstance().getDataContext(myLayout).getData(Project.KEY);
            editorPanel = new LiveTemplateEditorPanel(
                project,
                myEditorBoxBuilderFactory,
                myDialogService,
                myProcessors,
                myDefaultKeyBox::getValueOrError,
                this::draftChanged
            );
            Disposer.register(myUIDisposable, editorPanel);
            myEditorPanel = editorPanel;
        }
        showInHolder(editorPanel.getComponent());
        if (editorPanel.getDraft() != draft) {
            editorPanel.show(draft);
        }
    }

    /**
     * The tree may still have nodes of removed values while it is updated.
     */
    @RequiredUIAccess
    private List<Object> readSelection() {
        List<Object> selected = new ArrayList<>();
        for (TreeNode<Object> node : myTree.getSelectedNodes()) {
            Object value = node.getValue();
            if (myDrafts.contains(value)) {
                selected.add(value);
            }
        }
        return List.copyOf(selected);
    }

    /**
     * The tree does not tell when nothing is selected any more.
     */
    @RequiredUIAccess
    private void syncSelection() {
        if (!mySelected.equals(readSelection())) {
            selectionChanged();
        }
    }

    /**
     * A component which is added again loses the focus.
     */
    @RequiredUIAccess
    private void showInHolder(Component component) {
        if (myHeldComponent != component) {
            myHeldComponent = component;
            myEditorHolder.center(component);
        }
    }

    @RequiredUIAccess
    private void draftChanged() {
        myDefaultsDeleted = !myDrafts.getDeletedDefaults().isEmpty();
        TreeNode<Object> node = myTree.getSelectedNode();
        if (node != null) {
            myTree.refreshItem(node);
        }
        LiveTemplateDraft draft = myEditorPanel == null ? null : myEditorPanel.getDraft();
        if (draft != null) {
            mySettings.setLastSelectedTemplate(draft.getTemplate().getGroupName(), draft.getTemplate().getKey());
        }
    }

    /**
     * Shows the groups as they are now.
     *
     * @param focusEditor whether the user goes on with the abbreviation of the selected template
     */
    @RequiredUIAccess
    private void updateTree(@Nullable Object toSelect, boolean focusEditor) {
        UIAccess uiAccess = UIAccess.current();
        int updateCount = ++myUpdateCount;
        myDefaultsDeleted = !myDrafts.getDeletedDefaults().isEmpty();
        myUpdatingChecks = true;
        myTree.refreshAll().whenCompleteAsync((ignored, error) -> {
            if (myDisposed || updateCount != myUpdateCount) {
                return;
            }
            updateChecks();
            myUpdatingChecks = false;

            TreeNode<Object> root = myTree.getRootNode();
            if (toSelect == null || root == null) {
                selectionChanged();
                return;
            }

            LiveTemplateGroupDraft group = toSelect instanceof LiveTemplateDraft draft ? myDrafts.findGroup(draft) : null;
            if (group == null) {
                select(root, toSelect, updateCount, focusEditor, uiAccess);
                return;
            }
            root.findChild(value -> value == group).thenAcceptAsync(node -> {
                if (node != null && !myDisposed) {
                    myTree.expand(node).thenRunAsync(() -> select(node, toSelect, updateCount, focusEditor, uiAccess), uiAccess);
                }
            }, uiAccess);
        }, uiAccess);
    }

    @RequiredUIAccess
    private void select(TreeNode<Object> parent, Object toSelect, int updateCount, boolean focusEditor, UIAccess uiAccess) {
        parent.findChild(value -> value == toSelect).thenAcceptAsync(node -> {
            if (myDisposed || node == null || updateCount != myUpdateCount) {
                return;
            }
            myTree.select(node);
            mySelected = List.of(toSelect);
            showSelected();
            myToolbar.updateActionsAsync();
            if (focusEditor) {
                // a dialog which was just opened looks for its own first component
                uiAccess.give(this::focusEditor);
            }
        }, uiAccess);
    }

    @RequiredUIAccess
    private void updateChecks() {
        myTree.setCheckPolicy(CheckBoxTreePolicy.INDEPENDENT);
        for (LiveTemplateGroupDraft group : myDrafts.getGroups()) {
            boolean allEnabled = true;
            for (LiveTemplateDraft draft : group.getTemplates()) {
                boolean enabled = !draft.getTemplate().isDeactivated();
                myTree.setChecked(draft, enabled);
                allEnabled &= enabled;
            }
            myTree.setChecked(group, allEnabled);
        }
        myTree.setCheckPolicy(CHECK_POLICY);
    }

    @RequiredUIAccess
    private void focusEditor() {
        if (myDisposed) {
            return;
        }
        LiveTemplateEditorPanel editorPanel = myEditorPanel;
        if (editorPanel != null) {
            editorPanel.focusKey();
        }
    }

    @RequiredUIAccess
    void addTemplate(TemplateImpl template) {
        LiveTemplateDraft draft = LiveTemplateDraft.create(template);
        myDrafts.add(draft, template.getGroupName());
        updateTree(draft, true);
    }

    @RequiredUIAccess
    private void addNewTemplate() {
        String groupName = switch (getSingleSelected()) {
            case LiveTemplateDraft draft -> draft.getTemplate().getGroupName();
            case LiveTemplateGroupDraft group -> group.getName();
            case null, default -> TemplateSettingsImpl.USER_GROUP_NAME;
        };
        addTemplate(new TemplateImpl(CodeInsightLocalize.livetemplateAbbreviationPlaceholder().get(), "", groupName));
    }

    @RequiredUIAccess
    private void copySelected() {
        if (getSingleSelected() instanceof LiveTemplateDraft draft) {
            TemplateImpl copy = draft.getTemplate().copy();
            copy.setKey(CodeInsightLocalize.livetemplateAbbreviationPlaceholder().get());
            // the id belongs to the shipped template
            copy.setId(null);
            addTemplate(copy);
        }
    }

    @RequiredUIAccess
    private void removeSelected() {
        List<Object> selected = mySelected;
        if (selected.isEmpty()) {
            return;
        }

        Object next = findNeighbour(selected);
        for (Object value : selected) {
            if (value instanceof LiveTemplateGroupDraft group) {
                List.copyOf(group.getTemplates()).forEach(myDrafts::remove);
            }
            else if (value instanceof LiveTemplateDraft draft) {
                myDrafts.remove(draft);
            }
        }
        // the next Delete must not reach anything before the neighbour is selected
        mySelected = List.of();
        updateTree(next, false);
        myTree.focus();
    }

    /**
     * @return what is selected instead of the removed values
     */
    private @Nullable Object findNeighbour(List<Object> removed) {
        LiveTemplateGroupDraft group = removed.getFirst() instanceof LiveTemplateDraft draft ? myDrafts.findGroup(draft) : null;
        if (group != null && !removed.contains(group)) {
            // no other group instead of the last template, it would be removed as a whole next
            return findNeighbour(group.getTemplates(), removed);
        }
        return findNeighbour(myDrafts.getGroups(), removed);
    }

    private static @Nullable Object findNeighbour(List<?> values, List<Object> removed) {
        Object before = null;
        boolean passed = false;
        for (Object value : values) {
            if (removed.contains(value)) {
                passed = true;
            }
            else if (passed) {
                return value;
            }
            else {
                before = value;
            }
        }
        return before;
    }

    @RequiredUIAccess
    private void restoreDeleted() {
        LiveTemplateDraft first = null;
        for (TemplateImpl template : myDrafts.getDeletedDefaults()) {
            LiveTemplateDraft draft = LiveTemplateDraft.create(template.copy());
            myDrafts.add(draft, template.getGroupName());
            if (first == null) {
                first = draft;
            }
        }
        updateTree(first, false);
    }

    @RequiredUIAccess
    private void restoreDefaults(List<LiveTemplateDraft> drafts) {
        drafts.forEach(myDrafts::restoreDefault);
        LiveTemplateEditorPanel editorPanel = myEditorPanel;
        if (editorPanel != null) {
            editorPanel.show(editorPanel.getDraft());
        }
        updateTree(drafts.getFirst(), false);
    }

    @RequiredUIAccess
    private void moveTemplates(List<LiveTemplateDraft> drafts, String groupName) {
        drafts.forEach(draft -> myDrafts.move(draft, groupName));
        updateTree(drafts.getFirst(), false);
    }

    @RequiredUIAccess
    private void renameSelectedGroup() {
        if (getSingleSelected() instanceof LiveTemplateGroupDraft group) {
            renameGroup(group);
        }
    }

    @RequiredUIAccess
    private void renameGroup(LiveTemplateGroupDraft group) {
        askGroupName(CodeInsightLocalize.dialogTitleRename(), group.getName(), name -> {
            if (!name.equals(group.getName())) {
                myDrafts.rename(group, name);
                updateTree(group, false);
            }
        });
    }

    @RequiredUIAccess
    private void askGroupName(LocalizeValue title, String oldName, @RequiredUIAccess Consumer<String> consumer) {
        InputBoxBuilder.text()
            .title(title)
            .text(CodeInsightLocalize.labelEnterTheNewGroupName())
            .value(oldName)
            .validator(value -> {
                String name = StringUtil.notNullize(value).trim();
                if (name.isEmpty()) {
                    return InputProblem.error(CodeInsightLocalize.templatesGroupNameEmpty());
                }
                return name.equals(oldName) || myDrafts.findGroup(name) == null
                    ? null
                    : InputProblem.error(CodeInsightLocalize.templatesGroupNameInUse());
            })
            .showAsync(myLayout)
            .whenCompleteAsync((name, error) -> {
                if (error == null && name != null) {
                    consumer.accept(name.trim());
                }
            }, UIAccess.current());
    }

    @RequiredUIAccess
    private void showContextMenu(ContextMenuEvent event) {
        syncSelection();
        List<LiveTemplateDraft> drafts = getSelectedTemplates();
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        if (getSingleSelected() instanceof LiveTemplateGroupDraft) {
            group.add(new PageAction(CodeInsightLocalize.actionTextRename(), null, () -> true, this::renameSelectedGroup));
        }
        else if (!drafts.isEmpty()) {
            group.add(createMoveGroup(drafts));
            boolean changed = drafts.stream().anyMatch(draft -> myDrafts.getChangedDefault(draft) != null);
            group.add(new PageAction(
                CodeInsightLocalize.actionTemplatesRestoreDefaults(),
                null,
                () -> changed,
                () -> restoreDefaults(drafts)
            ));
        }
        else {
            return;
        }

        ActionPopupMenu menu = ActionManager.getInstance().createActionPopupMenu(ActionPlaces.UNKNOWN, group.build());
        menu.setTargetComponent(myTree);
        menu.show(event.getComponent(), event.getInputDetails().getX(), event.getInputDetails().getY());
    }

    private ActionGroup createMoveGroup(List<LiveTemplateDraft> drafts) {
        DefaultActionGroup move = new DefaultActionGroup(CodeInsightLocalize.actionTextMove(), true);
        for (LiveTemplateGroupDraft group : myDrafts.getGroups()) {
            if (!group.getTemplates().containsAll(drafts)) {
                String name = group.getName();
                AnAction action = new PageAction(LocalizeValue.of(name), null, () -> true, () -> moveTemplates(drafts, name));
                // 'HTML & XML' has no mnemonic
                action.getTemplatePresentation().setDisabledMnemonic(true);
                move.add(action);
            }
        }
        move.addSeparator();
        move.add(new PageAction(
            CodeInsightLocalize.actionTextNewGroup(),
            null,
            () -> true,
            () -> askGroupName(CodeInsightLocalize.dialogTitleMoveToANewGroup(), "", name -> moveTemplates(drafts, name))
        ));
        return move;
    }

    @RequiredUIAccess
    void editTemplate(String groupName, String key) {
        LiveTemplateDraft draft = myDrafts.find(groupName, key);
        if (draft != null) {
            updateTree(draft, true);
        }
    }

    private boolean isDefaultKeyModified() {
        return myDefaultKeyBox.getValueOrError() != ExpandKey.of(mySettings.getDefaultShortcutChar());
    }

    boolean isModified() {
        return isDefaultKeyModified() || myDrafts.isModified();
    }

    @RequiredUIAccess
    void apply() throws ConfigurationException {
        LiveTemplateDrafts.Problem problem = myDrafts.findProblem();
        if (problem != null) {
            updateTree(problem.draft(), true);
            throw new ConfigurationException(problem.text());
        }

        if (isDefaultKeyModified()) {
            mySettings.setDefaultShortcutChar(myDefaultKeyBox.getValueOrError().getChar());
        }
        if (myDrafts.isModified() && myDrafts.apply()) {
            updateTree(getSingleSelected(), false);
        }
    }

    @RequiredUIAccess
    void reset() {
        String groupName = mySettings.getLastSelectedTemplateGroup();
        String key = mySettings.getLastSelectedTemplateKey();

        myDefaultKeyBox.setValue(ExpandKey.of(mySettings.getDefaultShortcutChar()));
        myDrafts = new LiveTemplateDrafts(mySettings);
        updateTree(myDrafts.find(groupName, key), false);
    }
}
