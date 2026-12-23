/*
 * Copyright 2000-2010 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.changeSignature;

import consulo.disposer.Disposable;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.Space;
import consulo.ui.TextAttribute;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.RadioUpDownListener;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * Asks how a call site fills in a new parameter which has no default value: leave it blank, take the single variable
 * of its type found there, or use the given value.
 *
 * @author anna
 * @since 2010-09-13
 */
public class DefaultValueChooser extends DialogDescriptor {
    private enum Choice {
        BLANK,
        FEEL_LUCKY,
        VALUE
    }

    private final Project myProject;
    private final String myDefaultValue;

    private @Nullable RadioGroup<Choice> myChoiceGroup;
    private @Nullable TextBox myValueBox;
    private @Nullable RadioButton myBlankButton;

    public DefaultValueChooser(Project project, String name, String defaultValue) {
        super(RefactoringLocalize.changeSignatureDefaultValueTitle(name));
        myProject = project;
        myDefaultValue = defaultValue;
    }

    /**
     * @return whether the user chose a value - read it with {@link #feelLucky()} and {@link #getDefaultValue()}
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> showAsync() {
        return myProject.getApplication()
            .getInstance(DialogService.class)
            .build(myProject, this)
            .showAsync()
            .handle((value, error) -> error == null && value != null);
    }

    public boolean feelLucky() {
        RadioGroup<Choice> choiceGroup = myChoiceGroup;
        return choiceGroup != null && choiceGroup.getValue() == Choice.FEEL_LUCKY;
    }

    public String getDefaultValue() {
        RadioGroup<Choice> choiceGroup = myChoiceGroup;
        TextBox valueBox = myValueBox;
        if (choiceGroup == null || valueBox == null || choiceGroup.getValue() == Choice.BLANK) {
            return "";
        }
        return valueBox.getValueOrError();
    }

    @Override
    @RequiredUIAccess
    public Component createCenterComponent(Disposable uiDisposable) {
        VerticalLayout layout = VerticalLayout.create(Space.SMALL);

        RadioGroup<Choice> choiceGroup = RadioGroup.create();
        myChoiceGroup = choiceGroup;

        RadioButton blankButton = choiceGroup.newButton(RefactoringLocalize.changeSignatureLeaveBlankDefaultValue(), Choice.BLANK);
        myBlankButton = blankButton;
        RadioButton feelLuckyButton = choiceGroup.newButton(RefactoringLocalize.changeSignatureFeelLucky(), Choice.FEEL_LUCKY);
        RadioButton valueButton = choiceGroup.newButton(RefactoringLocalize.changeSignatureUseSelectedValue(), Choice.VALUE);
        RadioUpDownListener.registerListener(blankButton, feelLuckyButton, valueButton);

        TextBox valueBox = TextBox.create(myDefaultValue);
        valueBox.setEnabled(false);
        myValueBox = valueBox;

        layout.add(blankButton);
        layout.add(description(RefactoringLocalize.changeSignatureLeaveBlankDescription()));
        layout.add(feelLuckyButton);
        layout.add(description(RefactoringLocalize.changeSignatureFeelLuckyDescription()));
        layout.add(valueButton);
        layout.add(indent(valueBox));

        choiceGroup.setValue(Choice.BLANK);
        choiceGroup.addValueListener(choice -> {
            boolean useValue = choice == Choice.VALUE;
            valueBox.setEnabled(useValue);
            if (useValue) {
                valueBox.selectAll();
                valueBox.focus();
            }
        });
        return layout;
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myBlankButton;
    }

    @RequiredUIAccess
    private static Component description(LocalizeValue text) {
        VerticalLayout lines = VerticalLayout.create(Space.NONE);
        for (String line : text.get().split("\n")) {
            Label label = Label.create(LocalizeValue.of(line));
            label.setForegroundColor(TextAttribute.GRAYED.getForegroundColor());
            lines.add(label);
        }
        return indent(lines);
    }

    @RequiredUIAccess
    private static Component indent(Component component) {
        component.paddingBuilder().leftSet(Space.XX_LARGE).apply();
        return component;
    }
}
