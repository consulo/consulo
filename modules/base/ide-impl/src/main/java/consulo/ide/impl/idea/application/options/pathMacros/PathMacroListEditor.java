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
package consulo.ide.impl.idea.application.options.pathMacros;

import consulo.application.Application;
import consulo.application.localize.ApplicationLocalize;
import consulo.application.macro.PathMacros;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.Table;
import consulo.ui.TextAttribute;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.style.ComponentColors;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * The path variables of the user, and the names of the ones which are not reported when they are not defined.
 *
 * @author dsl
 */
public class PathMacroListEditor {
    private static final Comparator<PathVariable> COMPARATOR = Comparator.comparing(PathVariable::name);

    private final PathMacros myPathMacros = PathMacros.getInstance();
    private final Collection<String> myUndefinedNames;

    private final MutableFlatDataModel<PathVariable> myVariables = FlatDataModel.of(List.of());
    private final Table<PathVariable> myTable;
    private final TextBox myIgnoredBox;
    private final DockLayout myRootLayout;

    @RequiredUIAccess
    public PathMacroListEditor() {
        this(List.of());
    }

    /**
     * @param undefinedNames the names of the variables which are used, but not defined
     */
    @RequiredUIAccess
    public PathMacroListEditor(Collection<String> undefinedNames) {
        myUndefinedNames = undefinedNames;

        myTable = Table.create(myVariables);
        myTable.setAllowMultipleSelect(true);
        myTable.setSpeedSearchConverter(PathVariable::name);
        myTable.addColumn(ApplicationLocalize.columnName(), variable -> variable)
            .setRenderer((presentation, item) -> {
                PathVariable variable = item.getValue();
                if (variable != null) {
                    presentation.append(
                        LocalizeValue.of(variable.name()),
                        variable.isDefined() ? TextAttribute.REGULAR : TextAttribute.ERROR
                    );
                }
            });
        myTable.addColumn(ApplicationLocalize.columnValue(), PathVariable::value);
        myTable.addDoubleClickListener(event -> {
            PathVariable selected = myTable.getSelectedItem();
            if (selected != null) {
                edit(selected);
            }
        });

        myIgnoredBox = TextBox.create();
        Label ignoredHint = Label.create(ApplicationLocalize.labelIgnoredPathVariablesHint());
        ignoredHint.setForegroundColor(ComponentColors.DISABLED_TEXT);

        myRootLayout = DockLayout.create(Space.LARGE);
        myRootLayout.center(
            ToolbarDecoratorBuilderFactory.getInstance()
                .create(myTable)
                .addOrReplaceAction(new AddVariableAction())
                .addOrReplaceAction(new RemoveVariableAction())
                .addOrReplaceAction(new EditVariableAction())
                .disableAction(UpMoveAction.class)
                .disableAction(DownMoveAction.class)
                .build()
        );
        myRootLayout.bottom(
            FormBuilder.create()
                .addLabeled(ApplicationLocalize.labelIgnoredPathVariables(), myIgnoredBox)
                .addLabeled(LocalizeValue.empty(), ignoredHint)
                .build()
        );

        reset();
    }

    public Component getComponent() {
        return myRootLayout;
    }

    private List<PathVariable> getStoredVariables() {
        List<PathVariable> variables = new ArrayList<>();
        for (String name : myPathMacros.getUserMacroNames()) {
            variables.add(new PathVariable(name, StringUtil.notNullize(myPathMacros.getValue(name)).replace('/', File.separatorChar)));
        }
        for (String name : myUndefinedNames) {
            variables.add(new PathVariable(name, ""));
        }
        variables.sort(COMPARATOR);
        return variables;
    }

    private List<PathVariable> getVariables() {
        List<PathVariable> variables = new ArrayList<>();
        for (PathVariable variable : myVariables) {
            variables.add(variable);
        }
        return variables;
    }

    private List<String> getIgnoredNames() {
        List<String> names = new ArrayList<>();
        for (String name : StringUtil.split(StringUtil.notNullize(myIgnoredBox.getValue()), ";")) {
            String trimmed = name.trim();
            if (!trimmed.isEmpty()) {
                names.add(trimmed);
            }
        }
        return names;
    }

    @RequiredUIAccess
    public void reset() {
        myVariables.replaceAll(getStoredVariables());
        myIgnoredBox.setValue(StringUtil.join(myPathMacros.getIgnoredMacroNames(), ";"));
    }

    public boolean isModified() {
        return !getVariables().equals(getStoredVariables())
            || !getIgnoredNames().equals(List.copyOf(myPathMacros.getIgnoredMacroNames()));
    }

    @RequiredUIAccess
    public void commit() {
        List<PathVariable> variables = getVariables();
        List<String> ignoredNames = getIgnoredNames();
        Application.get().runWriteAction(() -> {
            myPathMacros.removeAllMacros();
            for (PathVariable variable : variables) {
                if (variable.isDefined()) {
                    String path = variable.value().replace(File.separatorChar, '/');
                    myPathMacros.setMacro(variable.name(), StringUtil.trimEnd(path, "/"));
                }
            }
            myPathMacros.setIgnoredMacroNames(ignoredNames);
        });
    }

    private boolean isNameUsed(String name, @Nullable PathVariable except) {
        if (myPathMacros.getSystemMacroNames().contains(name)) {
            return true;
        }
        for (PathVariable variable : myVariables) {
            if (variable != except && variable.name().equals(name)) {
                return true;
            }
        }
        return false;
    }

    @RequiredUIAccess
    private void showDialog(PathVariableDialogDescriptor descriptor, @RequiredUIAccess Consumer<PathVariable> consumer) {
        Application.get().getInstance(DialogService.class)
            .build(myTable, descriptor)
            .showAsync()
            .whenComplete((value, error) -> {
                if (error == null) {
                    consumer.accept(descriptor.getVariable());
                }
            });
    }

    @RequiredUIAccess
    private void replaceAndSelect(List<PathVariable> variables, PathVariable toSelect) {
        variables.sort(COMPARATOR);
        myVariables.replaceAll(variables);
        myTable.deselectAll();
        myTable.select(toSelect);
        myTable.scrollTo(toSelect);
    }

    @RequiredUIAccess
    private void edit(PathVariable variable) {
        showDialog(
            new PathVariableDialogDescriptor(ApplicationLocalize.titleEditVariable(), variable, name -> isNameUsed(name, variable)),
            edited -> {
                List<PathVariable> variables = getVariables();
                variables.remove(variable);
                variables.add(edited);
                replaceAndSelect(variables, edited);
            }
        );
    }

    private class AddVariableAction extends AddAction<PathVariable> {
        @RequiredUIAccess
        @Override
        protected void doAdd(AnActionEvent e) {
            showDialog(
                new PathVariableDialogDescriptor(
                    ApplicationLocalize.titleAddVariable(),
                    new PathVariable("", ""),
                    name -> isNameUsed(name, null)
                ),
                added -> {
                    List<PathVariable> variables = getVariables();
                    variables.add(added);
                    replaceAndSelect(variables, added);
                }
            );
        }
    }

    private class RemoveVariableAction extends RemoveAction<PathVariable> {
        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            for (PathVariable variable : List.copyOf(getSelectedValues(e))) {
                myVariables.remove(variable);
            }
        }
    }

    private class EditVariableAction extends EditAction<PathVariable> {
        @RequiredUIAccess
        @Override
        protected void doEdit(PathVariable variable, AnActionEvent e) {
            edit(variable);
        }
    }
}
