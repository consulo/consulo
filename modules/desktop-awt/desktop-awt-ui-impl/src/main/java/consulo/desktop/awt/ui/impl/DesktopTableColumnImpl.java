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
package consulo.desktop.awt.ui.impl;

import consulo.localize.LocalizeValue;
import consulo.ui.*;
import consulo.ui.ex.awt.AbstractTableCellEditor;
import consulo.ui.ex.awt.ColoredTableCellRenderer;
import consulo.ui.ex.awt.ColumnInfo;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.font.Font;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.plaf.basic.ComboPopup;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import java.awt.*;

import java.util.Comparator;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * The column is its own spec - it answers name, width and comparator from its own fields, so it is
 * usable before the swing table exists.
 *
 * @author VISTALL
 * @since 2020-09-15
 */
public class DesktopTableColumnImpl<Item, Value> extends ColumnInfo<Item, Value> implements TableColumn<Item, Value> {
    private final Function<Item, @Nullable ColorValue> myRowBackground;
    private final Function<Item, Value> myValueProvider;

    private TableItemRenderer<Item, Value> myRenderer = TableItemRenderer.of(TextItemRenderer.defaultRenderer());

    /**
     * A table asks for a renderer per row, so the bridge is held here instead of being built per call - a
     * reusable render can only keep its component while the bridge outlives a single paint.
     */
    private @Nullable DesktopComponentItemTableCellRenderer<Value> myComponentRenderer;

    private @Nullable Comparator<Value> myComparator;
    private @Nullable TableItemEditor<Item, Value> myEditor;

    private int myWidth = -1;
    private boolean myResizable = true;
    private HorizontalAlignment myAlignment = HorizontalAlignment.LEFT;

    private @Nullable UnaryOperator<Font> myFontBuilder;
    private java.awt.@Nullable Font myBaseFont;
    private java.awt.@Nullable Font myBuiltFont;

    private @Nullable Runnable myChangeListener;

    public DesktopTableColumnImpl(Function<Item, @Nullable ColorValue> rowBackground,
                                  LocalizeValue header,
                                  Function<Item, Value> valueProvider) {
        super(header);
        myRowBackground = rowBackground;
        myValueProvider = valueProvider;
    }

    void setChangeListener(@Nullable Runnable listener) {
        myChangeListener = listener;
    }

    private void fireChanged() {
        Runnable listener = myChangeListener;
        if (listener != null) {
            listener.run();
        }
    }

    @Override
    public @Nullable Value valueOf(Item item) {
        return myValueProvider.apply(item);
    }

    @Override
    public TableColumn<Item, Value> setHeader(LocalizeValue header) {
        setName(header);
        fireChanged();
        return this;
    }

    @Override
    public TableColumn<Item, Value> setRenderer(TextItemRenderer<Value> renderer) {
        myRenderer = TableItemRenderer.of(renderer);
        myComponentRenderer = null;
        fireChanged();
        return this;
    }

    @Override
    public TableColumn<Item, Value> setRenderer(TableItemRenderer<Item, Value> renderer) {
        myRenderer = renderer;
        myComponentRenderer = null;
        fireChanged();
        return this;
    }

    @Override
    public TableColumn<Item, Value> setRenderer(ComponentItemRenderer<Value> renderer) {
        myComponentRenderer = new DesktopComponentItemTableCellRenderer<>(renderer);
        fireChanged();
        return this;
    }

    @Override
    public TableColumn<Item, Value> setWidth(int pixels) {
        myWidth = pixels;
        fireChanged();
        return this;
    }

    @Override
    public TableColumn<Item, Value> setResizable(boolean resizable) {
        myResizable = resizable;
        fireChanged();
        return this;
    }

    @Override
    public TableColumn<Item, Value> setHorizontalAlignment(HorizontalAlignment alignment) {
        myAlignment = alignment;
        fireChanged();
        return this;
    }

    @Override
    public TableColumn<Item, Value> setFontBuilder(@Nullable UnaryOperator<Font> builder) {
        myFontBuilder = builder;
        myBaseFont = null;
        myBuiltFont = null;
        fireChanged();
        return this;
    }

