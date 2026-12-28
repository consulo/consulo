// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.ui.setting;

import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.SearchableConfigurable;
import consulo.disposer.Disposable;
import consulo.fileChooser.FileChooser;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.language.file.inject.VirtualFileWindow;
import consulo.language.localize.LanguageLocalize;
import consulo.localize.LocalizeValue;
import consulo.module.content.ProjectFileIndex;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.HtmlLabel;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageButtonRole;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.UIAccess;
import consulo.ui.ValueComponent;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.util.FormBuilder;
import consulo.ui.util.TraverseUtil;
import consulo.util.io.FileUtil;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ThreeState;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFilePresentation;
import consulo.virtualFileSystem.util.PerFileMappingsEx;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A page of values set for files and directories, with the values of the project and of all projects above them. A directory gives its
 * value to everything below it.
 *
 * @author peter
 */
public abstract class PerFileConfigurableBase<T> implements SearchableConfigurable, Configurable.NoScroll {
    public enum DefaultValueScope {
        /**
         * For every file of the project.
         */
        PROJECT,
        GLOBAL
    }

    /**
     * A value which is not set for a file, it has a field of its own above the table.
     *
     * @param nullText is shown when the value is not set
     */
    public record DefaultValue<T>(
        LocalizeValue name,
        LocalizeValue nullText,
        DefaultValueScope scope,
        Supplier<@Nullable T> getter,
        Consumer<@Nullable T> setter
    ) {
    }

    /**
     * An item of a combo box, {@code null} stands for no own value.
     */
    private record Choice<T>(@Nullable T value) {
    }

    private static final class Row<T> {
        private VirtualFile myFile;
        private @Nullable T myValue;
        private LocalizeValue myReadOnlyReason;

        private Row(VirtualFile file, @Nullable T value, LocalizeValue readOnlyReason) {
            myFile = file;
            myValue = value;
            myReadOnlyReason = readOnlyReason;
        }
    }

    private final class ValueEditor implements TableItemEditor<Row<T>, Choice<T>> {
        @RequiredUIAccess
        @Override
        public ValueComponent<Choice<T>> createComponent(Row<T> row) {
            T inheritedValue = getInheritedValue(row.myFile);
            ComboBox<Choice<T>> comboBox = createComboBox(createChoices(row.myValue));
            comboBox.setRenderer((presentation, item) -> {
                Choice<T> choice = item.getValue();
                if (choice != null) {
                    renderValue(presentation, choice.value(), inheritedValue, getNullText());
                }
            });
            comboBox.setValue(new Choice<>(row.myValue), false);
            return comboBox;
        }

        @RequiredUIAccess
        @Override
        public void commit(Row<T> row, @Nullable Choice<T> choice) {
            T oldValue = row.myValue;
            T newValue = choice == null ? null : choice.value();
            if (Objects.equals(oldValue, newValue)) {
                return;
            }

            row.myValue = newValue;

            // rows can't be changed while the table handles the editor of one of them
            UIAccess.current().give(() -> {
                UI ui = myUI;
                if (ui != null) {
                    ui.valueChanged(row, oldValue);
                }
            });
        }

        @Override
        public boolean isEditable(Row<T> row) {
            return row.myReadOnlyReason.isEmpty();
        }
    }

    private final class UI {
        private final MutableFlatDataModel<Row<T>> myRows = FlatDataModel.of(List.of());
        private final Table<Row<T>> myTable = Table.create(myRows);
        private final Map<DefaultValue<T>, ComboBox<Choice<T>>> myDefaultBoxes = new HashMap<>();
        private final DockLayout myLayout = DockLayout.create();

