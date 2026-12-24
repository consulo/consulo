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
package consulo.language.editor.refactoring.changeSignature;

import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.HasFocus;
import consulo.ui.Table;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.TableSelectEvent;
import consulo.ui.event.details.MouseInputDetails;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilder;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A list of items the user adds, removes and reorders, shown as the one-line rows of a table. The selected row shows
 * the {@link ParameterRowEditor} of its item under it; a click on the row of the open editor hides it.
 * <p/>
 * {@link #getItems()} is a snapshot, so it may be read from any thread.
 *
 * @author VISTALL
 * @since 2026-12-24
 */
public abstract class RowEditorTable<Item> {
    private final Project myProject;
    private final String myId;

    private volatile List<Item> myItems = List.of();

    private @Nullable Table<Item> myTable;
    private @Nullable MutableFlatDataModel<Item> myModel;
    private @Nullable Item myEditedItem;
    private @Nullable Item myOpenedByMouse;
    private @Nullable ParameterRowEditor myRowEditor;

    /**
     * @param id the id of the table component
     */
    protected RowEditorTable(Project project, String id) {
        myProject = project;
        myId = id;
    }

    /**
     * @return the item of the row the Add action appends
     */
    @RequiredUIAccess
    protected abstract Item createItem();

    @RequiredUIAccess
    protected abstract ParameterRowEditor createRowEditor(Item item);

    /**
     * The one-line text of the row of an item.
     */
    @RequiredUIAccess
    protected abstract LocalizeValue getRowPresentation(Item item);

    /**
     * Called after the user added, removed or moved a row, and after a field of the open editor changed and was
     * committed into its item.
     */
    @RequiredUIAccess
    protected abstract void changed();

    /**
     * Called once the table is created, before its toolbar is.
     */
    @RequiredUIAccess
    protected void customizeTable(Table<Item> table) {
    }

    public List<Item> getItems() {
        return myItems;
    }

    /**
     * Replaces the rows; {@link #changed()} is not called. Needs the UI thread once the component is created.
     */
    public void setItems(List<? extends Item> items) {
        List<Item> newItems = List.copyOf(items);
        myItems = newItems;

        MutableFlatDataModel<Item> model = myModel;
        if (model != null) {
            closeRowEditor();
            model.replaceAll(newItems);
        }
    }

    /**
     * @return {@code null} until {@link #createComponent(AnAction...)}
     */
    public @Nullable Table<Item> getTable() {
        return myTable;
    }

    /**
     * @return the item of the open editor
     */
    public @Nullable Item getEditedItem() {
        return myEditedItem;
    }

    /**
     * @param extraActions go to the toolbar after Add, Remove, Up and Down
     * @return the table with its toolbar
     */
    @RequiredUIAccess
    public Component createComponent(AnAction... extraActions) {
        MutableFlatDataModel<Item> model = FlatDataModel.of(myItems);
        myModel = model;

        Table<Item> table = Table.create(model);
        table.setId(myId);
        table.setShowHeader(false);
        table.addColumn(LocalizeValue.empty(), item -> item).setRenderer((presentation, renderItem) -> {
            Item item = renderItem.getValue();
            if (item != null) {
                presentation.append(getRowPresentation(item));
            }
        });
        table.setDetailsRenderer(this::createRowEditorComponent);
        table.addSelectListener(this::onRowSelected);
        table.addRowClickListener(event -> onRowClicked(event.getValue()));
        myTable = table;

        customizeTable(table);

        ToolbarDecoratorBuilder<Item> builder = myProject.getApplication()
            .getInstance(ToolbarDecoratorBuilderFactory.class)
            .create(table)
            .addOrReplaceAction(new RowAddAction())
            .addOrReplaceAction(new RowRemoveAction())
            .addOrReplaceAction(new RowUpAction())
            .addOrReplaceAction(new RowDownAction())
            .disableAction(EditAction.class);
        for (AnAction action : extraActions) {
            builder.addExtraAction(action);
        }
        return builder.build();
    }

    /**
     * Copies the fields of the open editor into its item.
     */
    @RequiredUIAccess
    public void commitRowEditor() {
        ParameterRowEditor editor = myRowEditor;
        if (editor != null) {
            editor.commit();
        }
    }

    /**
     * Commits and hides the open editor.
     */
    @RequiredUIAccess
    public void closeRowEditor() {
        Item item = myEditedItem;
        ParameterRowEditor editor = myRowEditor;
        myEditedItem = null;
        myRowEditor = null;
        if (editor != null) {
            editor.commit();
        }

        Table<Item> table = myTable;
        MutableFlatDataModel<Item> model = myModel;
        if (item != null && table != null) {
            table.setDetailsVisible(item, false);
            if (model != null && model.indexOf(item) >= 0) {
                model.update(item);
            }
        }
    }

    /**
     * Renders again every row but the one of the open editor.
     */
    @RequiredUIAccess
    public void refreshRows() {
        MutableFlatDataModel<Item> model = myModel;
        if (model == null) {
            return;
        }
        for (Item item : myItems) {
            if (item != myEditedItem) {
                model.update(item);
            }
        }
    }

    @RequiredUIAccess
    private Component createRowEditorComponent(Item item) {
        ParameterRowEditor editor = createRowEditor(item);
        editor.addChangeListener(() -> {
            editor.commit();
            changed();
        });
        myRowEditor = editor;
        myEditedItem = item;
        return editor.getComponent();
    }

    @RequiredUIAccess
    private void onRowSelected(TableSelectEvent<Item> event) {
        Item item = event.getValue();
        boolean opened = item != null && myEditedItem != item;
        showRowEditor(item);
        // the click of this selection comes next - it must not hide what it has just opened
        myOpenedByMouse = opened && event.getInputDetails() instanceof MouseInputDetails ? item : null;
    }

    /**
     * A click on a row opens its editor, a click on the row of the open editor hides it.
     */
    @RequiredUIAccess
    private void onRowClicked(@Nullable Item item) {
        Item openedByMouse = myOpenedByMouse;
        myOpenedByMouse = null;
        if (item == null || item == openedByMouse) {
            return;
        }

        if (myEditedItem == item) {
            closeRowEditor();
        }
        else {
            showRowEditor(item);
        }
    }

    @RequiredUIAccess
    private void showRowEditor(@Nullable Item item) {
        Table<Item> table = myTable;
        if (table == null || myEditedItem == item) {
            return;
        }

        closeRowEditor();
        if (item != null) {
            myEditedItem = item;
            table.setDetailsVisible(item, true);
        }
    }

    @RequiredUIAccess
    private void focusRowEditor(Item item) {
        ParameterRowEditor editor = myRowEditor;
        if (editor != null && myEditedItem == item) {
            HasFocus component = editor.getPreferredFocusedComponent();
            if (component != null) {
                component.focus();
            }
        }
    }

    @RequiredUIAccess
    private void moveItem(Item item, int delta) {
        MutableFlatDataModel<Item> model = myModel;
        Table<Item> table = myTable;
        List<Item> items = new ArrayList<>(myItems);
        int index = items.indexOf(item);
        int newIndex = index + delta;
        if (model == null || table == null || index < 0 || newIndex < 0 || newIndex >= items.size()) {
            return;
        }

        closeRowEditor();
        items.remove(index);
        items.add(newIndex, item);
        myItems = List.copyOf(items);
        model.replaceAll(items);
        table.select(item);
        showRowEditor(item);
        changed();
    }

    private final class RowAddAction extends AddAction<Item> {
        @Override
        @RequiredUIAccess
        protected void doAdd(AnActionEvent e) {
            MutableFlatDataModel<Item> model = myModel;
            Table<Item> table = myTable;
            if (model == null || table == null) {
                return;
            }

            closeRowEditor();
            Item item = createItem();
            List<Item> items = new ArrayList<>(myItems);
            items.add(item);
            myItems = List.copyOf(items);
            model.add(item);
            table.select(item);
            showRowEditor(item);
            focusRowEditor(item);
            changed();
        }
    }

    private final class RowRemoveAction extends RemoveAction<Item> {
        @Override
        @RequiredUIAccess
        protected void doRemove(Item value, AnActionEvent e) {
            MutableFlatDataModel<Item> model = myModel;
            Table<Item> table = myTable;
            if (model == null || table == null) {
                return;
            }

            List<Item> items = new ArrayList<>(myItems);
            int index = items.indexOf(value);
            if (index < 0) {
                return;
            }

            closeRowEditor();
            items.remove(index);
            myItems = List.copyOf(items);
            model.remove(value);
            if (!items.isEmpty()) {
                Item next = items.get(Math.min(index, items.size() - 1));
                table.select(next);
                showRowEditor(next);
            }
            changed();
        }
    }

    private final class RowUpAction extends UpMoveAction<Item> {
        @Override
        @RequiredUIAccess
        protected void doUp(Item value, AnActionEvent e) {
            moveItem(value, -1);
        }
    }

    private final class RowDownAction extends DownMoveAction<Item> {
        @Override
        @RequiredUIAccess
        protected void doDown(Item value, AnActionEvent e) {
            moveItem(value, 1);
        }
    }
}
