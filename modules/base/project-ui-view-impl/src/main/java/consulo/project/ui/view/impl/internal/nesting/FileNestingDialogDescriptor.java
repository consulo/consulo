// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.project.ui.view.impl.internal.nesting;

import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.project.ui.view.localize.ProjectUIViewLocalize;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextBox;
import consulo.ui.ValueComponent;
import consulo.ui.WidthAndHeight;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Whether files are nested in the project view, and the suffixes of the names after which they are.
 */
final class FileNestingDialogDescriptor extends DialogDescriptor {
    private static final Comparator<ProjectViewFileNestingService.NestingRule> RULE_COMPARATOR =
        Comparator.comparing(o -> o.getParentFileSuffix() + " " + o.getChildFileSuffix());

    private static final int PARENT_COLUMN_WIDTH = 160;

    /**
     * All rules of one parent. Rows can have the same text while they are edited, so they are told apart by identity.
     */
    private static final class Row {
        private String myParentSuffix;

        private String myChildSuffixes; // semicolon-separated, space symbols around each suffix are ignored

        private Row(String parentSuffix, String childSuffixes) {
            myParentSuffix = parentSuffix;
            myChildSuffixes = childSuffixes;
        }

        private List<String> getChildSuffixes() {
            return StringUtil.split(myChildSuffixes, ";").stream().map(String::trim).filter(suffix -> !suffix.isEmpty()).toList();
        }
    }

    private record TextEditor(Function<Row, String> getter, BiConsumer<Row, String> setter) implements TableItemEditor<Row, String> {
        @RequiredUIAccess
        @Override
        public ValueComponent<String> createComponent(Row row) {
            return TextBox.create(getter.apply(row));
        }

        @RequiredUIAccess
        @Override
        public void commit(Row row, @Nullable String value) {
            setter.accept(row, StringUtil.notNullize(value).trim());
        }
    }

    private final class ResetToDefaultAction extends DumbAwareAction {
        private ResetToDefaultAction() {
            super(ProjectUIViewLocalize.fileNestingResetToDefaultButton());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            myTable.stopEditing();
            myRows.replaceAll(createRows(ProjectViewFileNestingService.loadDefaultNestingRules()));
        }
    }

    private final CheckBox myUseRulesBox;
    private final MutableFlatDataModel<Row> myRows;
    private final Table<Row> myTable;

    @RequiredUIAccess
    FileNestingDialogDescriptor(boolean useRules, Collection<ProjectViewFileNestingService.NestingRule> rules) {
        super(ProjectUIViewLocalize.fileNestingDialogTitle());
        myUseRulesBox = CheckBox.create(ProjectUIViewLocalize.fileNestingFeatureEnabledCheckbox(), useRules);
        myRows = FlatDataModel.of(createRows(rules));

        myTable = Table.create(myRows);
        myTable.addColumn(ProjectUIViewLocalize.parentFileSuffixColumnName(), row -> row.myParentSuffix)
            .setWidth(PARENT_COLUMN_WIDTH)
            .setEditor(new TextEditor(row -> row.myParentSuffix, (row, value) -> row.myParentSuffix = value));
        myTable.addColumn(ProjectUIViewLocalize.childFileSuffixColumnName(), row -> row.myChildSuffixes)
            .setEditor(new TextEditor(row -> row.myChildSuffixes, (row, value) -> row.myChildSuffixes = value));
    }

    private static List<Row> createRows(Collection<ProjectViewFileNestingService.NestingRule> rules) {
        SortedMap<String, Row> rows = new TreeMap<>();
        for (ProjectViewFileNestingService.NestingRule rule : ContainerUtil.sorted(rules, RULE_COMPARATOR)) {
            Row row = rows.get(rule.getParentFileSuffix());
            if (row == null) {
                rows.put(rule.getParentFileSuffix(), new Row(rule.getParentFileSuffix(), rule.getChildFileSuffix()));
            }
            else {
                row.myChildSuffixes += "; " + rule.getChildFileSuffix();
            }
        }
        return List.copyOf(rows.values());
    }

    @Override
    public String getHelpId() {
        return "project.view.file.nesting.dialog";
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(45, 32);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        DockLayout rulesLayout = DockLayout.create(Space.SMALL);
        rulesLayout.top(Label.create(ProjectUIViewLocalize.fileNestingTableTitle()));
        rulesLayout.center(
            ToolbarDecoratorBuilderFactory.getInstance()
                .create(myTable)
                .addOrReplaceAction(new AddAction<Row>() {
                    @RequiredUIAccess
                    @Override
                    protected void doAdd(AnActionEvent e) {
                        addRow();
                    }
                })
                .disableAction(EditAction.class)
                .disableAction(UpMoveAction.class)
                .disableAction(DownMoveAction.class)
                .build()
        );
        rulesLayout.setEnabledRecursive(isUseRules());
        myUseRulesBox.addValueListener(event -> rulesLayout.setEnabledRecursive(isUseRules()));

        DockLayout layout = DockLayout.create(Space.LARGE);
        layout.top(myUseRulesBox);
        layout.center(rulesLayout);
        return layout;
    }

    @Override
    public AnAction[] createActions(boolean inverseOrder) {
        return ArrayUtil.prepend(new ResetToDefaultAction(), super.createActions(inverseOrder));
    }

    @RequiredUIAccess
    private void addRow() {
        myTable.stopEditing();

        Row row = new Row("", "");
        myRows.add(row);
        myTable.deselectAll();
        myTable.select(row);
        myTable.scrollTo(row);
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        if (value != getOkValue()) {
            return true;
        }

        myTable.stopEditing();
        if (!isUseRules()) {
            return true;
        }

        LocalizeValue problem = findProblem();
        if (problem.isEmpty()) {
            return true;
        }
        MessageBoxes.okError(problem).showAsync(window);
        return false;
    }

    private LocalizeValue findProblem() {
        int number = 0;
        for (Row row : myRows) {
            number++;
            if (row.myParentSuffix.isEmpty()) {
                return ProjectUIViewLocalize.dialogMessageParentFileSuffixMustBeEmptySeeRow(number);
            }
            List<String> childSuffixes = row.getChildSuffixes();
            if (childSuffixes.isEmpty()) {
                return ProjectUIViewLocalize.dialogMessageChildFileSuffixMustBeEmptySeeRow(number);
            }
            if (childSuffixes.contains(row.myParentSuffix)) {
                return ProjectUIViewLocalize.dialogMessageParentChildFileSuffixesMustBeEqualSeeRow(row.myParentSuffix, number);
            }
        }
        return LocalizeValue.empty();
    }

    @RequiredUIAccess
    boolean isUseRules() {
        return Boolean.TRUE.equals(myUseRulesBox.getValue());
    }

    List<ProjectViewFileNestingService.NestingRule> getRules() {
        SortedSet<ProjectViewFileNestingService.NestingRule> rules = new TreeSet<>(RULE_COMPARATOR);
        for (Row row : myRows) {
            for (String childSuffix : row.getChildSuffixes()) {
                rules.add(new ProjectViewFileNestingService.NestingRule(row.myParentSuffix, childSuffix));
            }
        }
        return new ArrayList<>(rules);
    }
}
