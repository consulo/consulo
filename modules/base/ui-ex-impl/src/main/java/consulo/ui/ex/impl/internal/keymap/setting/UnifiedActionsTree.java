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
package consulo.ui.ex.impl.internal.keymap.setting;

import consulo.application.ui.UISettings;
import consulo.application.util.registry.Registry;
import consulo.dataContext.DataManager;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.Tree;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnSeparator;
import consulo.ui.ex.action.QuickList;
import consulo.ui.ex.action.Shortcut;
import consulo.ui.ex.impl.internal.keymap.ActionsTreeUtil;
import consulo.ui.ex.impl.internal.keymap.KeymapGroupImpl;
import consulo.ui.ex.impl.internal.keymap.KeymapImpl;
import consulo.ui.ex.impl.internal.keymap.KeymapTreeItem;
import consulo.ui.ex.keymap.Keymap;
import consulo.ui.ex.keymap.localize.KeyMapLocalize;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.image.Image;
import consulo.ui.internal.SearchHighlightUtil;
import consulo.ui.style.ComponentColors;
import consulo.ui.style.StandardColors;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * The actions of a keymap with their shortcuts, all of them or the ones a filter lets through.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
final class UnifiedActionsTree {
    private static final Logger LOG = Logger.getInstance(UnifiedActionsTree.class);

    private static final String SHORTCUTS_SEPARATOR = " | ";

    private final Tree<KeymapTreeItem> myTree;
    private final BooleanSupplier myUseUnicodeShortcuts;
    private final boolean myShowBoundActions = Registry.is("keymap.show.alias.actions");

    private KeymapGroupImpl myRoot = new KeymapGroupImpl(LocalizeValue.empty());
    private @Nullable Keymap myKeymap;
    private QuickList[] myQuickLists = {};

    private String myTextFilter = "";
    private @Nullable Shortcut myShortcutFilter;

    /**
     * What was open before the first filter was set, to be opened again once there is none.
     */
    private @Nullable List<List<String>> myPathsBeforeFilter;
    private @Nullable String myActionToSelect;
    private int myEpoch;

    @RequiredUIAccess
    UnifiedActionsTree(BooleanSupplier useUnicodeShortcuts, Disposable uiDisposable) {
        myUseUnicodeShortcuts = useUnicodeShortcuts;
        myTree = Tree.create((nodeFactory, parentValue) -> {
            KeymapGroupImpl group = parentValue == null ? myRoot : parentValue.getGroup();
            if (group == null) {
                return;
            }
            for (KeymapTreeItem item : KeymapTreeItem.children(group)) {
                TreeNode<KeymapTreeItem> node = nodeFactory.apply(item);
                node.setLeaf(item.getGroup() == null);
                node.setRenderer(this::render);
            }
        });
        Disposer.register(uiDisposable, myTree.destroyHook());
        Disposer.register(uiDisposable, () -> myEpoch++);
    }

    Tree<KeymapTreeItem> getTree() {
        return myTree;
    }

    @Nullable
    String getSelectedActionId() {
        TreeNode<KeymapTreeItem> node = myTree.getSelectedNode();
        KeymapTreeItem item = node == null ? null : node.getValue();
        return item == null ? null : getShortcutActionId(item.getComponent());
    }

    /**
     * The ids of all selected actions and quick lists, a selected group has none.
     */
    List<String> getSelectedActionIds() {
        List<String> result = new ArrayList<>();
        for (TreeNode<KeymapTreeItem> node : myTree.getSelectedNodes()) {
            KeymapTreeItem item = node.getValue();
            String actionId = item == null ? null : getShortcutActionId(item.getComponent());
            if (actionId != null) {
                result.add(actionId);
            }
        }
        return result;
    }

    private static @Nullable String getShortcutActionId(Object component) {
        if (component instanceof String actionId) {
            return actionId;
        }
        return component instanceof QuickList quickList ? quickList.getActionId() : null;
    }

    String getTextFilter() {
        return myTextFilter;
    }

    boolean isFiltered() {
        return !myTextFilter.isEmpty() || myShortcutFilter != null;
    }

    @RequiredUIAccess
    void reset(Keymap keymap, QuickList[] quickLists) {
        myKeymap = keymap;
        myQuickLists = quickLists;
        rebuild();
    }

    /**
     * Leaves the actions which have the text in their name or description.
     */
    @RequiredUIAccess
    void filterByText(String text) {
        setFilter(text.trim(), null);
    }

    /**
     * Leaves the actions which have a shortcut starting with the given one, so the first stroke alone finds every
     * shortcut of two strokes behind it.
     */
    @RequiredUIAccess
    void filterByShortcut(@Nullable Shortcut shortcut) {
        setFilter("", shortcut);
    }

