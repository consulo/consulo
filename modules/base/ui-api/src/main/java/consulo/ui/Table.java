/*
 * Copyright 2013-2020 consulo.io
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
package consulo.ui;

import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ComponentEventListener;
import consulo.ui.event.TableClickEvent;
import consulo.ui.event.TableDoubleClickEvent;
import consulo.ui.event.TableSelectEvent;
import consulo.ui.internal.UIInternal;
import consulo.ui.color.ColorValue;
import consulo.ui.model.FlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * Table without scrollable layout parent header cannot be painted.
 * <p/>
 * Given a {@link DragAndDropTransferHandler}, its rows can be dragged. A drag carries the selected rows, and a drop lands
 * above ({@link DragAndDropTransferHandler.DropPosition#ABOVE}), on ({@link DragAndDropTransferHandler.DropPosition#INTO})
 * or below ({@link DragAndDropTransferHandler.DropPosition#BELOW}) the row it is made on; a drop past the last row lands
 * below it. An empty table has no row to name as the target, so it refuses drops.
 *
 * @author VISTALL
 * @since 2020-09-15
 */
public interface Table<Item> extends Component, HasFocus, HasSpeedSearch<Item>, HasItemSize<Item>, HasTransferHandler<Item> {
    static <Item> Table<Item> create(FlatDataModel<Item> model) {
        return UIInternal.get()._Table_create(model);
    }

    FlatDataModel<Item> getDataModel();

    /**
     * Columns belong to the table, so a column is always an object the table itself made.
     */
    <Value> TableColumn<Item, Value> addColumn(LocalizeValue header, Function<Item, Value> valueProvider);

    List<TableColumn<Item, ?>> getColumns();

    /**
     * Whether several items can be selected at once. Off by default, where selecting an item replaces the selection.
     */
    void setAllowMultipleSelect(boolean allow);

    @Nullable
    Item getSelectedItem();

    List<Item> getSelectedItems();

    @RequiredUIAccess
    void select(Item item);

    /**
     * Selects these items and no others. The ones which are not in the model are left out.
     */
    @RequiredUIAccess
    void selectItems(List<? extends Item> items);

    @RequiredUIAccess
    void deselectAll();

    /**
     * Applies and closes the open cell editor, if any. To be called before the rows are changed, as the text in the
     * editor is lost with its row. Nothing to do where a cell applies its value while it is edited.
     */
    @RequiredUIAccess
    default void stopEditing() {
    }

    void setShowHeader(boolean show);

    /**
     * The fill of a row as a whole, behind every column - the band an unregistered or otherwise set apart row
     * carries. {@code null}, and a {@code null} answer from the getter, leave the row on the host default.
     * A frontend with nowhere to put a row band ignores it rather than failing.
     */
    void setRowBackgroundGetter(@Nullable Function<Item, ColorValue> getter);

    @RequiredUIAccess
    void scrollTo(Item item);

    /**
     * Details of an item are a component across the whole width of the table, shown under the row of the item while
     * they are visible. The renderer runs when the details of an item are shown, and the component it gave is kept
     * until they are hidden or the item leaves the model. {@code null} hides the details of every item.
     */
    void setDetailsRenderer(@Nullable Function<Item, Component> renderer);

    @RequiredUIAccess
    void setDetailsVisible(Item item, boolean visible);

    boolean isDetailsVisible(Item item);

    @SuppressWarnings({"unchecked", "rawtypes"})
    default Disposable addSelectListener(ComponentEventListener<Table<Item>, TableSelectEvent<Item>> listener) {
        return addListener((Class) TableSelectEvent.class, listener);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    default Disposable addRowClickListener(ComponentEventListener<Table<Item>, TableClickEvent<Item>> listener) {
        return addListener((Class) TableClickEvent.class, listener);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    default Disposable addDoubleClickListener(ComponentEventListener<Table<Item>, TableDoubleClickEvent<Item>> listener) {
        return addListener((Class) TableDoubleClickEvent.class, listener);
    }
}