    private java.awt.@Nullable Font builtFont(java.awt.@Nullable Font baseFont) {
        UnaryOperator<Font> builder = myFontBuilder;
        if (builder == null || baseFont == null) {
            return null;
        }
        if (!baseFont.equals(myBaseFont)) {
            myBuiltFont = TargetAWT.to(builder.apply(new DesktopFontImpl(baseFont)));
            myBaseFont = baseFont;
        }
        return myBuiltFont;
    }

    @Override
    public TableColumn<Item, Value> setSortable(@Nullable Comparator<Value> comparator) {
        myComparator = comparator;
        fireChanged();
        return this;
    }

    @Override
    public TableColumn<Item, Value> setEditor(@Nullable TableItemEditor<Item, Value> editor) {
        myEditor = editor;
        fireChanged();
        return this;
    }

    public boolean isResizable() {
        return myResizable;
    }

    @Override
    public int getWidth(JTable table) {
        return myWidth;
    }

    @Nullable
    Comparator<Value> getValueComparator() {
        return myComparator;
    }

    @Override
    public @Nullable Comparator<Item> getComparator() {
        Comparator<Value> comparator = myComparator;
        if (comparator == null) {
            return null;
        }
        return Comparator.comparing(this::valueOf, Comparator.nullsFirst(comparator));
    }

    @Override
    public @Nullable TableCellRenderer getRenderer(Item item) {
        if (myComponentRenderer != null) {
            return myComponentRenderer;
        }

        SimpleReference<DesktopTextItemPresentationImpl> rendered = SimpleReference.create();

        ColoredTableCellRenderer renderer = new ColoredTableCellRenderer() {
            @Override
            protected void customizeCellRenderer(JTable table, @Nullable Object value, boolean selected, boolean hasFocus, int row, int column) {
                setTextAlign(toSwingAlignment(myAlignment));

                java.awt.Font font = builtFont(table.getFont());
                if (font != null) {
                    setFont(font);
                }

                // the band belongs to the row, so it is painted under every column - a selected row keeps the
                // selection fill, which is the one the user is actually looking for
                if (!selected) {
                    ColorValue rowBackground = myRowBackground.apply(item);
                    if (rowBackground != null) {
                        setBackground(TargetAWT.to(rowBackground));
                    }
                }

                DesktopTextItemPresentationImpl presentation = new DesktopTextItemPresentationImpl(this);
                rendered.set(presentation);
                myRenderer.render(presentation, RenderItem.of(typedValue(value), selected), item);
            }

            @Override
            protected boolean shouldPaintBackground() {
                return isOpaque();
            }
        };

        return (table, value, selected, hasFocus, row, column) -> {
            rendered.set(null);

            java.awt.Component component = renderer.getTableCellRendererComponent(table, value, selected, hasFocus, row, column);

            DesktopTextItemPresentationImpl presentation = rendered.get();
            if (presentation == null || !presentation.hasSuffix()) {
                return component;
            }

            Color background = renderer.isBackgroundSet() ? renderer.getBackground() : table.getBackground();
            return new DesktopSuffixCellRendererPanel().compose(
                renderer,
                background,
                presentation,
                selected ? table.getSelectionForeground() : null
            );
        };
    }

    @Override
    public boolean isCellEditable(Item item) {
        return myEditor != null && myEditor.isEditable(item);
    }

