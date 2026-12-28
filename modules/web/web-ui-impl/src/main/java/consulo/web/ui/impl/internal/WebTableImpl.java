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
package consulo.web.ui.impl.internal;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridSingleSelectionModel;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.grid.dnd.GridDropLocation;
import com.vaadin.flow.component.grid.dnd.GridDropMode;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.data.provider.CallbackDataProvider;
import com.vaadin.flow.data.provider.Query;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.data.selection.MultiSelect;
import com.vaadin.flow.data.selection.MultiSelectionEvent;
import com.vaadin.flow.data.selection.SelectionEvent;
import com.vaadin.flow.data.selection.SingleSelectionEvent;
import consulo.localize.LocalizeValue;
import consulo.ui.DragAndDropTransferHandler;
import consulo.ui.Length;
import consulo.ui.Table;
import consulo.ui.TableColumn;
import consulo.ui.TransferHandler;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.clipboard.DataTransfer;
import consulo.ui.color.ColorValue;
import consulo.ui.event.TableClickEvent;
import consulo.ui.event.TableDoubleClickEvent;
import consulo.ui.event.TableSelectEvent;
import consulo.ui.impl.SpeedSearchSupport;
import consulo.ui.impl.table.TableDetails;
import consulo.ui.impl.table.TableRowOrder;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.FlatDataModelEvent;
import consulo.web.ui.impl.internal.base.FromVaadinComponentWrapper;
import consulo.web.ui.impl.internal.base.TargetVaadin;
import consulo.web.ui.impl.internal.base.VaadinComponentDelegate;
import consulo.web.ui.impl.internal.base.WebInputDetails;
import consulo.ui.event.details.InputDetails;
import consulo.ui.event.details.ProgrammaticInputDetails;
import consulo.web.ui.impl.internal.vaadin.WebLength;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * @author VISTALL
 * @since 2026-08-02
 */
public class WebTableImpl<Item> extends VaadinComponentDelegate<WebTableImpl<Item>.Vaadin> implements Table<Item> {
    private static final String NO_HEADER_CLASS = "web-table-no-header";

    @StyleSheet("/table/webTable.css")
    public class Vaadin extends Grid<Item> implements FromVaadinComponentWrapper {
        private List<Item> myDraggedItems = List.of();
        private DataTransfer myDragTransfer = DataTransfer.EMPTY;
        private @Nullable DragAndDropTransferHandler<Item> myDragAndDropHandler;
        private boolean myDragAndDropBound;

        /**
         * The toolkit tells the browser what may be dropped where, and only reports a drop that got past it, so the check
         * pass the handler is owed is run here right before the drop itself. The listeners stay once added and read the
         * current handler, so a handler swapped later is not answered by the old one too.
         */
        private void bindDragAndDrop(DragAndDropTransferHandler<Item> handler) {
            myDragAndDropHandler = handler;
            if (myDragAndDropBound) {
                return;
            }
            myDragAndDropBound = true;

            addDragStartListener(event -> {
                DragAndDropTransferHandler<Item> current = myDragAndDropHandler;
                if (current == null) {
                    return;
                }
                myDraggedItems = List.copyOf(event.getDraggedItems());
                DataTransfer transfer = current.createDragTransfer(WebTableImpl.this, myDraggedItems, true);
                myDragTransfer = transfer == null ? DataTransfer.EMPTY : transfer;
                getUI().ifPresent(ui -> WebDragSession.start(ui, this, myDragTransfer));
            });

            addDragEndListener(event -> {
                myDraggedItems = List.of();
                myDragTransfer = DataTransfer.EMPTY;
                getUI().ifPresent(ui -> WebDragSession.end(ui, this));
            });

            addDropListener(event -> {
                DragAndDropTransferHandler<Item> current = myDragAndDropHandler;
                Item target = event.getDropTargetItem().orElse(null);
                DragAndDropTransferHandler.DropPosition position = positionOf(event.getDropLocation());
                if (current == null || target == null || position == null) {
                    return;
                }

                DataTransfer transfer = myDraggedItems.isEmpty() ? foreignDragTransfer() : myDragTransfer;
                WebDropContext<Item> context = new WebDropContext<>(target, position, transfer, myDraggedItems, true);
                if (!current.drop(WebTableImpl.this, context)) {
                    return;
                }

                current.drop(WebTableImpl.this, context.toPerforming());
            });
        }

