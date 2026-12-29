/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.language.editor.todo.impl.internal.configurable;

import consulo.disposer.Disposable;
import consulo.language.editor.todo.TodoFilter;
import consulo.language.editor.todo.impl.internal.localize.LanguageTodoLocalize;
import consulo.language.psi.search.TodoPattern;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.CommonLocalize;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextBox;
import consulo.ui.ValueComponent;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Edits a filter: its name, and which of the patterns it takes.
 *
 * @author Vladimir Kondratyev
 */
class TodoFilterDialogDescriptor extends DialogDescriptor {
    /**
     * A row of the table. Patterns may be equal, so the rows are told apart by identity.
     */
    private static final class PatternRow {
        private final TodoPattern myPattern;
        private boolean mySelected;

        private PatternRow(TodoPattern pattern, boolean selected) {
            myPattern = pattern;
            mySelected = selected;
        }
    }

    private static class SelectedEditor implements TableItemEditor<PatternRow, Boolean> {
        @RequiredUIAccess
        @Override
        public ValueComponent<Boolean> createComponent(PatternRow row) {
            return CheckBox.create(LocalizeValue.empty(), row.mySelected);
        }

        @RequiredUIAccess
        @Override
        public void commit(PatternRow row, @Nullable Boolean value) {
            row.mySelected = Boolean.TRUE.equals(value);
        }
    }

    private final TodoFilter myFilter;
    private final Set<String> myUsedNames;
    private final List<PatternRow> myRows = new ArrayList<>();

    private @Nullable TextBox myNameBox;

    /**
     * @param filter    the filter to change when the dialog is confirmed
     * @param usedNames the names of the other filters
     * @param patterns  the patterns the filter can take
     */
    TodoFilterDialogDescriptor(LocalizeValue title, TodoFilter filter, Set<String> usedNames, List<TodoPattern> patterns) {
        super(title);
        myFilter = filter;
        myUsedNames = usedNames;
        for (TodoPattern pattern : patterns) {
            myRows.add(new PatternRow(pattern, filter.contains(pattern)));
        }
    }

    @Override
    public String getHelpId() {
        return "reference.idesettings.todo.editfilter";
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(33, 21);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        TextBox nameBox = TextBox.create(myFilter.getName());
        myNameBox = nameBox;

        Table<PatternRow> table = Table.create(FlatDataModel.of(myRows));
        table.addColumn(LocalizeValue.empty(), row -> row.mySelected)
            .setWidth(32)
            .setResizable(false)
            .setRenderer(ComponentItemRenderer.reusable(
                () -> CheckBox.create(LocalizeValue.empty()),
                (checkBox, item) -> checkBox.setValue(Boolean.TRUE.equals(item.getValue()))
            ))
            .setEditor(new SelectedEditor());
        table.addColumn(LanguageTodoLocalize.columnTodoFilterPattern(), row -> row.myPattern.getPatternString());

        DockLayout root = DockLayout.create(Space.LARGE);
        root.top(FormBuilder.create().addLabeled(LanguageTodoLocalize.labelTodoFilterName(), nameBox).build());
        root.center(LabeledLayout.create(
            LanguageTodoLocalize.groupTodoFilterPatterns(),
            ScrollableLayout.create(table),
            LabeledLayoutStyle.NO_INDENT
        ));
        return root;
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component getPreferredFocusedComponent() {
        return myNameBox;
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value) {
        TextBox nameBox = myNameBox;
        if (!(action instanceof DialogOkAction) || nameBox == null) {
            return true;
        }

        String name = StringUtil.notNullize(nameBox.getValue()).trim();
        LocalizeValue error = LocalizeValue.empty();
        if (name.isEmpty()) {
            error = LanguageTodoLocalize.errorFilterNameShouldBeSpecified();
        }
        else if (myUsedNames.contains(name)) {
            error = LanguageTodoLocalize.errorFilterWithTheSameNameAlreadyExists();
        }
        else if (myRows.stream().noneMatch(row -> row.mySelected)) {
            error = LanguageTodoLocalize.errorFilterShouldContainAtLeastOnePattern();
        }

        if (error.isNotEmpty()) {
            MessageBoxes.okError(error).title(CommonLocalize.titleError()).showAsync(nameBox);
            return false;
        }

        myFilter.setName(name);
        for (PatternRow row : myRows) {
            boolean contains = myFilter.contains(row.myPattern);
            if (row.mySelected && !contains) {
                myFilter.addTodoPattern(row.myPattern);
            }
            else if (!row.mySelected && contains) {
                myFilter.removeTodoPattern(row.myPattern);
            }
        }
        return true;
    }
}
