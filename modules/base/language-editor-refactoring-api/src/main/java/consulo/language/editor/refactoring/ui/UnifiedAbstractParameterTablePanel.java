/*
 * Copyright 2000-2026 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.ui;

import consulo.application.Application;
import consulo.language.editor.refactoring.extractMethod.AbstractVariableData;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextBox;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The parameters table of extract method like refactorings: a "pass" check box and the name of every variable, reordered with
 * the up/down buttons. Subclasses add columns in {@link #addColumns(Table)} and react to edits in {@link #updateSignature()}.
 */
public class UnifiedAbstractParameterTablePanel<V extends AbstractVariableData> {
    private static final int PASS_COLUMN_WIDTH = 30;

    private V[] myVariableData;
    private @Nullable MutableFlatDataModel<V> myModel;
    private @Nullable Table<V> myTable;

    public UnifiedAbstractParameterTablePanel(V[] variableData) {
        myVariableData = variableData;
    }

    /**
     * @return the variables in their current order
     */
    public V[] getVariableData() {
        return myVariableData;
    }

    public @Nullable Table<V> getTable() {
        return myTable;
    }

    @RequiredUIAccess
    public Component createComponent() {
        MutableFlatDataModel<V> model = FlatDataModel.of(new ArrayList<>(Arrays.asList(myVariableData)));
        myModel = model;

        Table<V> table = Table.create(model);
        myTable = table;
        addColumns(table);

        return Application.get()
            .getInstance(ToolbarDecoratorBuilderFactory.class)
            .create(table)
            .addOrReplaceAction(new ParameterUpAction())
            .addOrReplaceAction(new ParameterDownAction())
            .disableAction(AddAction.class)
            .disableAction(RemoveAction.class)
            .disableAction(EditAction.class)
            .build();
    }

    /**
     * Adds the columns of the table. The default is {@link #addPassParameterColumn} and {@link #addNameColumn}.
     */
    @RequiredUIAccess
    protected void addColumns(Table<V> table) {
        addPassParameterColumn(table);
        addNameColumn(table);
    }

    @RequiredUIAccess
    public final void addPassParameterColumn(Table<V> table) {
        table.addColumn(LocalizeValue.empty(), (V data) -> data.isPassAsParameter())
            .setWidth(PASS_COLUMN_WIDTH)
            .setResizable(false)
            .setRenderer(ComponentItemRenderer.reusable(
                () -> CheckBox.create(LocalizeValue.empty()),
                (checkBox, item) -> checkBox.setValue(Boolean.TRUE.equals(item.getValue()), false)
            ))
            .setEditor(new TableItemEditor<>() {
                @Override
                @RequiredUIAccess
                public ValueComponent<Boolean> createComponent(V data) {
                    return CheckBox.create(LocalizeValue.empty(), data.passAsParameter);
                }

                @Override
                @RequiredUIAccess
                public void commit(V data, @Nullable Boolean value) {
                    data.passAsParameter = Boolean.TRUE.equals(value);
                    variableChanged(data);
                }

                @Override
                public boolean isEditable(V data) {
                    return isPassParameterEditable(data);
                }
            });
    }

    @RequiredUIAccess
    public final void addNameColumn(Table<V> table) {
        table.addColumn(RefactoringLocalize.refactoringExtractMethodDialogNameColumn(), (V data) -> data.getName())
            .setEditor(new TableItemEditor<>() {
                @Override
                @RequiredUIAccess
                public ValueComponent<String> createComponent(V data) {
                    return TextBox.create(data.name);
                }

                @Override
                @RequiredUIAccess
                public void commit(V data, @Nullable String value) {
                    String name = value == null ? "" : value.trim();
                    if (isValidName(name)) {
                        data.name = name;
                    }
                    variableChanged(data);
                }
            });
    }

    protected boolean isPassParameterEditable(V data) {
        return true;
    }

    protected boolean isValidName(String name) {
        return true;
    }

    /**
     * Redraws the row of {@code data} after one of its cells was edited, then {@link #updateSignature()}.
     */
    @RequiredUIAccess
    public final void variableChanged(V data) {
        MutableFlatDataModel<V> model = myModel;
        if (model != null) {
            model.update(data);
        }
        updateSignature();
    }

    /**
     * Called after a variable was edited or moved.
     */
    @RequiredUIAccess
    protected void updateSignature() {
    }

    @RequiredUIAccess
    private void moveVariable(V data, int delta) {
        List<V> items = new ArrayList<>(Arrays.asList(myVariableData));
        int index = items.indexOf(data);
        int newIndex = index + delta;
        MutableFlatDataModel<V> model = myModel;
        Table<V> table = myTable;
        if (model == null || table == null || index < 0 || newIndex < 0 || newIndex >= items.size()) {
            return;
        }
        items.remove(index);
        items.add(newIndex, data);
        myVariableData = items.toArray(myVariableData.clone());
        model.replaceAll(items);
        table.select(data);
        updateSignature();
    }

    private final class ParameterUpAction extends UpMoveAction<V> {
        @Override
        @RequiredUIAccess
        protected void doUp(V value, AnActionEvent e) {
            moveVariable(value, -1);
        }
    }

    private final class ParameterDownAction extends DownMoveAction<V> {
        @Override
        @RequiredUIAccess
        protected void doDown(V value, AnActionEvent e) {
            moveVariable(value, 1);
        }
    }
}
