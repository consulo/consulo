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
package consulo.compiler.impl.internal.setting;

import consulo.compiler.localize.CompilerLocalize;
import consulo.compiler.setting.ExcludeEntryDescription;
import consulo.compiler.setting.ExcludedEntriesConfiguration;
import consulo.configurable.UnnamedConfigurable;
import consulo.disposer.Disposable;
import consulo.fileChooser.FileChooser;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.HorizontalAlignment;
import consulo.ui.InputBoxBuilder;
import consulo.ui.InputProblem;
import consulo.ui.Label;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextAttribute;
import consulo.ui.UIAccess;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.status.FileStatusManager;
import org.jspecify.annotations.Nullable;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

public class ExcludedEntriesConfigurable implements UnnamedConfigurable {
    private static final int RECURSIVELY_COLUMN_WIDTH = 100;
    private static final int PATH_LENGTH = 60;

    /**
     * A row of the table. The description changes while it is edited and equals another one with the same path, the row does not.
     */
    private static final class Row {
        private final ExcludeEntryDescription myDescription;

        private Row(ExcludeEntryDescription description) {
            myDescription = description;
        }
    }

    private static class RecursivelyEditor implements TableItemEditor<Row, Boolean> {
        @RequiredUIAccess
        @Override
        public ValueComponent<Boolean> createComponent(Row row) {
            return CheckBox.create(LocalizeValue.empty(), row.myDescription.isIncludeSubdirectories());
        }

        @RequiredUIAccess
        @Override
        public void commit(Row row, @Nullable Boolean value) {
            row.myDescription.setIncludeSubdirectories(Boolean.TRUE.equals(value));
        }

        @Override
        public boolean isEditable(Row row) {
            return !row.myDescription.isFile();
        }
    }

    private class EntriesTable {
        private final Disposable myUIDisposable;
        private final MutableFlatDataModel<Row> myRows = FlatDataModel.of(List.of());
        private final Table<Row> myTable = Table.create(myRows);
        private final Component myComponent;

        @RequiredUIAccess
        private EntriesTable(Disposable uiDisposable) {
            myUIDisposable = uiDisposable;

            myTable.setAllowMultipleSelect(true);
            myTable.setSpeedSearchConverter(row -> row.myDescription.getPresentableUrl());
            myTable.addDoubleClickListener(event -> {
                Row row = event.getValue();
                if (row != null) {
                    editPath(row);
                }
            });

            myTable.addColumn(CompilerLocalize.excludeFromCompileTablePathColumnName(), row -> row.myDescription.getPresentableUrl())
                .setRenderer((presentation, item, row) -> presentation.append(
                    StringUtil.notNullize(item.getValue()),
                    row.myDescription.isValid() ? TextAttribute.REGULAR : TextAttribute.ERROR
                ));

            // a file has nothing below it, so its cell is empty
            myTable.addColumn(
                    CompilerLocalize.excludeFromCompileTableRecursivelyColumnName(),
                    row -> row.myDescription.isFile() ? null : row.myDescription.isIncludeSubdirectories()
                )
                .setWidth(RECURSIVELY_COLUMN_WIDTH)
                .setResizable(false)
                .setHorizontalAlignment(HorizontalAlignment.CENTER)
                .setRenderer((ComponentItemRenderer<Boolean>) item -> {
                    Boolean value = item.getValue();
                    return value == null ? Label.create() : CheckBox.create(LocalizeValue.empty(), value);
                })
                .setEditor(new RecursivelyEditor());

            EditAction<Row> editAction = new EditAction<>() {
                @Override
                @RequiredUIAccess
                protected void doEdit(Row row, AnActionEvent e) {
                    editPath(row);
                }
            };
            editAction.registerCustomShortcutSet(CommonShortcuts.ENTER, myTable, uiDisposable);

            RemoveAction<Row> removeAction = new RemoveAction<>() {
                @Override
                @RequiredUIAccess
                public void actionPerformed(AnActionEvent e) {
                    remove(getSelectedValues(e));
                }
            };
            removeAction.registerCustomShortcutSet(RemoveAction.SHORTCUTS, myTable, uiDisposable);

            myComponent = ToolbarDecoratorBuilderFactory.getInstance()
                .create(myTable)
                .addOrReplaceAction(new AddAction<Row>() {
                    @Override
                    @RequiredUIAccess
                    protected void doAdd(AnActionEvent e) {
                        addPaths();
                    }
                })
                .addOrReplaceAction(removeAction)
                .addOrReplaceAction(editAction)
                .disableAction(UpMoveAction.class)
                .disableAction(DownMoveAction.class)
                .build();
        }

