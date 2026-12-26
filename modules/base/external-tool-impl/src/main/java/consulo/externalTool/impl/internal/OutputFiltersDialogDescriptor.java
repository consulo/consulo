/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.externalTool.impl.internal;

import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.externalTool.impl.internal.localize.ExternalToolLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.Component;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.ListBox;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.WidthAndHeight;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Edits the filters of the output of a tool, which are applied one after another.
 *
 * @author Yura Cangea
 */
class OutputFiltersDialogDescriptor extends DialogDescriptor {
    /**
     * A row of the list. Filters may be equal, so the rows are told apart by identity.
     */
    private static final class FilterRow {
        private final FilterInfo myFilter;

        private FilterRow(FilterInfo filter) {
            myFilter = filter;
        }
    }

    private final MutableFlatDataModel<FilterRow> myRows;
    private @Nullable ListBox<FilterRow> myRowsBox;

    OutputFiltersDialogDescriptor(FilterInfo[] filters) {
        super(ExternalToolLocalize.toolsFiltersTitle());
        List<FilterRow> rows = new ArrayList<>();
        for (FilterInfo filter : filters) {
            rows.add(new FilterRow(filter.createCopy()));
        }
        myRows = FlatDataModel.of(rows);
    }

    @Override
    public String getHelpId() {
        return "reference.settings.ide.settings.external.tools.output.filters";
    }

    @Override
    public String getDimensionServiceKey() {
        return "#consulo.externalTool.impl.internal.OutputFiltersDialog";
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(24, 18);
    }

    FilterInfo[] getFilters() {
        List<FilterInfo> filters = new ArrayList<>();
        for (FilterRow row : myRows) {
            filters.add(row.myFilter);
        }
        return filters.toArray(FilterInfo[]::new);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        ListBox<FilterRow> rowsBox = ListBox.create(myRows);
        myRowsBox = rowsBox;
        rowsBox.setRenderer((presentation, item) -> {
            FilterRow row = item.getValue();
            if (row != null) {
                presentation.append(StringUtil.notNullize(row.myFilter.getName()));
            }
        });
        rowsBox.addDoubleClickListener(event -> {
            FilterRow row = rowsBox.getValue();
            if (row != null) {
                edit(rowsBox, row);
            }
        });
        if (myRows.getSize() > 0) {
            rowsBox.setValueByIndex(0);
        }

        return ToolbarDecoratorBuilderFactory.getInstance()
            .create(rowsBox)
            .addOrReplaceAction(new AddAction<FilterRow>() {
                @RequiredUIAccess
                @Override
                protected void doAdd(AnActionEvent e) {
                    FilterInfo filter = new FilterInfo();
                    filter.setName(suggestFilterName());
                    showDialog(rowsBox, ExternalToolLocalize.toolsFiltersAddTitle(), filter, () -> {
                        FilterRow row = new FilterRow(filter);
                        myRows.add(row);
                        rowsBox.setValue(row);
                    });
                }
            })
            .addOrReplaceAction(new RemoveAction<FilterRow>() {
                @RequiredUIAccess
                @Override
                protected void doRemove(FilterRow row, AnActionEvent e) {
                    myRows.remove(row);
                }
            })
            .addOrReplaceAction(new EditAction<FilterRow>() {
                @RequiredUIAccess
                @Override
                protected void doEdit(FilterRow row, AnActionEvent e) {
                    edit(rowsBox, row);
                }
            })
            .addOrReplaceAction(new UpMoveAction<FilterRow>() {
                @RequiredUIAccess
                @Override
                protected void doUp(FilterRow row, AnActionEvent e) {
                    move(rowsBox, row, -1);
                }
            })
            .addOrReplaceAction(new DownMoveAction<FilterRow>() {
                @RequiredUIAccess
                @Override
                protected void doDown(FilterRow row, AnActionEvent e) {
                    move(rowsBox, row, 1);
                }
            })
            .build();
    }

    @RequiredUIAccess
    private void edit(ListBox<FilterRow> rowsBox, FilterRow row) {
        showDialog(rowsBox, ExternalToolLocalize.toolsFiltersEditTitle(), row.myFilter, () -> myRows.update(row));
    }

    @RequiredUIAccess
    private void move(ListBox<FilterRow> rowsBox, FilterRow row, int direction) {
        int index = myRows.indexOf(row) + direction;
        if (index >= 0 && index < myRows.getSize()) {
            myRows.remove(row);
            myRows.add(row, index);
            rowsBox.setValue(row);
        }
    }

    @RequiredUIAccess
    private static void showDialog(Component parent, LocalizeValue title, FilterInfo filter, @RequiredUIAccess Runnable onOk) {
        Application.get().getInstance(DialogService.class)
            .build(parent, new OutputFilterDialogDescriptor(title, filter))
            .showAsync()
            .whenComplete((value, error) -> {
                if (error == null) {
                    onOk.run();
                }
            });
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component getPreferredFocusedComponent() {
        return myRowsBox;
    }

    private String suggestFilterName() {
        String prefix = ExternalToolLocalize.toolsFiltersNameTemplate().get() + " ";
        int number = 1;
        for (FilterRow row : myRows) {
            String name = StringUtil.notNullize(row.myFilter.getName());
            if (name.startsWith(prefix)) {
                number = Math.max(number, StringUtil.parseInt(name.substring(prefix.length()).trim(), 0) + 1);
            }
        }
        return prefix + number;
    }
}
