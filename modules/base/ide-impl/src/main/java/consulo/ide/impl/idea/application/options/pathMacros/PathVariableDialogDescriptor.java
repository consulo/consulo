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

import consulo.application.localize.ApplicationLocalize;
import consulo.component.store.internal.PathMacrosService;
import consulo.disposer.Disposable;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.MessageBoxes;
import consulo.ui.TextBox;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.function.Predicate;

/**
 * Asks for the name and the value of a path variable.
 *
 * @author dsl
 */
class PathVariableDialogDescriptor extends DialogDescriptor {
    private final Predicate<String> myNameUsed;
    private PathVariable myVariable;

    private @Nullable TextBox myNameBox;
    private FileChooserTextBoxBuilder.@Nullable Controller myValueController;

    /**
     * @param nameUsed whether another variable has the name already
     */
    PathVariableDialogDescriptor(LocalizeValue title, PathVariable variable, Predicate<String> nameUsed) {
        super(title);
        myVariable = variable;
        myNameUsed = nameUsed;
    }

    @Override
    public String getHelpId() {
        return PathMacroConfigurable.ID;
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(30, 12);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        TextBox nameBox = TextBox.create(myVariable.name());
        nameBox.addValueListener(event -> updateOkButtonState());
        myNameBox = nameBox;

        FileChooserTextBoxBuilder.Controller valueController = FileChooserTextBoxBuilder.create(null)
            .fileChooserDescriptor(new FileChooserDescriptor(false, true, true, false, true, false))
            .uiDisposable(uiDisposable)
            .build();
        valueController.setValue(myVariable.value());
        valueController.getComponent().addValueListener(event -> updateOkButtonState());
        myValueController = valueController;

        return FormBuilder.create()
            .addLabeled(ApplicationLocalize.editboxPathMacroName(), nameBox)
            .addLabeled(ApplicationLocalize.editboxPathMacroValue(), valueController.getComponent())
            .build();
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component getPreferredFocusedComponent() {
        return myNameBox;
    }

    @Override
    public boolean doUpdateOkButtonState() {
        TextBox nameBox = myNameBox;
        FileChooserTextBoxBuilder.Controller valueController = myValueController;
        if (nameBox == null || valueController == null) {
            return false;
        }

        String name = StringUtil.notNullize(nameBox.getValue()).trim();
        String value = valueController.getValue().trim();
        return !name.isEmpty()
            && PathMacrosService.MACRO_PATTERN.matcher("$" + name + "$").matches()
            && !value.isEmpty()
            && !value.equals("/");
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value) {
        TextBox nameBox = myNameBox;
        FileChooserTextBoxBuilder.Controller valueController = myValueController;
        if (!(action instanceof DialogOkAction) || nameBox == null || valueController == null) {
            return true;
        }

        String name = StringUtil.notNullize(nameBox.getValue()).trim();
        if (myNameUsed.test(name)) {
            MessageBoxes.okError(ApplicationLocalize.errorVariableAlreadyExists(name)).title(getTitle()).showAsync(nameBox);
            return false;
        }

        myVariable = new PathVariable(name, normalize(valueController.getValue().trim()));
        return true;
    }

    private static String normalize(String path) {
        File file = new File(path);
        if (file.isAbsolute()) {
            try {
                return file.getCanonicalPath();
            }
            catch (IOException ignored) {
            }
        }
        return path;
    }

    PathVariable getVariable() {
        return myVariable;
    }
}