        @RequiredUIAccess
        private void addPaths() {
            FileChooser.chooseFiles(myDescriptor, myProject, null).whenCompleteAsync((files, error) -> {
                if (error == null && files != null && myEntries == this) {
                    addFiles(files);
                }
            }, UIAccess.current());
        }

        @RequiredUIAccess
        private void addFiles(VirtualFile[] files) {
            Row added = null;
            for (VirtualFile file : files) {
                String url = file.getUrl();
                if (getDescriptions().stream().anyMatch(description -> url.equals(description.getUrl()))) {
                    continue;
                }

                boolean directory = file.isDirectory();
                added = new Row(new ExcludeEntryDescription(url, directory, !directory, myUIDisposable));
                myRows.add(added);
            }

            if (added != null) {
                select(added);
            }
        }

        @RequiredUIAccess
        private void remove(List<Row> rows) {
            int index = rows.stream().mapToInt(myRows::indexOf).min().orElse(-1);
            if (index < 0) {
                return;
            }

            for (Row row : List.copyOf(rows)) {
                myRows.remove(row);
            }

            int size = myRows.getSize();
            if (size > 0) {
                select(myRows.get(Math.min(index, size - 1)));
                myTable.focus();
            }
        }

        @RequiredUIAccess
        private void select(Row row) {
            myTable.deselectAll();
            myTable.select(row);
            myTable.scrollTo(row);
        }

        @RequiredUIAccess
        private void editPath(Row row) {
            InputBoxBuilder.text()
                .title(CompilerLocalize.actionsExcludeFromCompileText())
                .text(LocalizeValue.join(CompilerLocalize.excludeFromCompileTablePathColumnName(), LocalizeValue.colon()))
                .setupComponent(textBox -> textBox.setVisibleLength(PATH_LENGTH))
                .value(row.myDescription.getPresentableUrl())
                .validator(ExcludedEntriesConfigurable::checkPath)
                .showAsync(myTable)
                .whenCompleteAsync((path, error) -> {
                    if (error == null && path != null && myEntries == this) {
                        row.myDescription.setPresentableUrl(path);
                        myRows.update(row);
                    }
                }, UIAccess.current());
        }

        private List<ExcludeEntryDescription> getDescriptions() {
            List<ExcludeEntryDescription> descriptions = new ArrayList<>();
            myRows.forEach(row -> descriptions.add(row.myDescription));
            return descriptions;
        }
    }

    private final Project myProject;
    private final FileChooserDescriptor myDescriptor;
    private final ExcludedEntriesConfiguration myConfiguration;

    private @Nullable EntriesTable myEntries;

    public ExcludedEntriesConfigurable(Project project, FileChooserDescriptor descriptor, ExcludedEntriesConfiguration configuration) {
        myDescriptor = descriptor;
        myConfiguration = configuration;
        myProject = project;
    }

    private static @Nullable InputProblem checkPath(String path) {
        if (StringUtil.isEmptyOrSpaces(path)) {
            return InputProblem.error(CompilerLocalize.excludeFromCompilePathErrorEmpty());
        }

        try {
            Path.of(path.trim());
            return null;
        }
        catch (InvalidPathException e) {
            return InputProblem.error(LocalizeValue.ofNullable(e.getMessage()));
        }
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        EntriesTable entries = new EntriesTable(parentDisposable);
        myEntries = entries;
        return entries.myComponent;
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        EntriesTable entries = myEntries;
        if (entries == null) {
            return false;
        }

        // equal entries are stored once
        List<ExcludeEntryDescription> descriptions = new ArrayList<>(new LinkedHashSet<>(entries.getDescriptions()));
        return !descriptions.equals(Arrays.asList(myConfiguration.getExcludeEntryDescriptions()));
    }

    @RequiredUIAccess
    @Override
    public void apply() {
        EntriesTable entries = myEntries;
        if (entries == null) {
            return;
        }

        myConfiguration.removeAllExcludeEntryDescriptions();
        for (ExcludeEntryDescription description : entries.getDescriptions()) {
            myConfiguration.addExcludeEntryDescription(description.copy(myProject));
        }
        FileStatusManager.getInstance(myProject).fileStatusesChanged(); // refresh exclude from compile status
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        EntriesTable entries = myEntries;
        if (entries == null) {
            return;
        }

        List<Row> rows = new ArrayList<>();
        for (ExcludeEntryDescription description : myConfiguration.getExcludeEntryDescriptions()) {
            rows.add(new Row(description.copy(entries.myUIDisposable)));
        }
        entries.myRows.replaceAll(rows);
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myEntries = null;
    }
}
