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

import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.TextBox;
import consulo.ui.TextBoxStyle;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.TreeExpander;
import consulo.ui.ex.action.*;
import consulo.ui.ex.keymap.localize.KeyMapLocalize;
import consulo.ui.ex.popup.JBPopup;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * The tree of the actions under a toolbar which finds them, by text or by shortcut.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
final class ActionsTreePanel {
    private static final int FILTER_DELAY = 300;

    private class FindByShortcutAction extends DumbAwareAction {
        private FindByShortcutAction() {
            super(
                KeyMapLocalize.filterShortcutActionText(),
                KeyMapLocalize.filterShortcutActionText(),
                PlatformIconGroup.actionsShortcutfilter()
            );
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            ShortcutFilterPanel panel = new ShortcutFilterPanel(ActionsTreePanel.this::filterByShortcut);
            JBPopup popup = JBPopupFactory.getInstance()
                .createComponentPopupBuilder(panel.getComponent(), panel.getPreferredFocusedComponent())
                .setTitle(KeyMapLocalize.filterShortcutActionText())
                .setRequestFocus(true)
                .setMovable(true)
                .createPopup();
            myShortcutFilterPopup = popup;
            // not under the button of the action - the toolbar is updated with every shortcut entered, which may replace it
            popup.showBy(myFilterBox, null);
        }
    }

    private class ClearFilterAction extends LegacyDumbAwareAction {
        private ClearFilterAction() {
            super(KeyMapLocalize.filterClearActionText(), KeyMapLocalize.filterClearActionText(), PlatformIconGroup.actionsGc());
        }

        @RequiredUIAccess
        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(myActionsTree.isFiltered());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            filterByShortcut(null);
        }
    }

    private final UnifiedActionsTree myActionsTree;
    private final TextBox myFilterBox = TextBox.create();
    private final DockLayout myLayout = DockLayout.create();
    private final ActionToolbar myTreeToolbar;
    private final ActionToolbar myFilterToolbar;

    private @Nullable Future<?> myQueuedFilter;
    private @Nullable JBPopup myShortcutFilterPopup;
    private boolean myDisposed;

    /**
     * @param treeActions actions of the toolbar which follow the ones expanding and collapsing the tree
     */
    @RequiredUIAccess
    ActionsTreePanel(BooleanSupplier useUnicodeShortcuts, Disposable uiDisposable, AnAction... treeActions) {
        myActionsTree = new UnifiedActionsTree(useUnicodeShortcuts, uiDisposable);
        Disposer.register(uiDisposable, this::dispose);

        TreeExpander treeExpander = TreeExpander.of(myActionsTree.getTree());
        CommonActionsManager commonActionsManager = CommonActionsManager.getInstance();
        ActionGroup.Builder leftActions = ActionGroup.newImmutableBuilder();
        leftActions.add(commonActionsManager.createExpandAllAction(treeExpander));
        leftActions.add(commonActionsManager.createCollapseAllAction(treeExpander));
        for (AnAction action : treeActions) {
            leftActions.add(action);
        }

        ActionGroup.Builder filterActions = ActionGroup.newImmutableBuilder();
        filterActions.add(new FindByShortcutAction());
        filterActions.add(new ClearFilterAction());

        Label searchIcon = Label.create();
        searchIcon.setImage(PlatformIconGroup.actionsSearch());
        myFilterBox.setPrefixComponent(searchIcon);
        myFilterBox.addStyle(TextBoxStyle.HAS_CLEAR_BUTTON);
        myFilterBox.setVisibleLength(25);
        myFilterBox.addValueListener(event -> queueFilter());

        myTreeToolbar = createToolbar(leftActions.build());
        myFilterToolbar = createToolbar(filterActions.build());
        myActionsTree.getTree().addSelectListener(event -> myTreeToolbar.updateActionsAsync());

        DockLayout filterLayout = DockLayout.create();
        filterLayout.center(myFilterBox);
        filterLayout.right(myFilterToolbar.getUIComponent());

        DockLayout toolbarRow = DockLayout.create();
        toolbarRow.left(myTreeToolbar.getUIComponent());
        toolbarRow.right(filterLayout);

        myLayout.top(toolbarRow);
        myLayout.center(ScrollableLayout.create(myActionsTree.getTree()));
    }

    @RequiredUIAccess
    private ActionToolbar createToolbar(ActionGroup group) {
        ActionToolbar toolbar =
            ActionToolbarFactory.getInstance().createActionToolbar(ActionPlaces.UNKNOWN, group, ActionToolbar.Style.HORIZONTAL);
        toolbar.setTargetUIComponent(myActionsTree.getTree());
        return toolbar;
    }

    Component getComponent() {
        return myLayout;
    }

    TextBox getFilterBox() {
        return myFilterBox;
    }

    UnifiedActionsTree getActionsTree() {
        return myActionsTree;
    }

    /**
     * Shows the text in the field and filters by it at once.
     */
    @RequiredUIAccess
    void filterByText(String text) {
        myFilterBox.setValue(text, false);
        applyTextFilter();
    }

    @RequiredUIAccess
    private void filterByShortcut(@Nullable Shortcut shortcut) {
        myFilterBox.setValue("", false);
        cancelQueuedFilter();
        myActionsTree.filterByShortcut(shortcut);
        myFilterToolbar.updateActionsAsync();
    }

    private String getFilterText() {
        return StringUtil.notNullize(myFilterBox.getValue()).trim();
    }

    /**
     * A field may report a change made without listeners as well, so the text is compared with what was applied last.
     */
    @RequiredUIAccess
    private void queueFilter() {
        cancelQueuedFilter();
        if (!getFilterText().equals(myActionsTree.getTextFilter())) {
            UIAccess uiAccess = UIAccess.current();
            myQueuedFilter = uiAccess.getScheduler().schedule(this::applyTextFilter, FILTER_DELAY, TimeUnit.MILLISECONDS);
        }
    }

    private void cancelQueuedFilter() {
        Future<?> queuedFilter = myQueuedFilter;
        myQueuedFilter = null;
        if (queuedFilter != null) {
            queuedFilter.cancel(false);
        }
    }

    @RequiredUIAccess
    private void applyTextFilter() {
        cancelQueuedFilter();
        if (!myDisposed) {
            myActionsTree.filterByText(getFilterText());
            myFilterToolbar.updateActionsAsync();
        }
    }

    private void dispose() {
        myDisposed = true;
        cancelQueuedFilter();
        JBPopup popup = myShortcutFilterPopup;
        myShortcutFilterPopup = null;
        if (popup != null && popup.isVisible()) {
            popup.cancel();
        }
    }
}