        private DataTransfer foreignDragTransfer() {
            UI ui = getUI().orElse(null);
            return ui == null || WebDragSession.getSource(ui) == this ? DataTransfer.EMPTY : WebDragSession.getTransfer(ui);
        }

        @Override
        public consulo.ui.@Nullable Component toUIComponent() {
            return WebTableImpl.this;
        }
    }

    private final FlatDataModel<Item> myModel;
    private final TableRowOrder<Item> myOrder;
    private final CallbackDataProvider<Item, Void> myDataProvider;
    private @Nullable Comparator<Item> mySorting;

    private @Nullable Function<Item, ColorValue> myRowBackgroundGetter;
    private final List<WebTableColumnImpl<Item, ?>> myColumns = new ArrayList<>();

    private @Nullable Function<Item, Length> myItemHeightGetter;
    private final WebSpeedSearch<Item> mySpeedSearch;
    private boolean myAllowMultipleSelect;
    private @Nullable Item mySelectionAnchor;
    private @Nullable Item myLead;
    private @Nullable TransferHandler<Item> myTransferHandler;
    private final TableDetails<Item> myDetails = new TableDetails<>();

    public WebTableImpl(FlatDataModel<Item> model) {
        myModel = model;
        myOrder = new TableRowOrder<>(model);
        myDataProvider = new CallbackDataProvider<>(this::fetch, query -> myOrder.size(), model::getId);

        Vaadin grid = toVaadinComponent();
        grid.addThemeVariants(GridVariant.NO_ROW_BORDERS, GridVariant.COLUMN_BORDERS, GridVariant.NO_BORDER);
        grid.setSelectionMode(Grid.SelectionMode.SINGLE);
        keepSingleSelectionOnClick(grid);
        grid.setDetailsVisibleOnClick(false);
        grid.setItems(myDataProvider);

        model.addListener(this::onModelChanged);

        installSelectionListener();

        grid.addItemClickListener(event -> {
            if (myAllowMultipleSelect) {
                selectClicked(event.getItem(), event.isCtrlKey() || event.isMetaKey(), event.isShiftKey());
            }
            // a click on the details under a row has no column
            if (event.getClickCount() == 1 && event.getColumn() != null) {
                getListenerDispatcher(TableClickEvent.class)
                    .onEvent(new TableClickEvent(this, event.getItem(), WebInputDetails.details(event)));
            }
        });

        grid.addItemDoubleClickListener(event ->
            getListenerDispatcher(TableDoubleClickEvent.class)
                .onEvent(new TableDoubleClickEvent(this, event.getItem(), WebInputDetails.details(event))));

        mySpeedSearch = new WebSpeedSearch<>(grid.getElement(), false, this::rows, this::leadItem, this::moveLead);

        WebGridNavigation.install(grid, WebGridNavigation.TABLE_KEYS, this::navigate);

        installSelectOnRightClick(grid);
    }

    /**
     * Like the trees: the row under a right click becomes the selection before the context menu event, which is what a
     * {@link consulo.ui.event.ContextMenuEvent} listener reads its row from. The vaadin grid selects on the left button
     * only; a right click on a row already selected keeps a multiple selection as it is.
     */
    private void installSelectOnRightClick(Vaadin grid) {
        // the rows live in the shadow dom of the grid, the cell contents are slotted light dom - only the composed path
        // crosses that boundary
        String rowIndex = "(event.composedPath().find(node => node.localName === 'tr') || {}).index";

        grid.getElement()
            .addEventListener("mousedown", event -> {
                int index = event.getEventData().path(rowIndex).asInt(-1);
                if (index < 0 || index >= myOrder.size()) {
                    return;
                }
                Item item = myOrder.fetch(index, 1).get(0);
                if (!isSelected(item)) {
                    select(item);
                }
            })
            .addEventData(rowIndex)
            .setFilter("event.button === 2");
    }