        @RequiredUIAccess
        private UI(Disposable uiDisposable) {
            myTable.setAllowMultipleSelect(true);
            myTable.setSpeedSearchConverter(row -> getPresentablePath(row.myFile));

            myTable.addColumn(getTargetTitle(), row -> row.myFile)
                .setRenderer((presentation, item, row) -> renderFile(presentation, row.myFile));

            myTable.addColumn(getMappingTitle(), row -> new Choice<>(row.myValue))
                .setWidth(VALUE_COLUMN_WIDTH)
                .setRenderer((presentation, item, row) -> {
                    renderValue(presentation, row.myValue, getInheritedValue(row.myFile), getNullText());
                    if (!row.myReadOnlyReason.isEmpty()) {
                        presentation.append(row.myReadOnlyReason.map(reason -> " (" + reason + ")"), TextAttribute.GRAYED);
                    }
                })
                .setEditor(new ValueEditor());

            RemoveAction<Row<T>> removeAction = new RemoveAction<>() {
                @RequiredUIAccess
                @Override
                public void actionPerformed(AnActionEvent e) {
                    removeRows(getSelectedValues(e));
                }
            };
            removeAction.registerCustomShortcutSet(RemoveAction.SHORTCUTS, myTable, uiDisposable);

            Component decorated = ToolbarDecoratorBuilderFactory.getInstance()
                .create(myTable)
                .addOrReplaceAction(new AddAction<Row<T>>() {
                    @RequiredUIAccess
                    @Override
                    protected void doAdd(AnActionEvent e) {
                        chooseFilesToAdd();
                    }
                })
                .addOrReplaceAction(removeAction)
                .addOrReplaceAction(new EditAction<Row<T>>() {
                    @RequiredUIAccess
                    @Override
                    protected void doEdit(Row<T> row, AnActionEvent e) {
                        chooseOtherFile(row);
                    }
                })
                .disableAction(UpMoveAction.class)
                .disableAction(DownMoveAction.class)
                .build();

            List<DefaultValue<T>> defaultValues = getDefaultValues();
            if (!defaultValues.isEmpty()) {
                FormBuilder form = FormBuilder.create();
                for (DefaultValue<T> defaultValue : defaultValues) {
                    ComboBox<Choice<T>> comboBox = createComboBox(createChoices(defaultValue.getter().get()));
                    comboBox.setRenderer((presentation, item) -> {
                        Choice<T> choice = item.getValue();
                        if (choice != null) {
                            renderValue(presentation, choice.value(), null, defaultValue.nullText());
                        }
                    });
                    myDefaultBoxes.put(defaultValue, comboBox);
                    form.addLabeled(LocalizeValue.join(defaultValue.name(), LocalizeValue.colon()), comboBox);
                }
                myLayout.top(form.build());
            }

            myLayout.center(decorated);

            LocalizeValue description = getDescription();
            if (!description.isEmpty()) {
                myLayout.bottom(HtmlLabel.create(description));
            }
        }

        @RequiredUIAccess
        private void reset() {
            myDefaultBoxes.forEach((defaultValue, comboBox) -> comboBox.setValue(new Choice<>(defaultValue.getter().get())));

            List<Row<T>> rows = new ArrayList<>();
            myMappings.getMappings().forEach((file, value) -> {
                if (file != null) {
                    rows.add(createRow(file, value));
                }
            });
            setRows(rows);
        }

        @RequiredUIAccess
        private void setRows(List<Row<T>> rows) {
            rows.sort(Comparator.comparing(row -> row.myFile.getPath(), StringUtil::naturalCompare));
            myRows.replaceAll(rows);
        }

        private List<Row<T>> getRows() {
            List<Row<T>> rows = new ArrayList<>();
            myRows.forEach(rows::add);
            return rows;
        }

        private @Nullable T getDefaultValue(DefaultValue<T> defaultValue) {
            Choice<T> choice = myDefaultBoxes.get(defaultValue).getValue();
            return choice == null ? null : choice.value();
        }

        private Map<VirtualFile, T> getMappings() {
            Map<VirtualFile, T> mappings = new HashMap<>();
            myRows.forEach(row -> {
                if (row.myValue != null) {
                    mappings.put(row.myFile, row.myValue);
                }
            });

            for (DefaultValue<T> defaultValue : myDefaultBoxes.keySet()) {
                T value = defaultValue.scope() == DefaultValueScope.PROJECT ? getDefaultValue(defaultValue) : null;
                if (value != null) {
                    mappings.put(null, value);
                }
            }
            return mappings;
        }

        /**
         * @return the value the file has now, so adding it changes nothing
         */
        private @Nullable T getCurrentValue(VirtualFile file) {
            // the deepest directory goes first
            for (Row<T> row : getRows().reversed()) {
                if (row.myValue != null && VirtualFileUtil.isAncestor(row.myFile, file, false)) {
                    return row.myValue;
                }
            }

            boolean inProject = ProjectFileIndex.getInstance(myProject).isInContent(file);
            for (DefaultValue<T> defaultValue : getDefaultValues()) {
                T value = defaultValue.scope() == DefaultValueScope.GLOBAL || inProject ? getDefaultValue(defaultValue) : null;
                if (value != null) {
                    return value;
                }
            }
            return myMappings.getDefaultMapping(file);
        }

