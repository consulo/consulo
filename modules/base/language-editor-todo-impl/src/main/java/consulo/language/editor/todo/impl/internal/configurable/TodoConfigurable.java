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

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.configurable.ApplicationConfigurable;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.language.editor.todo.TodoAttributesUtil;
import consulo.language.editor.todo.TodoConfiguration;
import consulo.language.editor.todo.TodoFilter;
import consulo.language.editor.todo.impl.internal.localize.LanguageTodoLocalize;
import consulo.language.psi.search.TodoPattern;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.HorizontalAlignment;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextAttribute;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilder;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * @author Vladimir Kondratyev
 */
@ExtensionImpl
public class TodoConfigurable implements SearchableConfigurable, Configurable.NoScroll, ApplicationConfigurable {
    /**
     * A row of the patterns. An edit puts a new pattern into the row, since the filters hold the patterns by their value.
     */
    private static final class PatternRow {
        private TodoPattern myPattern;

        private PatternRow(TodoPattern pattern) {
            myPattern = pattern;
        }
    }

    private static final class FilterRow {
        private TodoFilter myFilter;

        private FilterRow(TodoFilter filter) {
            myFilter = filter;
        }

        private String getPatternsText() {
            StringBuilder text = new StringBuilder();
            for (Iterator<TodoPattern> iterator = myFilter.iterator(); iterator.hasNext(); ) {
                if (!text.isEmpty()) {
                    text.append(" | ");
                }
                text.append(iterator.next().getPatternString());
            }
            return text.toString();
        }
    }

    private static class UI {
        private final MutableFlatDataModel<PatternRow> myPatterns = FlatDataModel.of(List.of());
        private final Table<PatternRow> myPatternsTable;
        private final MutableFlatDataModel<FilterRow> myFilters = FlatDataModel.of(List.of());
        private final Table<FilterRow> myFiltersTable;
        private final CheckBox myMultiLineBox;
        private final DockLayout myRootLayout;

        @RequiredUIAccess
        private UI() {
            myPatternsTable = createPatternsTable();
            myFiltersTable = createFiltersTable();

            TwoComponentSplitLayout tables = TwoComponentSplitLayout.create(SplitLayoutPosition.VERTICAL);
            tables.setFirstComponent(LabeledLayout.create(
                LanguageTodoLocalize.labelTodoPatterns(),
                decorate(myPatternsTable, new AddPatternAction(), new RemovePatternAction(), new EditPatternAction()),
                LabeledLayoutStyle.NO_INDENT
            ));
            tables.setSecondComponent(LabeledLayout.create(
                LanguageTodoLocalize.labelTodoFilters(),
                decorate(myFiltersTable, new AddFilterAction(), new RemoveFilterAction(), new EditFilterAction()),
                LabeledLayoutStyle.NO_INDENT
            ));
            tables.setProportion(50);

            myMultiLineBox = CheckBox.create(LanguageTodoLocalize.labelTodoMultiline());

            myRootLayout = DockLayout.create();
            myRootLayout.top(myMultiLineBox);
            myRootLayout.center(tables);
        }

        @SafeVarargs
        @RequiredUIAccess
        private static <E> Component decorate(Table<E> table, ToolbarAction<E>... actions) {
            ToolbarDecoratorBuilder<E> builder = ToolbarDecoratorBuilderFactory.getInstance().create(table);
            for (ToolbarAction<E> action : actions) {
                builder.addOrReplaceAction(action);
            }
            return builder.disableAction(UpMoveAction.class).disableAction(DownMoveAction.class).build();
        }

        @RequiredUIAccess
        private Table<PatternRow> createPatternsTable() {
            Table<PatternRow> table = Table.create(myPatterns);
            table.setSpeedSearchConverter(row -> row.myPattern.getPatternString());
            table.addColumn(LanguageTodoLocalize.columnTodoPatternsIcon(), row -> row.myPattern.getAttributes().getIcon())
                .setWidth(60)
                .setResizable(false)
                .setHorizontalAlignment(HorizontalAlignment.CENTER)
                .setRenderer((presentation, item) -> presentation.withIcon(item.getValue()));
            table.addColumn(LanguageTodoLocalize.columnTodoPatternsCaseSensitive(), row -> row.myPattern.isCaseSensitive())
                .setWidth(120)
                .setResizable(false)
                .setHorizontalAlignment(HorizontalAlignment.CENTER)
                .setRenderer(ComponentItemRenderer.reusable(
                    () -> CheckBox.create(LocalizeValue.empty()),
                    (checkBox, item) -> checkBox.setValue(Boolean.TRUE.equals(item.getValue()))
                ))
                .setEditor(new CaseSensitiveEditor());
            table.addColumn(LanguageTodoLocalize.columnTodoPatternsPattern(), row -> row.myPattern)
                .setRenderer((presentation, item) -> {
                    TodoPattern pattern = item.getValue();
                    if (pattern != null) {
                        // a pattern which is not a valid regular expression has no compiled one
                        TextAttribute attribute = pattern.getPattern() == null ? TextAttribute.ERROR : TextAttribute.REGULAR;
                        presentation.append(LocalizeValue.of(pattern.getPatternString()), attribute);
                    }
                });
            table.addDoubleClickListener(event -> {
                PatternRow row = table.getSelectedItem();
                if (row != null) {
                    editPattern(row);
                }
            });
            return table;
        }