    private List<Item> rows() {
        return myOrder.fetch(0, myOrder.size());
    }

    /** The cursor row takes the focus, or the first one - the grid itself takes none. */
    @Override
    public void focus() {
        WebGridNavigation.focusGrid(toVaadinComponent(), leadItem());
    }

    private @Nullable Item leadItem() {
        Item lead = myLead;
        if (lead != null && isSelected(lead)) {
            return lead;
        }

        Item anchor = mySelectionAnchor;
        if (myAllowMultipleSelect && anchor != null && isSelected(anchor)) {
            return anchor;
        }
        return getSelectedItem();
    }

    @RequiredUIAccess
    private void moveLead(Item item) {
        if (myAllowMultipleSelect) {
            selectClicked(item, false, false);
        }
        else {
            select(item);
        }
        reveal(item);
    }

    @RequiredUIAccess
    private void reveal(Item item) {
        myLead = item;
        scrollTo(item);
        WebGridNavigation.focusRow(toVaadinComponent(), item);
    }

    @RequiredUIAccess
    private void navigate(String key, boolean shift, int page) {
        List<Item> rows = rows();
        int target = WebGridNavigation.targetIndex(key, SpeedSearchSupport.indexOf(rows, leadItem()), rows.size(), page);
        if (target < 0) {
            return;
        }

        Item item = rows.get(target);
        if (shift && myAllowMultipleSelect) {
            selectClicked(item, false, true);
            reveal(item);
        }
        else {
            moveLead(item);
        }
    }

    private Stream<Item> fetch(Query<Item, Void> query) {
        Comparator<Item> sorting = query.getInMemorySorting();
        if (sorting != mySorting) {
            mySorting = sorting;
            myOrder.sort(sorting);
        }
        return myOrder.fetch(query.getOffset(), query.getLimit()).stream();
    }

    private void onModelChanged(FlatDataModelEvent event) {
        myOrder.modelChanged();

        for (Item item : myDetails.getItems()) {
            if (myModel.indexOf(item) < 0) {
                myDetails.hide(item);
                toVaadinComponent().setDetailsVisible(item, false);
            }
        }

        // the vaadin grid keeps a removed item selected
        for (Item item : List.copyOf(toVaadinComponent().getSelectedItems())) {
            if (myModel.indexOf(item) < 0) {
                toVaadinComponent().deselect(item);
            }
        }

        if (event.getType() == FlatDataModelEvent.Type.UPDATED && !myOrder.isSorted()) {
            int size = myModel.getSize();
            for (int i = Math.max(0, event.getFromIndex()); i <= event.getToIndex() && i < size; i++) {
                myDataProvider.refreshItem(myModel.get(i));
            }
            return;
        }

        myDataProvider.refreshAll();
    }

    private void selectClicked(Item item, boolean toggle, boolean range) {
        myLead = item;
        MultiSelect<Grid<Item>, Item> selection = toVaadinComponent().asMultiSelect();
        Set<Item> selected = selection.getSelectedItems();

        Item anchor = mySelectionAnchor;
        if (range && anchor != null) {
            Set<Item> rangeItems = rangeOf(anchor, item);
            Set<Item> removed = new HashSet<>(selected);
            if (toggle) {
                removed.clear();
            }
            else {
                removed.removeAll(rangeItems);
            }
            selection.updateSelection(rangeItems, removed);
            return;
        }

        mySelectionAnchor = item;
        if (toggle) {
            if (selected.contains(item)) {
                selection.deselect(item);
            }
            else {
                selection.select(item);
            }
            return;
        }

        Set<Item> removed = new HashSet<>(selected);
        removed.remove(item);
        selection.updateSelection(Set.of(item), removed);
    }

    private Set<Item> rangeOf(Item from, Item to) {
        int fromRow = myOrder.rowOf(from);
        int toRow = myOrder.rowOf(to);
        if (fromRow < 0 || toRow < 0) {
            return Set.of(to);
        }

        int first = Math.min(fromRow, toRow);
        int last = Math.max(fromRow, toRow);
        return new LinkedHashSet<>(myOrder.fetch(first, last - first + 1));
    }

