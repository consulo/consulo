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
package consulo.ide.impl.ui;

import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ide.impl.idea.ide.highlighter.custom.impl.CustomFileTypeEditor;
import consulo.language.impl.internal.fileType.AbstractFileType;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.MessageBoxes;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogOkAction;
import org.jspecify.annotations.Nullable;

/**
 * Edits a custom file type - the only kind the user can change.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
class CustomFileTypeDialogDescriptor extends DialogDescriptor {
    private final AbstractFileType myFileType;
    private @Nullable CustomFileTypeEditor myEditor;

    CustomFileTypeDialogDescriptor(LocalizeValue title, AbstractFileType fileType) {
        super(title);
        myFileType = fileType;
    }

    @Override
    public String getHelpId() {
        return "reference.dialogs.newfiletype";
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(39, 34);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        CustomFileTypeEditor editor = new CustomFileTypeEditor();
        Disposer.register(uiDisposable, editor);
        myEditor = editor;

        Component component = editor.getUIComponent();
        editor.resetFrom(myFileType);
        return component;
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value) {
        CustomFileTypeEditor editor = myEditor;
        if (!(action instanceof DialogOkAction) || editor == null) {
            return true;
        }

        try {
            editor.applyTo(myFileType);
            return true;
        }
        catch (ConfigurationException e) {
            MessageBoxes.okError(LocalizeValue.of(e)).title(e.getTitle()).showAsync(editor.getUIComponent());
            return false;
        }
    }
}
