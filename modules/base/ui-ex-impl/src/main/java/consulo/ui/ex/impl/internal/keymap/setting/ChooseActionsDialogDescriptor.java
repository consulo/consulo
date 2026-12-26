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

import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.ui.Component;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.QuickList;
import consulo.ui.ex.action.util.ShortcutUtil;
import consulo.ui.ex.dialog.Dialog;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.keymap.Keymap;
import consulo.ui.ex.keymap.localize.KeyMapLocalize;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Chooses the actions to add to a quick list.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
final class ChooseActionsDialogDescriptor extends DialogDescriptor {
    private final Keymap myKeymap;
    private final QuickList[] myQuickLists;

    private @Nullable Dialog myDialog;
    private @Nullable ActionsTreePanel myPanel;
    private List<String> mySelectedActionIds = List.of();

    private ChooseActionsDialogDescriptor(Keymap keymap, QuickList[] quickLists) {
        super(KeyMapLocalize.quickListPanelAddActionsTitle());
        myKeymap = keymap;
        myQuickLists = quickLists;
    }

    /**
     * @return the ids of the chosen actions, the future fails when the dialog is cancelled
     */
    @RequiredUIAccess
    static CompletableFuture<List<String>> showAsync(Component parent, Keymap keymap, QuickList[] quickLists) {
        ChooseActionsDialogDescriptor descriptor = new ChooseActionsDialogDescriptor(keymap, quickLists);
        Dialog dialog = Application.get().getInstance(DialogService.class).build(parent, descriptor);
        descriptor.myDialog = dialog;
        return dialog.showAsync().thenApply(value -> descriptor.mySelectedActionIds);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        ActionsTreePanel panel = new ActionsTreePanel(ShortcutUtil::isUseUnicodeShortcuts, uiDisposable);
        UnifiedActionsTree actionsTree = panel.getActionsTree();
        actionsTree.getTree().setAllowMultipleSelect(true);
        actionsTree.getTree().addSelectListener(event -> {
            mySelectedActionIds = actionsTree.getSelectedActionIds();
            updateOkButtonState();
        });
        actionsTree.getTree().addDoubleClickListener(event -> {
            Dialog dialog = myDialog;
            if (dialog != null && !mySelectedActionIds.isEmpty()) {
                dialog.doOkAction(getOkValue());
            }
        });
        actionsTree.reset(myKeymap, myQuickLists);
        myPanel = panel;
        return panel.getComponent();
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return !mySelectedActionIds.isEmpty();
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component getPreferredFocusedComponent() {
        ActionsTreePanel panel = myPanel;
        return panel == null ? null : panel.getFilterBox();
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(600, 600);
    }
}