    private void installSelectionListener() {
        Vaadin grid = toVaadinComponent();
        grid.addSelectionListener(event -> {
            List<Item> selected = new ArrayList<>(event.getAllSelectedItems());

            // a ComponentRenderer is not re-run on selection change, so the rows entering and leaving
            // the selection are refreshed by hand to keep RenderItem#isSelected honest
            for (Item changed : changedSelection(event)) {
                myDataProvider.refreshItem(changed);
            }

            // a selection the browser made comes from a click on a row - the keys select on the server
            InputDetails inputDetails = event.isFromClient()
                ? WebInputDetails.mouse(0, 0, 0, 0, 0, false, false, false, false)
                : ProgrammaticInputDetails.INSTANCE;
            getListenerDispatcher(TableSelectEvent.class).onEvent(new TableSelectEvent(this, selected, inputDetails));
        });
    }

    /**
     * A click on the selected row keeps it selected, as in the desktop tables - the grid would clear the selection.
     */
    private static void keepSingleSelectionOnClick(Grid<?> grid) {
        if (grid.getSelectionModel() instanceof GridSingleSelectionModel<?> single) {
            single.setDeselectAllowed(false);
        }
    }

    private Set<Item> changedSelection(SelectionEvent<Grid<Item>, Item> event) {
        Set<Item> changed = new LinkedHashSet<>();
        if (event instanceof MultiSelectionEvent<Grid<Item>, Item> multi) {
            changed.addAll(multi.getAddedSelection());
            changed.addAll(multi.getRemovedSelection());
        }
        else if (event instanceof SingleSelectionEvent<Grid<Item>, Item> single) {
            if (single.getOldValue() != null) {
                changed.add(single.getOldValue());
            }
            if (single.getValue() != null) {
                changed.add(single.getValue());
            }
        }
        return changed;
    }

    @Override
    public Vaadin createVaadinComponent() {
        return new Vaadin();
    }

    boolean isSelected(@Nullable Item item) {
        return item != null && toVaadinComponent().getSelectedItems().contains(item);
    }

    void applyItemHeight(com.vaadin.flow.component.Component component, @Nullable Item item) {
        if (myItemHeightGetter != null && item != null) {
            component.getElement().getStyle().set("height", WebLength.toCss(myItemHeightGetter.apply(item)));
        }
    }

    /**
     * The grid itself already turns a drop below the last row into one below that row, and reports an empty location
     * only for a grid with no rows - which has nothing to name as the target.
     */
    private static DragAndDropTransferHandler.@Nullable DropPosition positionOf(GridDropLocation location) {
        return switch (location) {
            case ON_TOP -> DragAndDropTransferHandler.DropPosition.INTO;
            case ABOVE -> DragAndDropTransferHandler.DropPosition.ABOVE;
            case BELOW -> DragAndDropTransferHandler.DropPosition.BELOW;
            case EMPTY -> null;
        };
    }

    @Override
    public void setTransferHandler(@Nullable TransferHandler<Item> handler) {
        myTransferHandler = handler;

        Vaadin grid = toVaadinComponent();
        if (!(handler instanceof DragAndDropTransferHandler<Item> dragAndDrop)) {
            grid.myDragAndDropHandler = null;
            grid.setRowsDraggable(false);
            grid.setDropMode(null);
            return;
        }

        grid.setRowsDraggable(true);
        grid.setDragDataGenerator(WebDragSession.DRAG_TYPE, row -> "");
        grid.setDropMode(GridDropMode.ON_TOP_OR_BETWEEN);
        grid.bindDragAndDrop(dragAndDrop);
    }

    @Override
    public @Nullable TransferHandler<Item> getTransferHandler() {
        return myTransferHandler;
    }

    @Override
    public FlatDataModel<Item> getDataModel() {
        return myModel;
    }

    @Override
    public void setRowBackgroundGetter(@Nullable Function<Item, ColorValue> getter) {
        myRowBackgroundGetter = getter;
    }

    /**
     * Read by the columns while they render - the band is one rule over the row, not a copy per column.
     */
    @Nullable
    ColorValue getRowBackground(Item item) {
        Function<Item, ColorValue> getter = myRowBackgroundGetter;
        return getter == null ? null : getter.apply(item);
    }

