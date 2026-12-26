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
package consulo.externalTool.impl.internal;

import consulo.application.Application;
import consulo.dataContext.DataManager;
import consulo.execution.localize.ExecutionLocalize;
import consulo.externalTool.impl.internal.localize.ExternalToolLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.CheckBoxTree;
import consulo.ui.CheckBoxTreePolicy;
import consulo.ui.Component;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.Tree;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * The external tools by their groups. A checked tool is enabled.
 *
 * @author traff
 */
class ToolsPanel {
    private static final class GroupItem {
        private final @Nullable String myName;
        private final List<ToolItem> myTools = new ArrayList<>();

        private GroupItem(@Nullable String name) {
            myName = name;
        }
    }

    private static final class ToolItem {
        private Tool myTool;

        private ToolItem(Tool tool) {
            myTool = tool;
        }
    }

    private class ToolsTreeModel implements TreeModel<Object> {
        @Override
        public void buildChildren(Function<Object, TreeNode<Object>> nodeFactory, @Nullable Object parentValue) {
            if (parentValue == null) {
                for (GroupItem group : myGroups) {
                    nodeFactory.apply(group).setRenderer(ToolsPanel::render);
                }
            }
            else if (parentValue instanceof GroupItem group) {
                for (ToolItem tool : group.myTools) {
                    TreeNode<Object> node = nodeFactory.apply(tool);
                    node.setRenderer(ToolsPanel::render);
                    node.setLeaf(true);
                }
            }
        }

        @Override
        public boolean onDoubleClick(Tree<Object> tree, TreeNode<Object> node) {
            if (node.getValue() instanceof ToolItem tool) {
                edit(tool);
                return false;
            }
            return true;
        }
    }

    // a group with a disabled tool is not checked, and stays so until all its tools are checked with it
    private static final CheckBoxTreePolicy CHECK_POLICY = new CheckBoxTreePolicy(true, true, false, true);

    private final ToolManager myToolManager = ToolManager.getInstance();

    private final List<GroupItem> myGroups = new ArrayList<>();
    private final CheckBoxTree<Object> myTree;
    private final ActionToolbar myToolbar;
    private final DockLayout myRootLayout;

    private boolean myUpdatingChecks;

    @RequiredUIAccess
    ToolsPanel() {
        myTree = CheckBoxTree.create(new ToolsTreeModel());
        myTree.setSpeedSearchConverter(node -> getText(node.getValue()));
        myTree.addSelectListener(event -> updateActions());
        myTree.addCheckListener(event -> {
            if (!myUpdatingChecks) {
                for (GroupItem group : myGroups) {
                    for (ToolItem tool : group.myTools) {
                        tool.myTool.setEnabled(myTree.isChecked(tool));
                    }
                }
            }
        });

        ActionGroup actions = ActionGroup.newImmutableBuilder()
            .add(new AddToolAction())
            .add(new RemoveToolAction())
            .add(new EditToolAction())
            .add(new CopyToolAction())
            .add(new MoveToolAction(ExecutionLocalize.moveUpActionName(), PlatformIconGroup.actionsMoveup(), -1))
            .add(new MoveToolAction(ExecutionLocalize.moveDownActionName(), PlatformIconGroup.actionsMovedown(), 1))
            .build();
        myToolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(ActionPlaces.UNKNOWN, actions, ActionToolbar.Style.HORIZONTAL);
        myToolbar.setTargetUIComponent(myTree);

        myRootLayout = DockLayout.create(Space.NONE);
        myRootLayout.top(myToolbar.getUIComponent());
        myRootLayout.center(ScrollableLayout.create(myTree));
    }

    Component getComponent() {
        return myRootLayout;
    }

    private static String getText(@Nullable Object value) {
        return switch (value) {
            case GroupItem group -> group.myName == null ? ExternalToolLocalize.toolsUnnamedGroup().get() : group.myName;
            case ToolItem tool -> StringUtil.notNullize(tool.myTool.getName());
            case null, default -> "";
        };
    }

    private static void render(Object value, TextItemPresentation presentation) {
        presentation.append(
            LocalizeValue.of(getText(value)),
            value instanceof GroupItem ? TextAttribute.REGULAR_BOLD : TextAttribute.REGULAR
        );
    }