    @RequiredUIAccess
    private void setFilter(String text, @Nullable Shortcut shortcut) {
        if (myTextFilter.equals(text) && Objects.equals(myShortcutFilter, shortcut)) {
            return;
        }

        if (!isFiltered()) {
            myPathsBeforeFilter = collectExpandedPaths();
        }
        myTextFilter = text;
        myShortcutFilter = shortcut;
        rebuild();
    }

    @RequiredUIAccess
    void selectAction(String actionId) {
        // kept until the tree is built when it is not yet
        myActionToSelect = actionId;
        selectPending();
    }

    @RequiredUIAccess
    void updatePresentation() {
        myTree.refreshAll();
    }

    @RequiredUIAccess
    private void rebuild() {
        Keymap keymap = myKeymap;
        if (keymap == null) {
            return;
        }

        int epoch = ++myEpoch;
        boolean filtered = isFiltered();
        List<List<String>> pathsToExpand;
        if (filtered) {
            pathsToExpand = List.of();
        }
        else if (myPathsBeforeFilter != null) {
            pathsToExpand = myPathsBeforeFilter;
            myPathsBeforeFilter = null;
        }
        else {
            pathsToExpand = collectExpandedPaths();
        }
        String selectedActionId = getSelectedActionId();

        UIAccess uiAccess = UIAccess.current();
        createMainGroupAsync(keymap)
            .thenComposeAsync(mainGroup -> {
                if (epoch != myEpoch) {
                    return CompletableFuture.completedFuture(null);
                }
                myRoot = mainGroup;
                return show(filtered, pathsToExpand).thenRunAsync(() -> {
                    if (epoch == myEpoch && !selectPending() && selectedActionId != null) {
                        select(selectedActionId);
                    }
                }, uiAccess);
            }, uiAccess)
            .whenComplete((ignored, error) -> {
                if (error != null) {
                    LOG.error("Failed to build the keymap action tree", error);
                }
            });
    }

    @RequiredUIAccess
    private CompletableFuture<?> show(boolean expandAll, List<List<String>> pathsToExpand) {
        UIAccess uiAccess = UIAccess.current();
        CompletableFuture<?> refreshed = myTree.refreshAll();
        return refreshed.thenComposeAsync(ignored -> {
            CompletableFuture<?> expanded = expandAll ? myTree.expandAll() : expandPaths(pathsToExpand);
            return expanded.thenApply(result -> null);
        }, uiAccess);
    }

    @RequiredUIAccess
    private CompletableFuture<KeymapGroupImpl> createMainGroupAsync(Keymap keymap) {
        Project project = DataManager.getInstance().getDataContext(myTree).getData(Project.KEY);
        QuickList[] quickLists = myQuickLists;
        String text = myTextFilter;
        Shortcut shortcut = myShortcutFilter;
        if (text.isEmpty() && shortcut == null) {
            return ActionsTreeUtil.createMainGroupAsync(project, keymap, quickLists, "", true, null);
        }

        return ActionsTreeUtil.createMainGroupAsync(project, keymap, quickLists, text, true, createFilter(keymap, text, shortcut, true))
            .thenCompose(mainGroup -> mainGroup.initIds().isEmpty()
                ? ActionsTreeUtil.createMainGroupAsync(
                    project,
                    keymap,
                    quickLists,
                    text,
                    false,
                    createFilter(keymap, text, shortcut, false)
                )
                : CompletableFuture.completedFuture(mainGroup));
    }

    private static Predicate<AnAction> createFilter(Keymap keymap, String text, @Nullable Shortcut shortcut, boolean force) {
        if (shortcut == null) {
            return ActionsTreeUtil.isActionFiltered(text, force);
        }
        Predicate<Shortcut> predicate = actionShortcut -> actionShortcut.startsWith(shortcut);
        return ActionsTreeUtil.isActionFiltered(ActionManager.getInstance(), keymap, predicate);
    }

    private List<List<String>> collectExpandedPaths() {
        List<List<String>> result = new ArrayList<>();
        for (List<TreeNode<KeymapTreeItem>> path : myTree.getExpandedPaths()) {
            List<String> names = new ArrayList<>();
            for (TreeNode<KeymapTreeItem> node : path) {
                KeymapTreeItem item = node.getValue();
                KeymapGroupImpl group = item == null ? null : item.getGroup();
                if (group != null) {
                    names.add(group.getName());
                }
            }
            if (!names.isEmpty()) {
                result.add(names);
            }
        }
        return result;
    }