    @Override
    public <Value> TableColumn<Item, Value> addColumn(LocalizeValue header, Function<Item, Value> valueProvider) {
        WebTableColumnImpl<Item, Value> column = new WebTableColumnImpl<>(this, valueProvider);
        myColumns.add(column);
        column.setHeader(header);
        return column;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public List<TableColumn<Item, ?>> getColumns() {
        return List.copyOf((List) myColumns);
    }

    @Override
    public void setAllowMultipleSelect(boolean allow) {
        if (myAllowMultipleSelect == allow) {
            return;
        }

        myAllowMultipleSelect = allow;

        Vaadin grid = toVaadinComponent();
        grid.setSelectionMode(allow ? Grid.SelectionMode.MULTI : Grid.SelectionMode.SINGLE);
        if (allow) {
            WebGridSelectionColumn.hide(grid);
        }
        else {
            keepSingleSelectionOnClick(grid);
        }

        installSelectionListener();
    }

    @Override
    public @Nullable Item getSelectedItem() {
        return toVaadinComponent().getSelectedItems().stream().findFirst().orElse(null);
    }

    @Override
    public List<Item> getSelectedItems() {
        return new ArrayList<>(toVaadinComponent().getSelectedItems());
    }

    @RequiredUIAccess
    @Override
    public void select(Item item) {
        mySelectionAnchor = item;
        toVaadinComponent().select(item);
    }

    @RequiredUIAccess
    @Override
    public void selectItems(List<? extends Item> items) {
        Vaadin grid = toVaadinComponent();
        if (!myAllowMultipleSelect || items.isEmpty()) {
            deselectAll();
            if (!items.isEmpty()) {
                select(items.getFirst());
            }
            return;
        }

        mySelectionAnchor = items.getFirst();
        grid.asMultiSelect().setValue(new LinkedHashSet<>(items));
    }

    @RequiredUIAccess
    @Override
    public void deselectAll() {
        mySelectionAnchor = null;
        toVaadinComponent().deselectAll();
    }

    @Override
    public void setShowHeader(boolean show) {
        // vaadin has no api for this, so a modifier class drives a rule over the header part
        if (show) {
            toVaadinComponent().removeClassName(NO_HEADER_CLASS);
        }
        else {
            toVaadinComponent().addClassName(NO_HEADER_CLASS);
        }
    }

    @RequiredUIAccess
    @Override
    public void scrollTo(Item item) {
        int row = myOrder.rowOf(item);
        if (row >= 0) {
            toVaadinComponent().scrollToIndex(row);
        }
    }

    @Override
    public void setDetailsRenderer(@Nullable Function<Item, consulo.ui.Component> renderer) {
        Vaadin grid = toVaadinComponent();
        for (Item item : myDetails.getItems()) {
            grid.setDetailsVisible(item, false);
        }
        myDetails.setRenderer(renderer);
        grid.setItemDetailsRenderer(renderer == null ? null : new ComponentRenderer<>(this::renderDetails, (old, item) -> renderDetails(item)));
    }

    private com.vaadin.flow.component.Component renderDetails(Item item) {
        consulo.ui.Component details = myDetails.get(item);
        return details == null ? new Div() : TargetVaadin.to(details);
    }

    @RequiredUIAccess
    @Override
    public void setDetailsVisible(Item item, boolean visible) {
        if (visible) {
            if (myDetails.show(item) == null) {
                return;
            }
        }
        else if (myDetails.hide(item) == null) {
            return;
        }
        toVaadinComponent().setDetailsVisible(item, visible);
    }

    @Override
    public boolean isDetailsVisible(Item item) {
        return myDetails.isShown(item);
    }

    @Override
    public void setSpeedSearchConverter(@Nullable Function<Item, String> converter) {
        mySpeedSearch.setConverter(converter);
    }

    @Override
    public @Nullable String getSpeedSearchText() {
        return mySpeedSearch.getText();
    }

    @Override
    public void setItemHeightGetter(@Nullable Function<Item, Length> getter) {
        myItemHeightGetter = getter;
        myDataProvider.refreshAll();
    }
}