        private @Nullable Row<T> findRow(VirtualFile file) {
            return getRows().stream().filter(row -> row.myFile.equals(file)).findFirst().orElse(null);
        }

        @RequiredUIAccess
        private void chooseFilesToAdd() {
            Row<T> selected = myTable.getSelectedItem();
            FileChooserDescriptor descriptor = new FileChooserDescriptor(true, true, true, true, true, true);
            FileChooser.chooseFiles(descriptor, myProject, selected == null ? null : selected.myFile)
                .whenCompleteAsync((files, error) -> {
                    if (error == null && files != null && myUI == this) {
                        addFiles(List.of(files));
                    }
                }, UIAccess.current());
        }

        @RequiredUIAccess
        private void addFiles(List<VirtualFile> files) {
            List<Row<T>> rows = getRows();
            for (VirtualFile file : files) {
                if (rows.stream().noneMatch(row -> row.myFile.equals(file))) {
                    rows.add(createRow(file, getCurrentValue(file)));
                }
            }
            setRows(rows);

            if (!files.isEmpty()) {
                select(findRow(files.getFirst()));
            }
        }

        @RequiredUIAccess
        private void chooseOtherFile(Row<T> row) {
            FileChooserDescriptor descriptor = new FileChooserDescriptor(true, true, true, true, true, false);
            FileChooser.chooseFile(descriptor, myProject, row.myFile).whenCompleteAsync((file, error) -> {
                if (error != null || file == null || myUI != this || !getRows().contains(row)) {
                    return;
                }

                Row<T> existing = findRow(file);
                if (existing != null) {
                    select(existing);
                    return;
                }

                T currentValue = getCurrentValue(file);
                row.myFile = file;
                row.myReadOnlyReason = getReadOnlyReason(file);
                setRows(getRows());
                select(row);
                valueChanged(row, currentValue);
            }, UIAccess.current());
        }

        @RequiredUIAccess
        private void removeRows(List<Row<T>> removed) {
            if (removed.isEmpty()) {
                return;
            }

            int index = removed.stream().mapToInt(myRows::indexOf).min().orElse(0);
            List<Row<T>> rows = getRows();
            rows.removeAll(removed);

            List<Row<T>> covered = findRowsBelow(rows, removed);
            askToOverride(covered).whenCompleteAsync((answer, error) -> {
                if (error != null || answer == ThreeState.UNSURE || myUI != this) {
                    return;
                }
                if (answer == ThreeState.YES) {
                    rows.removeAll(covered);
                }
                setRows(rows);

                if (!rows.isEmpty()) {
                    select(rows.get(Math.min(index, rows.size() - 1)));
                    myTable.focus();
                }
            }, UIAccess.current());
        }

        /**
         * @param oldValue is set again when the user does not want the new one
         */
        @RequiredUIAccess
        private void valueChanged(Row<T> row, @Nullable T oldValue) {
            confirmValue(row.myFile, row.myValue, TraverseUtil.getWindowAncestor(myTable)).whenCompleteAsync((confirmed, error) -> {
                if (myUI != this) {
                    return;
                }

                if (error != null || !confirmed) {
                    row.myValue = oldValue;
                    myRows.update(row);
                }
                else {
                    overrideRowsBelow(row, oldValue);
                }
            }, UIAccess.current());
        }

        @RequiredUIAccess
        private void overrideRowsBelow(Row<T> row, @Nullable T oldValue) {
            List<Row<T>> covered = findRowsBelow(getRows(), List.of(row));
            if (covered.isEmpty()) {
                return;
            }

            askToOverride(covered).whenCompleteAsync((answer, error) -> {
                if (myUI != this) {
                    return;
                }

                if (error != null || answer == ThreeState.UNSURE) {
                    row.myValue = oldValue;
                    myRows.update(row);
                }
                else if (answer == ThreeState.YES) {
                    List<Row<T>> rows = getRows();
                    rows.removeAll(covered);
                    setRows(rows);
                    select(row);
                }
            }, UIAccess.current());
        }

