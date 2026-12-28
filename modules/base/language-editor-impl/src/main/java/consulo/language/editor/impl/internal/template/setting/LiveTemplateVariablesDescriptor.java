/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.language.editor.impl.internal.template.setting;

import consulo.disposer.Disposable;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.template.Template;
import consulo.language.editor.template.Variable;
import consulo.language.editor.template.context.TemplateContextType;
import consulo.language.editor.template.macro.Macro;
import consulo.language.editor.template.macro.MacroFactory;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextBox;
import consulo.ui.TextBoxWithHistory;
import consulo.ui.ValueComponent;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;

/**
 * The variables of a template: their names, what they are filled with, and the order they are visited in.
 */
final class LiveTemplateVariablesDescriptor extends DialogDescriptor {
    private static final Pattern NAME = Pattern.compile("[A-Za-z_0-9]+");

    private static final int NAME_WIDTH = 140;
    private static final int EXPRESSION_WIDTH = 240;
    private static final int DEFAULT_VALUE_WIDTH = 180;

    private static final class Row {
        private final String myOldName;
        private String myName;
        private String myExpression;
        private String myDefaultValue;
        private boolean mySkipIfDefined;

        private Row(Variable variable) {
            myOldName = variable.getName();
            myName = variable.getName();
            myExpression = StringUtil.notNullize(variable.getExpressionString());
            myDefaultValue = StringUtil.notNullize(variable.getDefaultValueString());
            mySkipIfDefined = !variable.isAlwaysStopAt();
        }
    }

    private interface EditorFactory<Value> {
        @RequiredUIAccess
        ValueComponent<Value> create();
    }

    private final MutableFlatDataModel<Row> myRows;
    private final List<String> myMacros;

    LiveTemplateVariablesDescriptor(List<Variable> variables, Collection<TemplateContextType> contexts) {
        super(CodeInsightLocalize.templatesDialogEditVariablesTitle());
        myRows = FlatDataModel.of(variables.stream().map(Row::new).toList());
        myMacros = collectMacros(contexts);
    }

    private static List<String> collectMacros(Collection<TemplateContextType> contexts) {
        Set<String> names = new TreeSet<>();
        for (Macro macro : MacroFactory.getMacros()) {
            if (contexts.stream().anyMatch(macro::isAcceptableInContext)) {
                names.add(macro.getPresentableName().get());
            }
        }
        return List.copyOf(names);
    }

    @Override
    public String getHelpId() {
        return "editing.templates.defineTemplates.editTemplVars";
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(56, 26);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        Table<Row> table = Table.create(myRows);
        table.addColumn(CodeInsightLocalize.templatesDialogEditVariablesTableColumnName(), row -> row.myName)
            .setWidth(NAME_WIDTH)
            .setEditor(new Editor<>(
                TextBox::create,
                (row, value) -> row.myName = StringUtil.notNullize(value).trim(),
                // the text selected in the editor has always this name
                row -> !Template.SELECTION.equals(row.myOldName)
            ));
        table.addColumn(CodeInsightLocalize.templatesDialogEditVariablesTableColumnExpression(), row -> row.myExpression)
            .setWidth(EXPRESSION_WIDTH)
            .setEditor(new Editor<>(
                () -> TextBoxWithHistory.create().setHistory(myMacros),
                (row, value) -> row.myExpression = StringUtil.notNullize(value)
            ));
        table.addColumn(CodeInsightLocalize.templatesDialogEditVariablesTableColumnDefaultValue(), row -> row.myDefaultValue)
            .setWidth(DEFAULT_VALUE_WIDTH)
            .setEditor(new Editor<>(TextBox::create, (row, value) -> row.myDefaultValue = StringUtil.notNullize(value)));
        table.addColumn(CodeInsightLocalize.templatesDialogEditVariablesTableColumnSkipIfDefined(), row -> row.mySkipIfDefined)
            .setRenderer((ComponentItemRenderer<Boolean>) item -> {
                boolean skip = Boolean.TRUE.equals(item.getValue());
                return CheckBox.create(LocalizeValue.empty(), skip);
            })
            .setEditor(new Editor<>(
                () -> CheckBox.create(LocalizeValue.empty()),
                (row, value) -> row.mySkipIfDefined = Boolean.TRUE.equals(value)
            ));

        if (myRows.getSize() > 0) {
            table.select(myRows.get(0));
        }

        return ToolbarDecoratorBuilderFactory.getInstance()
            .create(table)
            .disableAction(AddAction.class)
            .disableAction(RemoveAction.class)
            .disableAction(EditAction.class)
            .build();
    }

    private final class Editor<Value> implements TableItemEditor<Row, Value> {
        private final EditorFactory<? extends Value> myFactory;
        private final BiConsumer<Row, @Nullable Value> myCommit;
        private final java.util.function.Predicate<Row> myEditable;

        private Editor(EditorFactory<? extends Value> factory, BiConsumer<Row, @Nullable Value> commit) {
            this(factory, commit, row -> true);
        }

        private Editor(
            EditorFactory<? extends Value> factory,
            BiConsumer<Row, @Nullable Value> commit,
            java.util.function.Predicate<Row> editable
        ) {
            myFactory = factory;
            myCommit = commit;
            myEditable = editable;
        }

        @SuppressWarnings("unchecked")
        @RequiredUIAccess
        @Override
        public ValueComponent<Value> createComponent(Row row) {
            return (ValueComponent<Value>) myFactory.create();
        }

        @RequiredUIAccess
        @Override
        public void commit(Row row, @Nullable Value value) {
            myCommit.accept(row, value);
            updateOkButtonState();
        }

        @Override
        public boolean isEditable(Row row) {
            return myEditable.test(row);
        }
    }

    @Override
    public boolean doUpdateOkButtonState() {
        Set<String> names = new HashSet<>();
        boolean[] valid = {true};
        myRows.forEach(row -> valid[0] &= NAME.matcher(row.myName).matches()
            && names.add(row.myName)
            && (row.myName.equals(row.myOldName) || !Template.INTERNAL_VARS_SET.contains(row.myName)));
        return valid[0];
    }

    List<Variable> getVariables() {
        List<Variable> variables = new ArrayList<>();
        myRows.forEach(row -> variables.add(new Variable(row.myName, row.myExpression, row.myDefaultValue, !row.mySkipIfDefined)));
        return variables;
    }

    /**
     * @return the new names by the old ones
     */
    Map<String, String> getNewNames() {
        Map<String, String> names = new HashMap<>();
        myRows.forEach(row -> names.put(row.myOldName, row.myName));
        return names;
    }
}
