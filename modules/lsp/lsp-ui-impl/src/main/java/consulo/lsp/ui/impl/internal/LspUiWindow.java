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
package consulo.lsp.ui.impl.internal;

import consulo.headless.ui.impl.HeadlessButton;
import consulo.headless.ui.impl.HeadlessCheckBox;
import consulo.headless.ui.impl.HeadlessComboBox;
import consulo.headless.ui.impl.HeadlessComponentBase;
import consulo.headless.ui.impl.HeadlessDockLayout;
import consulo.headless.ui.impl.HeadlessHorizontalLayout;
import consulo.headless.ui.impl.HeadlessHtmlView;
import consulo.headless.ui.impl.HeadlessHyperlink;
import consulo.headless.ui.impl.HeadlessLabel;
import consulo.headless.ui.impl.HeadlessLabeledLayout;
import consulo.headless.ui.impl.HeadlessLayoutBase;
import consulo.headless.ui.impl.HeadlessRadioButton;
import consulo.headless.ui.impl.HeadlessScrollableLayout;
import consulo.headless.ui.impl.HeadlessSeparator;
import consulo.headless.ui.impl.HeadlessTabbedLayout;
import consulo.headless.ui.impl.HeadlessTable;
import consulo.headless.ui.impl.HeadlessTableLayout;
import consulo.headless.ui.impl.HeadlessTextArea;
import consulo.headless.ui.impl.HeadlessTextBox;
import consulo.headless.ui.impl.HeadlessTextBoxWithExtensions;
import consulo.headless.ui.impl.HeadlessTextItemPresentation;
import consulo.headless.ui.impl.HeadlessTextView;
import consulo.headless.ui.impl.HeadlessToast;
import consulo.headless.ui.impl.HeadlessToggleButton;
import consulo.headless.ui.impl.HeadlessTree;
import consulo.headless.ui.impl.HeadlessTwoComponentSplitLayout;
import consulo.headless.ui.impl.HeadlessValueComponentBase;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.HtmlView;
import consulo.ui.RenderItem;
import consulo.ui.StaticPosition;
import consulo.ui.Tab;
import consulo.ui.TableItemEditor;
import consulo.ui.TextAttribute;
import consulo.ui.TextBoxWithExtensions;
import consulo.ui.ToastStyle;
import consulo.ui.TreeNode;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ClickEvent;
import consulo.ui.event.details.ModifiedInputDetails;
import consulo.ui.event.details.MouseInputDetails;
import consulo.ui.image.Image;
import consulo.ui.impl.table.TableColumnImpl;
import consulo.ui.impl.tree.TreeNodeImpl;
import consulo.ui.layout.TableLayout;
import consulo.ui.util.TextWithMnemonic;
import consulo.ui.Point2D;
import consulo.ui.event.ComponentEventListener;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * A unified component tree shown by the client: the tree is told as plain nodes - a type, its properties, its children -
 * which the client draws with its own widgets, and what the user does there comes back as events on the ids of the
 * nodes. The ids stay the same for the same component while the window is open, so the client keeps its state - the
 * scroll, the focus - across the updates.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public final class LspUiWindow {
    private final LspWindow myWindow;
    private final Component myRoot;

    private final Map<Object, Integer> myIds = new IdentityHashMap<>();
    private final Map<Integer, Object> myObjects = new HashMap<>();
    private int myNextId;

    @RequiredUIAccess
    public LspUiWindow(String title, Component root) {
        myRoot = root;
        myWindow = new LspWindow(title);
        myWindow.setContent(root);
        fireAttached(root);
    }

    /**
     * A window shown by the server, such as a dialog.
     */
    @RequiredUIAccess
    public LspUiWindow(LspWindow window) {
        Component content = window.getContent();
        if (content == null) {
            throw new IllegalArgumentException("The window has no content");
        }
        myRoot = content;
        myWindow = window;
        fireAttached(content);
    }

    public LspWindow getWindow() {
        return myWindow;
    }

    /**
     * Tells the whole tree it sits in a window now - what was added before is attached here, what is added later the
     * layouts attach themselves.
     */
    private static void fireAttached(Component component) {
        if (component instanceof HeadlessComponentBase base) {
            base.fireAttached();
        }
        if (component instanceof HeadlessTree<?> tree) {
            tree.setAttached(true);
        }
        if (component instanceof HeadlessLayoutBase<?> layout) {
            layout.forEachChild(LspUiWindow::fireAttached);
        }
    }

    @RequiredUIAccess
    public Map<String, Object> serialize() {
        Map<String, Object> node = serialize(myRoot);
        return node == null ? node("empty", myRoot) : node;
    }

    private int idOf(Object object) {
        Integer id = myIds.get(object);
        if (id == null) {
            id = ++myNextId;
            myIds.put(object, id);
            myObjects.put(id, object);
        }
        return id;
    }

    private Map<String, Object> node(String type, Object object) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("id", idOf(object));
        node.put("type", type);
        return node;
    }

    @RequiredUIAccess
    @SuppressWarnings("unchecked")
    private @Nullable Map<String, Object> serialize(@Nullable Component component) {
        if (component == null || !component.isVisible()) {
            return null;
        }

        Map<String, Object> node;
        if (component instanceof HeadlessTextBoxWithExtensions textBox) {
            node = node("input", textBox);
            node.put("value", nonNull(textBox.getValue()));
            node.put("editable", textBox.isEditable());
            List<Map<String, Object>> extensions = new ArrayList<>();
            List<TextBoxWithExtensions.Extension> list = textBox.getExtensions();
            for (int i = 0; i < list.size(); i++) {
                TextBoxWithExtensions.Extension extension = list.get(i);
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("index", i);
                item.put("icon", iconKey(extension.getIcon()));
                item.put("left", extension.isLeft());
                extensions.add(item);
            }
            node.put("extensions", extensions);
        }
        else if (component instanceof HeadlessTextBox textBox) {
            node = node("input", textBox);
            node.put("value", nonNull(textBox.getValue()));
            node.put("editable", textBox.isEditable());
        }
        else if (component instanceof HeadlessTextArea textArea) {
            node = node("textarea", textArea);
            node.put("value", textArea.getValue());
            node.put("editable", textArea.isEditable());
        }
        else if (component instanceof HeadlessComboBox<?> comboBox) {
            node = serializeComboBox((HeadlessComboBox<Object>) comboBox);
        }
        else if (component instanceof HeadlessRadioButton radioButton) {
            node = node("radio", radioButton);
            node.put("text", plain(radioButton.getLabelText()));
            node.put("value", radioButton.getValue());
        }
        else if (component instanceof HeadlessCheckBox checkBox) {
            node = node("checkbox", checkBox);
            node.put("text", plain(checkBox.getLabelText()));
            node.put("value", Boolean.TRUE.equals(checkBox.getValue()));
        }
        else if (component instanceof HeadlessToggleButton button) {
            node = node("toggle", button);
            node.put("text", plain(button.getText()));
            node.put("icon", iconKey(button.getIcon()));
            node.put("value", Boolean.TRUE.equals(button.getValue()));
        }
        else if (component instanceof HeadlessButton button) {
            node = node("button", button);
            node.put("text", plain(button.getText()));
            node.put("icon", iconKey(button.getIcon()));
        }
        else if (component instanceof HeadlessHyperlink hyperlink) {
            node = node("link", hyperlink);
            node.put("text", plain(hyperlink.getText()));
            node.put("icon", iconKey(hyperlink.getIcon()));
        }
        else if (component instanceof HeadlessLabel label) {
            node = node("text", label);
            node.put("text", plain(label.getText()));
            node.put("icon", iconKey(label.getImage()));
        }
        else if (component instanceof HeadlessToast toast) {
            node = node("message", toast);
            ToastStyle style = toast.getStyle();
            node.put("style", style == null ? "info" : style.name().toLowerCase(Locale.ROOT));
            node.put(toast.isHtml() ? "html" : "text", toast.getText().get());
        }
        else if (component instanceof HeadlessSeparator separator) {
            node = node("separator", separator);
        }
        else if (component instanceof HeadlessTree<?> tree) {
            node = serializeTree((HeadlessTree<Object>) tree);
        }
        else if (component instanceof HeadlessTable<?> table) {
            node = serializeTable((HeadlessTable<Object>) table);
        }
        else if (component instanceof HeadlessTwoComponentSplitLayout split) {
            node = node("split", split);
            node.put("proportion", split.getProportion());
            node.put("first", serialize(split.getSlot(0)));
            node.put("second", serialize(split.getSlot(1)));
        }
        else if (component instanceof HeadlessDockLayout dock) {
            node = node("dock", dock);
            for (StaticPosition position : StaticPosition.values()) {
                Map<String, Object> child = serialize(dock.getComponent(position));
                if (child != null) {
                    node.put(position.name().toLowerCase(), child);
                }
            }
        }
        else if (component instanceof HeadlessTableLayout grid) {
            node = node("grid", grid);
            List<Map<String, Object>> cells = new ArrayList<>();
            grid.forEachChild(child -> {
                Map<String, Object> cell = serialize(child);
                TableLayout.TableCell constraint = grid.getCell(child);
                if (cell != null && constraint != null) {
                    cell.put("row", constraint.getRow());
                    cell.put("column", constraint.getColumn());
                    cell.put("fill", constraint.isFill());
                    cells.add(cell);
                }
            });
            node.put("children", cells);
        }
        else if (component instanceof HeadlessScrollableLayout scroll) {
            node = node("scroll", scroll);
            node.put("children", children(scroll));
        }
        else if (component instanceof HeadlessTabbedLayout tabbed) {
            node = node("tabs", tabbed);
            Tab selected = tabbed.getSelectedTab();
            List<Map<String, Object>> tabs = new ArrayList<>();
            for (Map.Entry<Tab, Component> entry : tabbed.getTabs()) {
                Map<String, Object> tab = new LinkedHashMap<>();
                tab.put("id", idOf(entry.getKey()));
                tab.put("title", plain(entry.getKey().getTitle()));
                boolean isSelected = selected == null ? tabs.isEmpty() : selected == entry.getKey();
                tab.put("selected", isSelected);
                if (isSelected) {
                    tab.put("content", serialize(entry.getValue()));
                }
                tabs.add(tab);
            }
            node.put("tabs", tabs);
        }
        else if (component instanceof HeadlessLabeledLayout labeled) {
            node = node("group", labeled);
            node.put("text", plain(labeled.getLabel()));
            node.put("children", children(labeled));
        }
        else if (component instanceof HeadlessHorizontalLayout row) {
            node = node("row", row);
            node.put("children", children(row));
        }
        else if (component instanceof HeadlessLayoutBase<?> layout) {
            node = node("column", layout);
            node.put("children", children(layout));
        }
        else if (component instanceof HeadlessHtmlView htmlView) {
            node = node("html", htmlView);
            HtmlView.RenderData renderData = htmlView.getRenderData();
            node.put("html", renderData == null ? "" : renderData.html());
        }
        else if (component instanceof HeadlessValueComponentBase<?> value) {
            node = node("text", value);
            node.put("text", String.valueOf(value.getValue()));
        }
        else if (component instanceof ValueComponent<?> value && value.getValue() instanceof String text) {
            // a text of any kind, such as a box with an editor of its own: the text is what the user edits
            HeadlessTextView view = component instanceof HeadlessTextView textView ? textView : null;
            node = node(view != null && view.isMultiline() ? "textarea" : "input", component);
            node.put("value", text);
            node.put("editable", view == null || !view.isViewer());
        }
        else {
            node = node("unsupported", component);
            node.put("text", component.getClass().getSimpleName());
        }

        if (!component.isEnabled()) {
            node.put("disabled", true);
        }
        return node;
    }

    @RequiredUIAccess
    private List<Map<String, Object>> children(HeadlessLayoutBase<?> layout) {
        List<Map<String, Object>> children = new ArrayList<>();
        layout.forEachChild(child -> {
            Map<String, Object> node = serialize(child);
            if (node != null) {
                children.add(node);
            }
        });
        return children;
    }

    @RequiredUIAccess
    private Map<String, Object> serializeComboBox(HeadlessComboBox<Object> comboBox) {
        Map<String, Object> node = node("select", comboBox);
        Object value = comboBox.getValue();
        int selected = -1;
        int index = 0;
        List<String> options = new ArrayList<>();
        for (Object item : comboBox.getDataModel()) {
            if (selected < 0 && Objects.equals(item, value)) {
                selected = index;
            }
            options.add(comboBox.renderItem(item, index).getText());
            index++;
        }
        node.put("options", options);
        node.put("selected", selected);
        return node;
    }

    @RequiredUIAccess
    private Map<String, Object> serializeTree(HeadlessTree<Object> tree) {
        Map<String, Object> node = node("tree", tree);
        List<Integer> selected = new ArrayList<>();
        for (TreeNode<Object> selectedNode : tree.getSelectedNodes()) {
            selected.add(idOf(selectedNode));
        }
        node.put("selected", selected);

        TreeNode<Object> root = tree.getRootNode();
        node.put("children", root instanceof TreeNodeImpl<Object> impl ? treeChildren(impl) : List.of());
        return node;
    }

    private List<Map<String, Object>> treeChildren(TreeNodeImpl<Object> parent) {
        List<Map<String, Object>> children = new ArrayList<>();
        for (TreeNodeImpl<Object> child : parent.getChildren()) {
            if (child.isRemoved()) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", idOf(child));
            HeadlessTextItemPresentation presentation =
                child.getPresentation() instanceof HeadlessTextItemPresentation headless ? headless : null;
            putPresentation(item, presentation, String.valueOf(child.getValue()));
            item.put("leaf", child.isLeaf());
            item.put("expanded", child.isExpanded());
            if (child.isExpanded()) {
                item.put("children", treeChildren(child));
            }
            children.add(item);
        }
        return children;
    }

    @RequiredUIAccess
    private Map<String, Object> serializeTable(HeadlessTable<Object> table) {
        Map<String, Object> node = node("table", table);
        List<TableColumnImpl<Object, ?>> columns = table.getColumnImpls();
        if (table.isShowHeader()) {
            List<String> headers = new ArrayList<>();
            for (TableColumnImpl<Object, ?> column : columns) {
                headers.add(plain(column.getHeader()));
            }
            node.put("headers", headers);
        }

        if (table.hasDetails()) {
            node.put("expandable", true);
        }

        List<Object> selectedItems = table.getSelectedItems();
        List<Map<String, Object>> rows = new ArrayList<>();
        int index = 0;
        for (Object item : table.getDataModel()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("index", index);
            boolean selected = containsIdentity(selectedItems, item);
            row.put("selected", selected);
            List<Map<String, Object>> cells = new ArrayList<>();
            for (TableColumnImpl<Object, ?> column : columns) {
                cells.add(renderCell(column, item, selected, index));
            }
            row.put("cells", cells);
            Component details = table.getDetails(item);
            if (details != null) {
                if (!myIds.containsKey(details)) {
                    fireAttached(details);
                }
                row.put("details", serialize(details));
            }
            rows.add(row);
            index++;
        }
        node.put("rows", rows);
        return node;
    }

    @RequiredUIAccess
    private <Value> Map<String, Object> renderCell(TableColumnImpl<Object, Value> column, Object item, boolean selected, int index) {
        Value value = column.getValue(item);
        RenderItem<Value> renderItem = RenderItem.of(value, selected, false, index);
        TableItemEditor<Object, Value> editor = column.getEditor();
        boolean editable = editor != null && editor.isEditable(item);
        Map<String, Object> cell = new LinkedHashMap<>();

        // a check box drawn for the value - the column which says whether a row takes part - is a check box of the client
        ComponentItemRenderer<Value> componentRenderer = column.getComponentRenderer();
        Component rendered = componentRenderer == null ? null : componentRenderer.render(renderItem);
        if (value instanceof Boolean || rendered instanceof HeadlessCheckBox) {
            boolean checked = rendered instanceof HeadlessCheckBox checkBox ? Boolean.TRUE.equals(checkBox.getValue()) : Boolean.TRUE.equals(value);
            cell.put("check", checked);
            cell.put("editable", editable);
            return cell;
        }

        HeadlessTextItemPresentation presentation = new HeadlessTextItemPresentation();
        column.getRenderer().render(presentation, renderItem, item);
        putPresentation(cell, presentation, String.valueOf(value));
        // the text a cell is edited with, which only a text can be
        if (editable && value instanceof String text) {
            cell.put("editable", true);
            cell.put("value", text);
        }
        return cell;
    }

    /**
     * A value the user gave a cell of the table: committed by the editor of its column, as the value the column has - a
     * check or a text.
     */
    @RequiredUIAccess
    @SuppressWarnings("unchecked")
    private static void editCell(HeadlessTable<Object> table, @Nullable Object value) {
        if (!(value instanceof Map<?, ?> edit)) {
            return;
        }
        int rowIndex = toInt(edit.get("row"));
        int columnIndex = toInt(edit.get("column"));
        List<TableColumnImpl<Object, ?>> columns = table.getColumnImpls();
        if (columnIndex < 0 || columnIndex >= columns.size()) {
            return;
        }
        TableColumnImpl<Object, Object> column = (TableColumnImpl<Object, Object>) columns.get(columnIndex);
        TableItemEditor<Object, Object> editor = column.getEditor();
        Object item = itemAt(table, rowIndex);
        if (editor == null || item == null || !editor.isEditable(item)) {
            return;
        }

        Object current = column.getValue(item);
        Object newValue = edit.get("value");
        if (current instanceof Boolean && newValue instanceof Boolean || current instanceof String && newValue instanceof String) {
            editor.commit(item, newValue);
        }
    }

    private static @Nullable Object itemAt(HeadlessTable<Object> table, int index) {
        int current = 0;
        for (Object item : table.getDataModel()) {
            if (current++ == index) {
                return item;
            }
        }
        return null;
    }

    private void putPresentation(Map<String, Object> target, @Nullable HeadlessTextItemPresentation presentation, String fallback) {
        if (presentation == null) {
            target.put("segments", List.of(segment(fallback, TextAttribute.REGULAR)));
            return;
        }

        List<Map<String, Object>> segments = new ArrayList<>();
        List<LocalizeValue> texts = presentation.getTexts();
        List<TextAttribute> attributes = presentation.getAttributes();
        for (int i = 0; i < texts.size(); i++) {
            segments.add(segment(texts.get(i).get(), i < attributes.size() ? attributes.get(i) : TextAttribute.REGULAR));
        }
        target.put("segments", segments);
        target.put("icon", iconKey(presentation.getIcon()));
        String tooltip = presentation.getTooltip().get();
        if (!tooltip.isEmpty()) {
            target.put("tooltip", tooltip);
        }
    }

    private static Map<String, Object> segment(String text, TextAttribute attribute) {
        Map<String, Object> segment = new LinkedHashMap<>();
        segment.put("text", text);
        if ((attribute.getStyle() & TextAttribute.STYLE_BOLD) != 0) {
            segment.put("bold", true);
        }
        if ((attribute.getStyle() & TextAttribute.STYLE_ITALIC) != 0) {
            segment.put("italic", true);
        }
        if (attribute.getForegroundColor() != null) {
            segment.put("grayed", true);
        }
        return segment;
    }

    private static boolean containsIdentity(List<Object> items, Object item) {
        for (Object candidate : items) {
            if (candidate == item) {
                return true;
            }
        }
        return false;
    }

    private static @Nullable String iconKey(@Nullable Image image) {
        return image == null ? null : LspImageSvg.toKey(image);
    }

    /**
     * The text without its mnemonic: the client has no mnemonics.
     */
    private static String plain(LocalizeValue value) {
        return TextWithMnemonic.parse(value.get()).getText();
    }

    private static String nonNull(@Nullable String value) {
        return value == null ? "" : value;
    }

    /**
     * Does what the user did on the node of the id.
     *
     * @return false when there is no such node anymore
     */
    @RequiredUIAccess
    @SuppressWarnings("unchecked")
    public boolean handleEvent(int id, String event, @Nullable Object value) {
        Object target = myObjects.get(id);
        if (target == null) {
            return false;
        }

        switch (target) {
            case HeadlessToggleButton button when "click".equals(event) -> button.setValue(!Boolean.TRUE.equals(button.getValue()), true);
            case HeadlessButton button when "click".equals(event) -> button.invoke(mouse());
            case HeadlessHyperlink hyperlink when "click".equals(event) -> hyperlink.click();
            case HeadlessTextBoxWithExtensions textBox when "extension".equals(event) -> {
                List<TextBoxWithExtensions.Extension> extensions = textBox.getExtensions();
                int index = toInt(value);
                if (index >= 0 && index < extensions.size()) {
                    ComponentEventListener<Component, ClickEvent> listener = extensions.get(index).getClickListener();
                    if (listener != null) {
                        listener.onEvent(new ClickEvent(textBox, mouse()));
                    }
                }
            }
            case HeadlessTextBox textBox when "change".equals(event) -> textBox.setValue(value == null ? "" : value.toString(), true);
            case HeadlessComboBox<?> comboBox when "change".equals(event) -> comboBox.setValueByIndex(toInt(value));
            // below the combo box, whose value may be a text as well
            case ValueComponent<?> component when "change".equals(event) && component.getValue() instanceof String ->
                ((ValueComponent<String>) component).setValue(value == null ? "" : value.toString(), true);
            case HeadlessRadioButton radioButton when "change".equals(event) -> radioButton.setValue(Boolean.TRUE.equals(value), true);
            case HeadlessCheckBox checkBox when "change".equals(event) -> checkBox.setValue(Boolean.TRUE.equals(value), true);
            case Tab tab when "select".equals(event) -> tab.select();
            case HeadlessTable<?> table when "select".equals(event) -> selectRow((HeadlessTable<Object>) table, toInt(value));
            case HeadlessTable<?> table when "edit".equals(event) -> editCell((HeadlessTable<Object>) table, value);
            case HeadlessTree<?> tree -> handleTreeEvent((HeadlessTree<Object>) tree, event, value);
            default -> {
                return false;
            }
        }
        return true;
    }

    @RequiredUIAccess
    @SuppressWarnings("unchecked")
    private void handleTreeEvent(HeadlessTree<Object> tree, String event, @Nullable Object value) {
        if (!(myObjects.get(toInt(value)) instanceof TreeNode<?> node)) {
            return;
        }
        TreeNode<Object> treeNode = (TreeNode<Object>) node;
        switch (event) {
            case "select" -> tree.select(treeNode);
            case "expand" -> tree.expand(treeNode, 1);
            case "collapse" -> tree.getController().collapse(treeNode);
            default -> {
            }
        }
    }

    @RequiredUIAccess
    private static void selectRow(HeadlessTable<Object> table, int index) {
        Object item = itemAt(table, index);
        if (item != null) {
            table.select(item, mouse());
            table.click(item);
        }
    }

    private static int toInt(@Nullable Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        return -1;
    }

    private static MouseInputDetails mouse() {
        return new MouseInputDetails(
            new Point2D(0, 0),
            new Point2D(0, 0),
            EnumSet.noneOf(ModifiedInputDetails.Modifier.class),
            MouseInputDetails.MouseButton.LEFT
        );
    }
}
