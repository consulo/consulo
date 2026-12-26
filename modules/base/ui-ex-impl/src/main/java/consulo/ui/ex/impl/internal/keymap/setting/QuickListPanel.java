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
package consulo.ui.ex.impl.internal.keymap.setting;

import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Component;
import consulo.ui.Table;
import consulo.ui.TextBox;
import consulo.ui.TextItemPresentation;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.QuickList;
import consulo.ui.ex.impl.internal.action.QuickListImpl;
import consulo.ui.ex.keymap.KeymapManager;
import consulo.ui.ex.keymap.localize.KeyMapLocalize;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.util.FormBuilder;
import consulo.util.collection.ArrayUtil;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Edits one quick list: its name, description and actions.
 */
final class QuickListPanel {
    /**
     * A row of the list. Separators have the same id, so the rows are told apart by identity.
     */
    private static final class ActionRow {
        private final String myActionId;

        private ActionRow(String actionId) {
            myActionId = actionId;
        }
    }

    private class AddActionsAction extends AddAction<ActionRow> {
        @RequiredUIAccess
        @Override
        protected void doAdd(AnActionEvent e) {
            UIAccess uiAccess = UIAccess.current();
            ChooseActionsDialogDescriptor.showAsync(myTable, KeymapManager.getInstance().getActiveKeymap(), myAllQuickLists.get())
                .whenCompleteAsync((actionIds, error) -> {
                    if (error == null) {
                        includeActions(actionIds);
                    }
                }, uiAccess);
        }
    }

    private class AddSeparatorAction extends DumbAwareAction {
        private AddSeparatorAction() {
            super(
                KeyMapLocalize.quickListPanelAddSeparatorButton(),
                KeyMapLocalize.quickListPanelAddSeparatorButton(),
                PlatformIconGroup.generalSeparatorh()
            );
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            myRows.add(new ActionRow(QuickList.SEPARATOR_ID));
        }
    }

    private final Supplier<QuickList[]> myAllQuickLists;

    private final TextBox myDisplayName;
    private final TextBox myDescription;
    private final MutableFlatDataModel<ActionRow> myRows;
    private final Table<ActionRow> myTable;
    private final DockLayout myLayout = DockLayout.create();

    @RequiredUIAccess
    QuickListPanel(QuickList origin, Supplier<QuickList[]> allQuickLists, @RequiredUIAccess Runnable changeListener) {
        myAllQuickLists = allQuickLists;

        myDisplayName = TextBox.create(origin.getDisplayName());
        myDescription = TextBox.create(origin.getDescription());

        List<ActionRow> rows = new ArrayList<>();
        for (String actionId : origin.getActionIds()) {
            rows.add(new ActionRow(actionId));
        }
        myRows = FlatDataModel.of(rows);

        myTable = Table.create(myRows);
        myTable.setShowHeader(false);
        myTable.setAllowMultipleSelect(true);
        myTable.setSpeedSearchConverter(row -> getActionText(row.myActionId));
        myTable.addColumn(KeyMapLocalize.actionColumnName(), row -> row.myActionId)
            .setRenderer((presentation, item) -> render(presentation, item.getValue()));
        myTable.addDoubleClickListener(event -> {
            for (ActionRow row : List.copyOf(myTable.getSelectedItems())) {
                myRows.remove(row);
            }
        });

        myDisplayName.addValueListener(event -> changeListener.run());
        myDescription.addValueListener(event -> changeListener.run());
        myRows.addListener(event -> changeListener.run());

        Component form = FormBuilder.create()
            .addLabeled(KeyMapLocalize.quickListPanelDisplayNameLabel(), myDisplayName)
            .addLabeled(KeyMapLocalize.quickListPanelDescriptionLabel(), myDescription)
            .build();

        myLayout.top(form);
        myLayout.center(
            ToolbarDecoratorBuilderFactory.getInstance()
                .create(myTable)
                .addOrReplaceAction(new AddActionsAction())
                .disableAction(EditAction.class)
                .addExtraAction(new AddSeparatorAction())
                .build()
        );
    }

    Component getComponent() {
        return myLayout;
    }

    @RequiredUIAccess
    private void includeActions(List<String> actionIds) {
        List<ActionRow> added = new ArrayList<>();
        for (String actionId : actionIds) {
            if (!containsAction(actionId)) {
                ActionRow row = new ActionRow(actionId);
                myRows.add(row);
                added.add(row);
            }
        }

        if (!added.isEmpty()) {
            myTable.deselectAll();
            for (ActionRow row : added) {
                myTable.select(row);
            }
        }
    }

    private boolean containsAction(String actionId) {
        for (ActionRow row : myRows) {
            if (row.myActionId.equals(actionId)) {
                return true;
            }
        }
        return false;
    }

    QuickListImpl createQuickList() {
        List<String> actionIds = new ArrayList<>(myRows.getSize());
        for (ActionRow row : myRows) {
            actionIds.add(row.myActionId);
        }
        return new QuickListImpl(
            StringUtil.notNullize(myDisplayName.getValue()),
            StringUtil.notNullize(myDescription.getValue()),
            ArrayUtil.toStringArray(actionIds),
            false
        );
    }

    private static String getActionText(String actionId) {
        AnAction action = ActionManager.getInstance().getAction(actionId);
        String text = action == null ? null : action.getTemplatePresentation().getText();
        return StringUtil.isEmpty(text) ? actionId : text;
    }

    private static void render(TextItemPresentation presentation, @Nullable String actionId) {
        if (actionId == null) {
            return;
        }

        if (QuickList.SEPARATOR_ID.equals(actionId)) {
            presentation.withIcon(PlatformIconGroup.generalSeparatorh());
            presentation.append(KeyMapLocalize.actionSeparator());
            return;
        }

        Image icon;
        if (actionId.startsWith(QuickList.QUICK_LIST_PREFIX)) {
            icon = PlatformIconGroup.actionsQuicklist();
        }
        else {
            AnAction action = ActionManager.getInstance().getAction(actionId);
            icon = action == null ? null : action.getTemplatePresentation().getIcon();
        }
        presentation.withIcon(icon == null ? Image.empty(Image.DEFAULT_ICON_SIZE) : icon);
        presentation.append(LocalizeValue.of(getActionText(actionId)));
    }
}