    private List<ToolsGroup<Tool>> createToolsGroups() {
        List<ToolsGroup<Tool>> groups = new ArrayList<>();
        for (GroupItem groupItem : myGroups) {
            ToolsGroup<Tool> group = new ToolsGroup<>(groupItem.myName);
            for (ToolsGroup<Tool> storedGroup : myToolManager.getGroups()) {
                if (Objects.equals(storedGroup.getName(), groupItem.myName)) {
                    group.getExternalInfo().copy(storedGroup.getExternalInfo());
                }
            }
            for (ToolItem tool : groupItem.myTools) {
                group.addElement((Tool) tool.myTool.copy());
            }
            groups.add(group);
        }
        return groups;
    }

    boolean isModified() {
        List<ToolsGroup<Tool>> storedGroups = myToolManager.getGroups();
        List<ToolsGroup<Tool>> groups = createToolsGroups();
        if (storedGroups.size() != groups.size()) {
            return true;
        }
        for (int i = 0; i < groups.size(); i++) {
            if (!Objects.equals(storedGroups.get(i).getName(), groups.get(i).getName())
                || !storedGroups.get(i).getElements().equals(groups.get(i).getElements())) {
                return true;
            }
        }
        return false;
    }

    void apply() {
        myToolManager.setTools(createToolsGroups().toArray(ToolsGroup[]::new));
    }

    @RequiredUIAccess
    void reset() {
        myGroups.clear();
        for (ToolsGroup<Tool> group : myToolManager.getGroups()) {
            GroupItem groupItem = new GroupItem(group.getName());
            for (Tool tool : group.getElements()) {
                groupItem.myTools.add(new ToolItem((Tool) tool.copy()));
            }
            myGroups.add(groupItem);
        }
        updateTree(myGroups.isEmpty() ? null : myGroups.getFirst());
    }

    /**
     * Shows the groups as they are now, with the check boxes set from the tools.
     */
    @RequiredUIAccess
    private void updateTree(@Nullable Object toSelect) {
        UIAccess uiAccess = UIAccess.current();
        myUpdatingChecks = true;
        myTree.refreshAll()
            .thenComposeAsync(ignored -> myTree.expandAll(), uiAccess)
            .whenCompleteAsync((ignored, error) -> {
                updateChecks();
                myUpdatingChecks = false;

                TreeNode<Object> rootNode = myTree.getRootNode();
                if (toSelect != null && rootNode != null) {
                    rootNode.findChildDeep(value -> value == toSelect).whenCompleteAsync((node, findError) -> {
                        if (node != null) {
                            myTree.select(node);
                        }
                        updateActions();
                    }, uiAccess);
                }
                else {
                    updateActions();
                }
            }, uiAccess);
    }

    @RequiredUIAccess
    private void updateChecks() {
        myTree.setCheckPolicy(CheckBoxTreePolicy.INDEPENDENT);
        for (GroupItem group : myGroups) {
            boolean allEnabled = true;
            for (ToolItem tool : group.myTools) {
                myTree.setChecked(tool, tool.myTool.isEnabled());
                allEnabled &= tool.myTool.isEnabled();
            }
            myTree.setChecked(group, allEnabled);
        }
        myTree.setCheckPolicy(CHECK_POLICY);
    }

    @RequiredUIAccess
    private void updateActions() {
        myToolbar.updateActionsAsync();
    }

    private @Nullable Object getSelectedValue() {
        TreeNode<Object> node = myTree.getSelectedNode();
        return node == null ? null : node.getValue();
    }

    private @Nullable GroupItem findGroup(ToolItem tool) {
        for (GroupItem group : myGroups) {
            if (group.myTools.contains(tool)) {
                return group;
            }
        }
        return null;
    }

    private void insertTool(ToolItem tool) {
        String groupName = tool.myTool.getGroup();
        for (GroupItem group : myGroups) {
            if (Objects.equals(group.myName, groupName)) {
                group.myTools.add(tool);
                return;
            }
        }

        GroupItem group = new GroupItem(groupName);
        group.myTools.add(tool);
        myGroups.add(group);
    }

    private void removeTool(ToolItem tool) {
        GroupItem group = findGroup(tool);
        if (group != null) {
            group.myTools.remove(tool);
            if (group.myTools.isEmpty()) {
                myGroups.remove(group);
            }
        }
    }

    @RequiredUIAccess
    private void showDialog(LocalizeValue title, Tool tool, @RequiredUIAccess Runnable onOk) {
        Project project = DataManager.getInstance().getDataContext(myTree).getData(Project.KEY);
        List<String> groups = new ArrayList<>();
        for (GroupItem group : myGroups) {
            if (group.myName != null) {
                groups.add(group.myName);
            }
        }

        Application.get().getInstance(DialogService.class)
            .build(myRootLayout, new ToolEditorDialogDescriptor(title, project, tool, groups))
            .showAsync()
            .whenComplete((value, error) -> {
                if (error == null) {
                    onOk.run();
                }
            });
    }