        @RequiredUIAccess
        private Table<FilterRow> createFiltersTable() {
            Table<FilterRow> table = Table.create(myFilters);
            table.setSpeedSearchConverter(row -> row.myFilter.getName());
            table.addColumn(LanguageTodoLocalize.columnTodoFiltersName(), row -> row.myFilter)
                .setWidth(180)
                .setRenderer((presentation, item) -> {
                    TodoFilter filter = item.getValue();
                    if (filter != null) {
                        TextAttribute attribute = filter.isEmpty() ? TextAttribute.ERROR : TextAttribute.REGULAR;
                        presentation.append(LocalizeValue.of(filter.getName()), attribute);
                    }
                });
            table.addColumn(LanguageTodoLocalize.columnTodoFilterPatterns(), FilterRow::getPatternsText);
            table.addDoubleClickListener(event -> {
                FilterRow row = table.getSelectedItem();
                if (row != null) {
                    editFilter(row);
                }
            });
            return table;
        }

        private List<TodoPattern> getPatterns() {
            List<TodoPattern> patterns = new ArrayList<>();
            for (PatternRow row : myPatterns) {
                patterns.add(row.myPattern);
            }
            return patterns;
        }

        private List<TodoFilter> getFilters() {
            List<TodoFilter> filters = new ArrayList<>();
            for (FilterRow row : myFilters) {
                filters.add(row.myFilter);
            }
            return filters;
        }

        @RequiredUIAccess
        private void reset(TodoConfiguration configuration) {
            myMultiLineBox.setValue(configuration.isMultiLine());

            List<PatternRow> patterns = new ArrayList<>();
            for (TodoPattern pattern : configuration.getTodoPatterns()) {
                patterns.add(new PatternRow(pattern.clone()));
            }
            myPatterns.replaceAll(patterns);

            List<FilterRow> filters = new ArrayList<>();
            for (TodoFilter filter : configuration.getTodoFilters()) {
                filters.add(new FilterRow(filter.clone()));
            }
            myFilters.replaceAll(filters);
        }

        @RequiredUIAccess
        private void replacePattern(PatternRow row, TodoPattern newPattern) {
            TodoPattern oldPattern = row.myPattern;
            row.myPattern = newPattern;
            myPatterns.update(row);

            for (FilterRow filterRow : myFilters) {
                TodoFilter filter = filterRow.myFilter;
                if (filter.contains(oldPattern)) {
                    filter.removeTodoPattern(oldPattern);
                    if (!filter.contains(newPattern)) {
                        filter.addTodoPattern(newPattern);
                    }
                    myFilters.update(filterRow);
                }
            }
        }

        @RequiredUIAccess
        private void showDialog(DialogDescriptor descriptor, @RequiredUIAccess Runnable onOk) {
            Application.get().getInstance(DialogService.class)
                .build(myRootLayout, descriptor)
                .showAsync()
                .whenComplete((value, error) -> {
                    if (error == null) {
                        onOk.run();
                    }
                });
        }

        @RequiredUIAccess
        private void editPattern(PatternRow row) {
            TodoPattern pattern = row.myPattern.clone();
            showDialog(
                new TodoPatternDialogDescriptor(LanguageTodoLocalize.titleEditTodoPattern(), pattern),
                () -> replacePattern(row, pattern)
            );
        }

        private Set<String> getFilterNames(@Nullable FilterRow except) {
            Set<String> names = new HashSet<>();
            for (FilterRow row : myFilters) {
                if (row != except) {
                    names.add(row.myFilter.getName());
                }
            }
            return names;
        }

        @RequiredUIAccess
        private void editFilter(FilterRow row) {
            TodoFilter filter = row.myFilter.clone();
            showDialog(
                new TodoFilterDialogDescriptor(
                    LanguageTodoLocalize.titleEditTodoFilter(),
                    filter,
                    getFilterNames(row),
                    getPatterns()
                ),
                () -> {
                    row.myFilter = filter;
                    myFilters.update(row);
                }
            );
        }

        private class CaseSensitiveEditor implements TableItemEditor<PatternRow, Boolean> {
            @RequiredUIAccess
            @Override
            public ValueComponent<Boolean> createComponent(PatternRow row) {
                return CheckBox.create(LocalizeValue.empty(), row.myPattern.isCaseSensitive());
            }