        private List<Row<T>> findRowsBelow(List<Row<T>> rows, List<Row<T>> parents) {
            List<Row<T>> result = new ArrayList<>();
            for (Row<T> row : rows) {
                if (parents.stream().anyMatch(parent -> VirtualFileUtil.isAncestor(parent.myFile, row.myFile, true))) {
                    result.add(row);
                }
            }
            return result;
        }

        /**
         * @return yes to remove the rows below, no to keep them, unsure to change nothing at all
         */
        @RequiredUIAccess
        private CompletableFuture<ThreeState> askToOverride(List<Row<T>> covered) {
            LocalizeValue question = getOverrideQuestion();
            if (covered.isEmpty() || question.isEmpty()) {
                return CompletableFuture.completedFuture(ThreeState.NO);
            }

            return MessageBoxBuilder.<ThreeState>create()
                .asWarning()
                .title(getOverrideTitle())
                .text(question)
                .button(MessageButtonRole.YES, LanguageLocalize.buttonOverride(), ThreeState.YES)
                .asDefaultButton()
                .button(MessageButtonRole.NO, LanguageLocalize.buttonDoNotOverride(), ThreeState.NO)
                .button(MessageButtonRole.CANCEL, ThreeState.UNSURE)
                .asExitButton()
                .showAsync(myTable);
        }

        @RequiredUIAccess
        private void select(@Nullable Row<T> row) {
            if (row != null) {
                myTable.deselectAll();
                myTable.select(row);
                myTable.scrollTo(row);
            }
        }

        @RequiredUIAccess
        private void selectFile(VirtualFile file) {
            Row<T> found = findRow(file);
            if (found == null) {
                for (Row<T> row : getRows()) {
                    if (VirtualFileUtil.isAncestor(row.myFile, file, true)) {
                        found = row;
                    }
                }
            }

            if (found == null) {
                addFiles(List.of(file));
            }
            else {
                select(found);
            }
        }
    }

    private static final int VALUE_COLUMN_WIDTH = 240;

    protected final Project myProject;
    protected final PerFileMappingsEx<T> myMappings;

    private @Nullable List<DefaultValue<T>> myDefaultValues;
    private @Nullable UI myUI;

    protected PerFileConfigurableBase(Project project, PerFileMappingsEx<T> mappings) {
        myProject = project;
        myMappings = mappings;
    }

    protected abstract LocalizeValue getValueText(T value);

    protected @Nullable Image getValueIcon(T value) {
        return null;
    }

    /**
     * The values to choose from, in the order they are shown.
     */
    protected List<T> getValues() {
        List<T> values = new ArrayList<>(myMappings.getAvailableValues());
        values.sort((o1, o2) -> StringUtil.naturalCompare(getValueText(o1).get(), getValueText(o2).get()));
        return values;
    }

    /**
     * Asked once. The mapping of the {@code null} file is the value of the project.
     */
    protected List<DefaultValue<T>> createDefaultValues() {
        return List.of(new DefaultValue<>(
            LanguageLocalize.perfileconfigurablebaseProjectMapping(getMappingTitle()),
            getNullText(),
            DefaultValueScope.PROJECT,
            () -> myMappings.getImmediateMapping(null),
            value -> myMappings.setMapping(null, value)
        ));
    }

    /**
     * @return what the file gets when it has no own value, if that is known better than from the directories above it
     */
    protected @Nullable T getInheritedValue(VirtualFile file) {
        return null;
    }

    /**
     * @return why the value of the file can't be changed, empty when it can
     */
    protected LocalizeValue getReadOnlyReason(VirtualFile file) {
        return LocalizeValue.empty();
    }

    /**
     * Asked when the user has chosen the value, before it is stored.
     *
     * @return false to go back to the value the file had
     */
    @RequiredUIAccess
    protected CompletableFuture<Boolean> confirmValue(VirtualFile file, @Nullable T value, @Nullable Window owner) {
        return CompletableFuture.completedFuture(true);
    }

    /**
     * A hint below the table, may be html.
     */
    protected LocalizeValue getDescription() {
        return LocalizeValue.empty();
    }

    protected LocalizeValue getTargetTitle() {
        return LanguageLocalize.perfileconfigurablebaseTargetTitle();
    }

    protected LocalizeValue getMappingTitle() {
        return LanguageLocalize.perfileconfigurablebaseMappingTitle();
    }

    protected LocalizeValue getNullText() {
        return LanguageLocalize.perfileconfigurablebaseNullText();
    }