    @RequiredUIAccess
    private void add(LocalizeValue title, Tool tool) {
        showDialog(title, tool, () -> {
            ToolItem item = new ToolItem(tool);
            insertTool(item);
            updateTree(item);
        });
    }

    @RequiredUIAccess
    private void edit(ToolItem item) {
        Tool tool = (Tool) item.myTool.copy();
        showDialog(ExternalToolLocalize.toolsEditTitle(), tool, () -> {
            boolean sameGroup = Objects.equals(item.myTool.getGroup(), tool.getGroup());
            if (!sameGroup) {
                removeTool(item);
            }
            item.myTool = tool;
            if (!sameGroup) {
                insertTool(item);
            }
            updateTree(item);
        });
    }

    private class AddToolAction extends DumbAwareAction {
        private AddToolAction() {
            super(CommonLocalize.buttonAdd(), LocalizeValue.empty(), PlatformIconGroup.generalAdd());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            Tool tool = new Tool();
            tool.setUseConsole(true);
            tool.setFilesSynchronizedAfterRun(true);
            tool.setShownInMainMenu(true);
            tool.setShownInEditor(true);
            tool.setShownInProjectViews(true);
            tool.setShownInSearchResultsPopup(true);
            tool.setEnabled(true);
            add(ExternalToolLocalize.toolsAddTitle(), tool);
        }
    }

    private class RemoveToolAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private RemoveToolAction() {
            super(CommonLocalize.buttonRemove(), LocalizeValue.empty(), PlatformIconGroup.generalRemove());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            Object selected = getSelectedValue();
            if (selected == null) {
                return;
            }

            MessageBoxes.yesNo()
                .asWarning()
                .title(CommonLocalize.titleWarning())
                .text(ExternalToolLocalize.toolsDeleteConfirmation())
                .showAsync(myRootLayout)
                .whenCompleteAsync((confirmed, error) -> {
                    if (!Boolean.TRUE.equals(confirmed)) {
                        return;
                    }

                    GroupItem group = selected instanceof ToolItem tool ? findGroup(tool) : null;
                    if (selected instanceof ToolItem tool) {
                        removeTool(tool);
                    }
                    else {
                        myGroups.remove(selected);
                    }

                    if (group != null && myGroups.contains(group)) {
                        updateTree(group.myTools.getFirst());
                    }
                    else {
                        updateTree(myGroups.isEmpty() ? null : myGroups.getFirst());
                    }
                }, UIAccess.current());
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(getSelectedValue() != null);
        }
    }

    private class EditToolAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private EditToolAction() {
            super(CommonLocalize.buttonEdit(), LocalizeValue.empty(), PlatformIconGroup.actionsEdit());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            if (getSelectedValue() instanceof ToolItem tool) {
                edit(tool);
            }
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(getSelectedValue() instanceof ToolItem);
        }
    }

    private class CopyToolAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private CopyToolAction() {
            super(ExternalToolLocalize.toolsCopyButton(), LocalizeValue.empty(), PlatformIconGroup.actionsCopy());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            if (getSelectedValue() instanceof ToolItem tool) {
                add(ExternalToolLocalize.toolsCopyTitle(), (Tool) tool.myTool.copy());
            }
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(getSelectedValue() instanceof ToolItem);
        }
    }

    private class MoveToolAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private final int myDirection;

        private MoveToolAction(LocalizeValue text, Image icon, int direction) {
            super(text, LocalizeValue.empty(), icon);
            myDirection = direction;
        }

        private List<?> getSiblings(@Nullable Object value) {
            if (value instanceof ToolItem tool) {
                GroupItem group = findGroup(tool);
                return group == null ? List.of() : group.myTools;
            }
            return value instanceof GroupItem ? myGroups : List.of();
        }

        private boolean canMove(@Nullable Object value) {
            if (value == null) {
                return false;
            }
            List<?> siblings = getSiblings(value);
            int index = siblings.indexOf(value);
            return index >= 0 && index + myDirection >= 0 && index + myDirection < siblings.size();
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            Object selected = getSelectedValue();
            if (canMove(selected)) {
                List<?> siblings = getSiblings(selected);
                int index = siblings.indexOf(selected);
                Collections.swap(siblings, index, index + myDirection);
                updateTree(selected);
            }
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(canMove(getSelectedValue()));
        }
    }
}
