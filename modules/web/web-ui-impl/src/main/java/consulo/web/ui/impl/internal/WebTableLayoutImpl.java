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
package consulo.web.ui.impl.internal;

import com.vaadin.flow.component.HasSize;
import consulo.ui.Component;
import consulo.ui.StaticPosition;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.internal.LayoutVisualOrder;
import consulo.ui.layout.TableLayout;
import consulo.web.ui.impl.internal.base.FromVaadinComponentWrapper;
import consulo.web.ui.impl.internal.base.TargetVaadin;
import consulo.web.ui.impl.internal.base.VaadinComponentDelegate;
import org.jspecify.annotations.Nullable;
import org.vaadin.stefan.table.Table;
import org.vaadin.stefan.table.TableDataCell;
import org.vaadin.stefan.table.TableRow;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * @author VISTALL
 * @since 2020-08-25
 */
public class WebTableLayoutImpl extends VaadinComponentDelegate<WebTableLayoutImpl.Vaadin> implements TableLayout {
    public class Vaadin extends Table implements FromVaadinComponentWrapper {
        private final Map<Component, TableCell> myChildren = new LinkedHashMap<>();

        private @Nullable TableRow myFillerRow;

        public void add(Component component, TableCell cell) {
            myChildren.put(component, cell);

            com.vaadin.flow.component.Component vComponent = TargetVaadin.to(component);

            TableDataCell dataCell = validate(cell);
            // the awt layout anchors west, which is centred down the row - a label beside a taller control
            // sits level with it rather than above it
            dataCell.getStyle().set("vertical-align", "middle");

            if (cell.isFill()) {
                if (vComponent instanceof HasSize hasSize) {
                    hasSize.setWidthFull();
                }

                getStyle().set("width", "100%");
            }
            else {
                // the fill cells of a row share all of its width, and the browser would squeeze the others down to
                // their minimum - a cell that does not fill keeps its natural width, as in the awt layout
                vComponent.getElement().getStyle().set("min-width", "max-content");
            }

            dataCell.add(vComponent);

            shareRowWidth(cell.getRow());

            updateFiller();
        }

        private void shareRowWidth(int row) {
            List<TableCell> fillCells = new ArrayList<>();
            boolean naturalCells = false;
            for (TableCell cell : myChildren.values()) {
                if (cell.getRow() == row) {
                    if (cell.isFill()) {
                        fillCells.add(cell);
                    }
                    else {
                        naturalCells = true;
                    }
                }
            }

            if (fillCells.isEmpty()) {
                return;
            }

            String width = (100.0 / fillCells.size()) + "%";
            // next to cells of a natural width, a zero max width keeps the content of the fill cells from holding
            // their columns open - otherwise the row does not fit and the table runs past its parent
            String maxWidth = naturalCells ? "0" : null;
            for (TableCell cell : fillCells) {
                getRow(row).flatMap(tableRow -> tableRow.getDataCell(cell.getColumn()))
                    .ifPresent(dataCell -> dataCell.getStyle().set("width", width).set("max-width", maxWidth));
            }
        }

        private void updateFiller() {
            if (myPosition == StaticPosition.CENTER) {
                return;
            }

            TableRow filler = addRow();
            filler.addDataCell();
            filler.getStyle().set("height", "100%");

            myFillerRow = filler;
        }

        private void dropFiller() {
            TableRow filler = myFillerRow;
            if (filler != null) {
                myFillerRow = null;
                removeRows(filler);
            }
        }

        private TableDataCell validate(TableCell tableCell) {
            int rowIndex = tableCell.getRow();
            int columnIndex = tableCell.getColumn();

            int rowSize = rowIndex + 1;
            int columnSize = columnIndex + 1;

            dropFiller();

            List<TableRow> rows = getRows();
            if (rows.size() < rowSize) {
                addRows(rowSize - rows.size());
            }

            TableRow row = getRow(rowIndex).get();

            List<TableDataCell> dataCells = row.getDataCells();
            if (dataCells.size() < columnSize) {
                row.addDataCells(columnSize - dataCells.size());
            }

            return row.getDataCell(columnIndex).get();
        }

        @Override
        public @Nullable Component toUIComponent() {
            return WebTableLayoutImpl.this;
        }
    }

    private final StaticPosition myPosition;

    public WebTableLayoutImpl(StaticPosition fillOption) {
        myPosition = fillOption;
    }

    @Override
    public Vaadin createVaadinComponent() {
        return new Vaadin();
    }

    @Override
    @RequiredUIAccess
    public TableLayout add(Component component, TableCell tableCell) {
        toVaadinComponent().add(component, tableCell);
        return this;
    }

    @Override
    public void forEachChild(@RequiredUIAccess Consumer<Component> consumer) {
        List<Map.Entry<Component, TableCell>> children = new ArrayList<>(toVaadinComponent().myChildren.entrySet());
        children.sort(Map.Entry.comparingByValue(LayoutVisualOrder.TABLE_CELLS));

        for (Map.Entry<Component, TableCell> child : children) {
            consumer.accept(child.getKey());
        }
    }
}