            @RequiredUIAccess
            @Override
            public void commit(PatternRow row, @Nullable Boolean value) {
                boolean caseSensitive = Boolean.TRUE.equals(value);
                if (caseSensitive != row.myPattern.isCaseSensitive()) {
                    TodoPattern pattern = row.myPattern.clone();
                    pattern.setCaseSensitive(caseSensitive);
                    replacePattern(row, pattern);
                }
            }
        }

        private class AddPatternAction extends AddAction<PatternRow> {
            @RequiredUIAccess
            @Override
            protected void doAdd(AnActionEvent e) {
                TodoPattern pattern = new TodoPattern(TodoAttributesUtil.createDefault());
                showDialog(new TodoPatternDialogDescriptor(LanguageTodoLocalize.titleAddTodoPattern(), pattern), () -> {
                    PatternRow row = new PatternRow(pattern);
                    myPatterns.add(row);
                    myPatternsTable.deselectAll();
                    myPatternsTable.select(row);
                    myPatternsTable.scrollTo(row);
                });
            }
        }

        private class RemovePatternAction extends RemoveAction<PatternRow> {
            @RequiredUIAccess
            @Override
            protected void doRemove(PatternRow row, AnActionEvent e) {
                myPatterns.remove(row);
                if (getPatterns().contains(row.myPattern)) {
                    return;
                }
                for (FilterRow filterRow : myFilters) {
                    if (filterRow.myFilter.contains(row.myPattern)) {
                        filterRow.myFilter.removeTodoPattern(row.myPattern);
                        myFilters.update(filterRow);
                    }
                }
            }
        }

        private class EditPatternAction extends EditAction<PatternRow> {
            @RequiredUIAccess
            @Override
            protected void doEdit(PatternRow row, AnActionEvent e) {
                editPattern(row);
            }
        }

        private class AddFilterAction extends AddAction<FilterRow> {
            @RequiredUIAccess
            @Override
            protected void doAdd(AnActionEvent e) {
                TodoFilter filter = new TodoFilter();
                showDialog(
                    new TodoFilterDialogDescriptor(
                        LanguageTodoLocalize.titleAddTodoFilter(),
                        filter,
                        getFilterNames(null),
                        getPatterns()
                    ),
                    () -> {
                        FilterRow row = new FilterRow(filter);
                        myFilters.add(row);
                        myFiltersTable.deselectAll();
                        myFiltersTable.select(row);
                        myFiltersTable.scrollTo(row);
                    }
                );
            }
        }

        private class RemoveFilterAction extends RemoveAction<FilterRow> {
            @RequiredUIAccess
            @Override
            protected void doRemove(FilterRow row, AnActionEvent e) {
                myFilters.remove(row);
            }
        }

        private class EditFilterAction extends EditAction<FilterRow> {
            @RequiredUIAccess
            @Override
            protected void doEdit(FilterRow row, AnActionEvent e) {
                editFilter(row);
            }
        }
    }

    private @Nullable UI myUI;

    @Override
    public String getId() {
        return "preferences.toDoOptions";
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EDITOR_GROUP;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return LanguageTodoLocalize.titleTodo();
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        UI ui = new UI();
        myUI = ui;
        return ui.myRootLayout;
    }

    @RequiredUIAccess
    private static boolean isMultiLineModified(UI ui) {
        return ui.myMultiLineBox.getValueOrError() != TodoConfiguration.getInstance().isMultiLine();
    }

    private static boolean arePatternsModified(UI ui) {
        return !ui.getPatterns().equals(Arrays.asList(TodoConfiguration.getInstance().getTodoPatterns()));
    }

    private static boolean areFiltersModified(UI ui) {
        return !ui.getFilters().equals(Arrays.asList(TodoConfiguration.getInstance().getTodoFilters()));
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        UI ui = myUI;
        return ui != null && (isMultiLineModified(ui) || arePatternsModified(ui) || areFiltersModified(ui));
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        UI ui = myUI;
        if (ui == null) {
            return;
        }

        TodoConfiguration.getInstance().setMultiLine(ui.myMultiLineBox.getValueOrError());

        // the page goes on editing its own copies
        if (arePatternsModified(ui)) {
            TodoConfiguration.getInstance()
                .setTodoPatterns(ui.getPatterns().stream().map(TodoPattern::clone).toArray(TodoPattern[]::new));
        }
        if (areFiltersModified(ui)) {
            TodoConfiguration.getInstance()
                .setTodoFilters(ui.getFilters().stream().map(TodoFilter::clone).toArray(TodoFilter[]::new));
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        UI ui = myUI;
        if (ui != null) {
            ui.reset(TodoConfiguration.getInstance());
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myUI = null;
    }
}