    @RequiredUIAccess
    private CompletableFuture<?> expandPaths(List<List<String>> paths) {
        TreeNode<KeymapTreeItem> rootNode = myTree.getRootNode();
        CompletableFuture<?> result = CompletableFuture.completedFuture(null);
        if (rootNode == null) {
            return result;
        }

        UIAccess uiAccess = UIAccess.current();
        for (List<String> path : paths) {
            CompletableFuture<@Nullable TreeNode<KeymapTreeItem>> found = CompletableFuture.completedFuture(rootNode);
            for (String name : path) {
                found = found.thenCompose(node -> node == null
                    ? CompletableFuture.completedFuture(null)
                    : node.findChild(item -> item != null && item.getGroup() != null && name.equals(item.getGroup().getName())));
            }
            CompletableFuture<?> expanded = found.thenComposeAsync(
                node -> node == null ? CompletableFuture.completedFuture(null) : myTree.expand(node),
                uiAccess
            );
            result = CompletableFuture.allOf(result, expanded);
        }
        return result;
    }

    @RequiredUIAccess
    private boolean selectPending() {
        String actionId = myActionToSelect;
        if (actionId == null || !select(actionId)) {
            return false;
        }
        myActionToSelect = null;
        return true;
    }

    @RequiredUIAccess
    private boolean select(String actionId) {
        KeymapTreeItem item = KeymapTreeItem.find(myRoot, it -> actionId.equals(getShortcutActionId(it.getComponent())));
        if (item == null) {
            return false;
        }
        item.select(myTree);
        return true;
    }

    private void render(KeymapTreeItem item, TextItemPresentation presentation) {
        Keymap keymap = myKeymap;
        if (keymap == null) {
            return;
        }

        Object component = item.getComponent();
        if (component instanceof AnSeparator) {
            presentation.withIcon(PlatformIconGroup.generalSeparatorh());
            presentation.append(KeyMapLocalize.actionSeparator());
            return;
        }

        Image icon = null;
        String text;
        boolean bound = false;
        if (component instanceof KeymapGroupImpl group) {
            text = group.getPresentableName();
            icon = group.getIcon() == null ? PlatformIconGroup.nodesFolder() : group.getIcon();
        }
        else if (component instanceof String actionId) {
            AnAction action = ActionManager.getInstance().getActionOrStub(actionId);
            String actionText = action == null ? null : action.getTemplatePresentation().getText();
            // a dynamic presentation leaves the template without a text
            text = StringUtil.isEmpty(actionText) ? actionId : actionText;
            icon = action == null ? null : action.getTemplatePresentation().getIcon();
            bound = myShowBoundActions && keymap instanceof KeymapImpl keymapImpl && keymapImpl.isActionBound(actionId);
        }
        else if (component instanceof QuickList quickList) {
            text = quickList.getDisplayName();
            icon = PlatformIconGroup.actionsQuicklist();
        }
        else {
            text = component.toString();
        }

        if (UISettings.getInstance().SHOW_ICONS_IN_MENUS) {
            presentation.withIcon(icon == null ? Image.empty(Image.DEFAULT_ICON_SIZE) : icon);
        }

        Keymap parent = keymap.canModify() ? keymap.getParent() : null;
        ColorValue foreground = null;
        if (bound) {
            foreground = StandardColors.MAGENTA;
        }
        else if (parent != null && isChanged(component, parent, keymap)) {
            foreground = ComponentColors.LINK_FOREGROUND;
        }
        appendText(presentation, text, foreground);

        String actionId = getShortcutActionId(component);
        if (actionId != null) {
            presentation.withSuffix(LocalizeValue.of(getShortcutsText(keymap.getShortcuts(actionId))), null);
        }
    }

    private void appendText(TextItemPresentation presentation, String text, @Nullable ColorValue foreground) {
        int style = TextAttribute.REGULAR.getStyle();
        TextAttribute regular = foreground == null ? TextAttribute.REGULAR : new TextAttribute(style, foreground);
        TextAttribute match =
            new TextAttribute(style, ComponentColors.SEARCH_MATCH_FOREGROUND, ComponentColors.SEARCH_MATCH_BACKGROUND);
        SearchHighlightUtil.forEachFragment(
            text,
            SearchHighlightUtil.normalizeQuery(myTextFilter),
            (fragment, matched) -> presentation.append(fragment, matched ? match : regular)
        );
    }

    private String getShortcutsText(Shortcut[] shortcuts) {
        boolean useUnicode = myUseUnicodeShortcuts.getAsBoolean();
        StringBuilder builder = new StringBuilder();
        for (Shortcut shortcut : shortcuts) {
            if (!builder.isEmpty()) {
                builder.append(SHORTCUTS_SEPARATOR);
            }
            builder.append(KeymapUtil.getShortcutText(shortcut, useUnicode));
        }
        return builder.toString();
    }

    private static boolean isChanged(Object component, Keymap oldKeymap, Keymap newKeymap) {
        if (component instanceof KeymapGroupImpl group) {
            for (Object child : group.getChildren()) {
                if (isChanged(child, oldKeymap, newKeymap)) {
                    return true;
                }
            }
            return false;
        }

        String actionId = getShortcutActionId(component);
        return actionId != null && !Arrays.equals(oldKeymap.getShortcuts(actionId), newKeymap.getShortcuts(actionId));
    }
}
