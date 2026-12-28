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
package consulo.ide.impl.idea.ide.actionMacro;

import consulo.ide.localize.IdeLocalize;
import consulo.ui.Component;
import consulo.ui.InputBoxBuilder;
import consulo.ui.ListBox;
import consulo.ui.MessageBoxes;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Shortcut;
import consulo.ui.ex.internal.KeymapManagerEx;
import consulo.ui.ex.keymap.Keymap;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The recorded macros with the steps of the selected one. Macros can be renamed and removed, their steps only removed.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
final class ActionMacrosPanel {
    /**
     * A macro as it is edited, and the name it has now.
     */
    private record MacroRow(String storedName, ActionMacro macro) {
        @Override
        public boolean equals(@Nullable Object o) {
            return this == o;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }
    }

    /**
     * Steps can be equal, so the rows are told apart by identity.
     */
    private static final class StepRow {
        private final ActionMacro.ActionDescriptor myStep;

        private StepRow(ActionMacro.ActionDescriptor step) {
            myStep = step;
        }
    }

    private final MutableFlatDataModel<MacroRow> myMacros = FlatDataModel.of(List.of());
    private final MutableFlatDataModel<StepRow> mySteps = FlatDataModel.of(List.of());
    private final ListBox<MacroRow> myMacroBox = ListBox.create(myMacros);
    private final ListBox<StepRow> myStepBox = ListBox.create(mySteps);
    private final TwoComponentSplitLayout myLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);

    @RequiredUIAccess
    ActionMacrosPanel() {
        myMacroBox.setRenderer((presentation, item) -> {
            MacroRow row = item.getValue();
            if (row != null) {
                presentation.append(row.macro().getName());
            }
        });
        myMacroBox.addValueListener(event -> showSteps());
        myStepBox.setRenderer((presentation, item) -> {
            StepRow row = item.getValue();
            if (row != null) {
                presentation.append(row.myStep.toString());
            }
        });

        myLayout.setProportion(50);
        myLayout.setFirstComponent(
            ToolbarDecoratorBuilderFactory.getInstance()
                .create(myMacroBox)
                .disableAction(AddAction.class)
                .disableAction(UpMoveAction.class)
                .disableAction(DownMoveAction.class)
                .addOrReplaceAction(new EditAction<>() {
                    @RequiredUIAccess
                    @Override
                    protected void doEdit(MacroRow row, AnActionEvent e) {
                        rename(row);
                    }
                })
                .build()
        );
        myLayout.setSecondComponent(
            ToolbarDecoratorBuilderFactory.getInstance()
                .create(myStepBox)
                .disableAction(AddAction.class)
                .disableAction(EditAction.class)
                .disableAction(UpMoveAction.class)
                .disableAction(DownMoveAction.class)
                .addOrReplaceAction(new RemoveAction<>() {
                    @RequiredUIAccess
                    @Override
                    protected void doRemove(StepRow row, AnActionEvent e) {
                        removeStep(row);
                    }
                })
                .build()
        );
    }

    Component getComponent() {
        return myLayout;
    }

    @RequiredUIAccess
    private void showSteps() {
        MacroRow row = myMacroBox.getValue();
        mySteps.replaceAll(row == null ? List.of() : Arrays.stream(row.macro().getActions()).map(StepRow::new).toList());
        if (mySteps.getSize() > 0) {
            myStepBox.setValueByIndex(0);
        }
    }

    @RequiredUIAccess
    private void removeStep(StepRow step) {
        MacroRow macro = myMacroBox.getValue();
        int index = mySteps.indexOf(step);
        if (macro == null || index < 0) {
            return;
        }

        macro.macro().deleteAction(index);
        mySteps.remove(step);
        if (mySteps.getSize() > 0) {
            myStepBox.setValueByIndex(Math.min(index, mySteps.getSize() - 1));
        }
    }

    @RequiredUIAccess
    private void rename(MacroRow row) {
        InputBoxBuilder.text()
            .title(IdeLocalize.titleRenameMacro())
            .text(IdeLocalize.promptEnterNewName())
            .asQuestion()
            .value(row.macro().getName())
            .showAsync(myLayout)
            .whenComplete((name, error) -> {
                if (error == null && !name.isEmpty() && !name.equals(row.macro().getName())) {
                    rename(row, name);
                }
            });
    }

    @RequiredUIAccess
    private void rename(MacroRow row, String name) {
        MacroRow other = findMacro(name);
        if (other == null) {
            setName(row, name);
            return;
        }

        MessageBoxes.yesNo()
            .text(IdeLocalize.messageMacroExists(name))
            .asWarning()
            .title(IdeLocalize.titleMacroNameAlreadyUsed())
            .showAsync(myLayout)
            .whenComplete((replace, error) -> {
                if (Boolean.TRUE.equals(replace)) {
                    myMacros.remove(other);
                    setName(row, name);
                }
            });
    }

    private @Nullable MacroRow findMacro(String name) {
        for (MacroRow row : myMacros) {
            if (row.macro().getName().equals(name)) {
                return row;
            }
        }
        return null;
    }

    @RequiredUIAccess
    private void setName(MacroRow row, String name) {
        row.macro().setName(name);

        List<MacroRow> rows = getRows();
        myMacros.replaceAll(rows);
        myMacroBox.setValue(row);
    }

    private List<MacroRow> getRows() {
        List<MacroRow> rows = new ArrayList<>(myMacros.getSize());
        for (MacroRow row : myMacros) {
            rows.add(row);
        }
        return rows;
    }

    @RequiredUIAccess
    void reset() {
        List<MacroRow> rows = new ArrayList<>();
        for (ActionMacro macro : ActionMacroManager.getInstance().getAllMacros()) {
            rows.add(new MacroRow(macro.getName(), macro.copy()));
        }
        myMacros.replaceAll(rows);
        if (!rows.isEmpty()) {
            myMacroBox.setValueByIndex(0);
        }
        showSteps();
    }

    boolean isModified() {
        List<ActionMacro> macros = getRows().stream().map(MacroRow::macro).toList();
        return !macros.equals(List.of(ActionMacroManager.getInstance().getAllMacros()));
    }

    @RequiredUIAccess
    void apply() {
        ActionMacroManager manager = ActionMacroManager.getInstance();
        List<MacroRow> rows = getRows();
        updateShortcuts(manager.getAllMacros(), rows);

        manager.removeAllMacros();
        for (MacroRow row : rows) {
            manager.addMacro(row.macro());
        }
        manager.registerActions();
        reset();
    }

    /**
     * A macro which was renamed keeps its shortcuts, they are stored by its name.
     */
    private static void updateShortcuts(ActionMacro[] storedMacros, List<MacroRow> rows) {
        Set<String> keptNames = new HashSet<>();
        for (MacroRow row : rows) {
            if (row.storedName().equals(row.macro().getName())) {
                keptNames.add(row.storedName());
            }
        }

        for (Keymap keymap : KeymapManagerEx.getInstanceEx().getAllKeymaps()) {
            Map<MacroRow, Shortcut[]> shortcuts = new HashMap<>();
            for (MacroRow row : rows) {
                if (!keptNames.contains(row.storedName())) {
                    shortcuts.put(row, keymap.getShortcuts(ActionMacro.MACRO_ACTION_PREFIX + row.storedName()));
                }
            }
            for (ActionMacro macro : storedMacros) {
                if (!keptNames.contains(macro.getName())) {
                    keymap.removeAllActionShortcuts(macro.getActionId());
                }
            }
            shortcuts.forEach((row, rowShortcuts) -> {
                for (Shortcut shortcut : rowShortcuts) {
                    keymap.addShortcut(row.macro().getActionId(), shortcut);
                }
            });
        }
    }
}