    @Override
    public @Nullable TableCellEditor getEditor(Item item) {
        TableItemEditor<Item, Value> editor = myEditor;
        if (editor == null) {
            return null;
        }

        return new AbstractTableCellEditor() {
            private ValueComponent<Value> myValueComponent;

            @Override
            public java.awt.Component getTableCellEditorComponent(JTable table, Object value, boolean isSelected, int row, int column) {
                myValueComponent = editor.createComponent(item);
                myValueComponent.setValue(typedValue(value), false);

                java.awt.Component awtComponent = TargetAWT.to(myValueComponent);

                // the editor sits in the row it edits, so it is painted like one - a widget left on its own
                // look and feel fill would otherwise flash a box of a different color the moment editing starts
                DesktopComponentItemRendererBase.applyRowColors(
                    awtComponent,
                    isSelected ? table.getSelectionBackground() : table.getBackground(),
                    isSelected ? table.getSelectionForeground() : table.getForeground()
                );

                // a button carries its whole value in the click, so there is nothing further to type and
                // waiting for focus to leave would only lose the change
                if (awtComponent instanceof AbstractButton) {
                    myValueComponent.addValueListener(event -> stopCellEditing());
                }
                else if (awtComponent instanceof JComboBox<?> comboBox) {
                    // the text of an editable one is typed on after something was chosen
                    if (!comboBox.isEditable()) {
                        stopWithPopup(comboBox);
                    }
                    else {
                        commitWithPopup(comboBox, table);
                        if (comboBox.getEditor().getEditorComponent() instanceof JTextField textField) {
                            textField.addActionListener(event -> {
                                chooseHighlighted(comboBox);
                                stopCellEditing();
                            });
                        }
                    }
                }
                // a text field commits on enter, as the text field of DefaultCellEditor does
                else if (awtComponent instanceof JTextField textField) {
                    textField.addActionListener(event -> stopCellEditing());
                }

                return awtComponent;
            }

            /**
             * The arrow keys and the speed search move the selection while the popup is open, the value is chosen when it closes.
             */
            private void stopWithPopup(JComboBox<?> comboBox) {
                myValueComponent.addValueListener(event -> {
                    if (!comboBox.isPopupVisible()) {
                        stopCellEditing();
                    }
                });
                comboBox.addPopupMenuListener(new PopupMenuListener() {
                    private boolean myCanceled;

                    @Override
                    public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                        myCanceled = false;
                    }

                    @Override
                    public void popupMenuCanceled(PopupMenuEvent e) {
                        myCanceled = true;
                    }

                    @Override
                    public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                        // it is told before the popup is closed, and before the cancel
                        SwingUtilities.invokeLater(() -> {
                            if (myCanceled) {
                                cancelCellEditing();
                            }
                            else {
                                stopCellEditing();
                            }
                        });
                    }
                });
            }

            /**
             * What was chosen in the popup is applied at once, but the editor stays open.
             */
            private void commitWithPopup(JComboBox<?> comboBox, JTable table) {
                comboBox.addPopupMenuListener(new PopupMenuListener() {
                    private boolean myCanceled;
                    private @Nullable Value myOldValue;

                    @Override
                    public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                        myCanceled = false;
                        myOldValue = myValueComponent.getValue();
                    }

                    @Override
                    public void popupMenuCanceled(PopupMenuEvent e) {
                        myCanceled = true;
                    }

                    @Override
                    public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                        // it is told before the value is set, and before the cancel
                        SwingUtilities.invokeLater(() -> {
                            Value value = myValueComponent.getValue();
                            if (!myCanceled && isEditorOf(table) && !Objects.equals(myOldValue, value)) {
                                DesktopTableColumnImpl.this.setValue(item, value);
                            }
                        });
                    }
                });
            }

            /**
             * In a table the arrow keys only move the selection of the open popup, the text is not changed by them.
             */
            private void chooseHighlighted(JComboBox<?> comboBox) {
                if (!comboBox.isPopupVisible() || !(comboBox instanceof consulo.ui.ex.awt.ComboBox<?> box)) {
                    return;
                }

                ComboPopup popup = box.getPopup();
                Object highlighted = popup == null ? null : popup.getList().getSelectedValue();
                if (highlighted != null && !highlighted.equals(comboBox.getSelectedItem())) {
                    comboBox.setSelectedItem(highlighted);
                }
            }

            private boolean isEditorOf(JTable table) {
                return table.getCellEditor() == this;
            }

            @Override
            public Object getCellEditorValue() {
                return myValueComponent == null ? null : myValueComponent.getValue();
            }
        };
    }

    @Override
    @SuppressWarnings("unchecked")
    public void setValue(Item item, Value value) {
        if (myEditor != null) {
            myEditor.commit(item, value);
        }
    }

    @SuppressWarnings("unchecked")
    private static <V> @Nullable V typedValue(@Nullable Object value) {
        return (V) value;
    }

    private static int toSwingAlignment(HorizontalAlignment alignment) {
        return switch (alignment) {
            case LEFT -> SwingConstants.LEFT;
            case CENTER -> SwingConstants.CENTER;
            case RIGHT -> SwingConstants.RIGHT;
        };
    }
}