    /**
     * @return what to ask when the value of a directory is changed and files below it have own ones, empty to keep those without asking
     */
    protected LocalizeValue getOverrideQuestion() {
        return LocalizeValue.empty();
    }

    protected LocalizeValue getOverrideTitle() {
        return LocalizeValue.empty();
    }

    private List<DefaultValue<T>> getDefaultValues() {
        List<DefaultValue<T>> defaultValues = myDefaultValues;
        if (defaultValues == null) {
            defaultValues = createDefaultValues();
            myDefaultValues = defaultValues;
        }
        return defaultValues;
    }

    private Row<T> createRow(VirtualFile file, @Nullable T value) {
        return new Row<>(file, value, getReadOnlyReason(file));
    }

    private List<Choice<T>> createChoices(@Nullable T current) {
        List<Choice<T>> choices = new ArrayList<>();
        choices.add(new Choice<>(null));
        getValues().forEach(value -> choices.add(new Choice<>(value)));

        // a value of a plugin which is gone
        Choice<T> currentChoice = new Choice<>(current);
        if (!choices.contains(currentChoice)) {
            choices.add(currentChoice);
        }
        return choices;
    }

    @RequiredUIAccess
    private ComboBox<Choice<T>> createComboBox(List<Choice<T>> choices) {
        ComboBox<Choice<T>> comboBox = ComboBox.create(choices);
        comboBox.setSpeedSearchConverter(choice -> {
            T value = choice.value();
            return value == null ? "" : getValueText(value).get();
        });
        return comboBox;
    }

    private void renderValue(TextItemPresentation presentation, @Nullable T value, @Nullable T inheritedValue, LocalizeValue nullText) {
        T shownValue = value == null ? inheritedValue : value;
        if (shownValue == null) {
            presentation.append(nullText, TextAttribute.GRAYED);
        }
        else {
            presentation.withIcon(getValueIcon(shownValue));
            presentation.append(getValueText(shownValue), value == null ? TextAttribute.GRAYED : TextAttribute.REGULAR);
        }
    }

    private void renderFile(TextItemPresentation presentation, VirtualFile file) {
        presentation.withIcon(VirtualFilePresentation.getIcon(file));

        String name = file.getName();
        String path = getPresentablePath(file);
        if (!name.isEmpty() && path.endsWith(name)) {
            presentation.append(path.substring(0, path.length() - name.length()), TextAttribute.GRAYED);
            presentation.append(name);
        }
        else {
            presentation.append(path);
        }
    }

    /**
     * The path from the directory of the project, when the file is below it.
     */
    private String getPresentablePath(VirtualFile file) {
        String path = file.getPath();
        String projectPath = myProject.getBasePath();
        boolean inProject = projectPath != null && FileUtil.isAncestor(projectPath, path, true);
        return FileUtil.toSystemDependentName(inProject ? "..." + path.substring(projectPath.length()) : path);
    }

    /**
     * Selects the row which sets the value of the file. It is added when there is none.
     */
    @RequiredUIAccess
    public void selectFile(VirtualFile file) {
        UI ui = myUI;
        if (ui != null) {
            ui.selectFile(file instanceof VirtualFileWindow window ? window.getDelegate() : file);
        }
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable uiDisposable) {
        UI ui = new UI(uiDisposable);
        myUI = ui;
        return ui.myLayout;
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        UI ui = myUI;
        if (ui == null) {
            return false;
        }

        for (DefaultValue<T> defaultValue : getDefaultValues()) {
            if (!Objects.equals(defaultValue.getter().get(), ui.getDefaultValue(defaultValue))) {
                return true;
            }
        }

        Map<VirtualFile, T> oldMappings = new HashMap<>(myMappings.getMappings());
        Map<VirtualFile, T> newMappings = ui.getMappings();
        // the value of the project is compared above
        oldMappings.remove(null);
        newMappings.remove(null);
        return !oldMappings.equals(newMappings);
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        UI ui = myUI;
        if (ui == null) {
            return;
        }

        myMappings.setMappings(ui.getMappings());
        for (DefaultValue<T> defaultValue : getDefaultValues()) {
            defaultValue.setter().accept(ui.getDefaultValue(defaultValue));
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        UI ui = myUI;
        if (ui != null) {
            ui.reset();
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myUI = null;
    }
}
