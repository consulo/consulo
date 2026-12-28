/*
 * Copyright 2013-2025 consulo.io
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
package consulo.credentialStorage.impl.internal.keePass;

import consulo.credentialStorage.localize.CredentialStorageLocalize;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.ui.*;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.LabeledBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.function.Function;

/**
 * @author VISTALL
 * @since 2025-04-04
 */
public class SetMainPasswordDialogDescriptor extends DialogDescriptor {
    public record NewMasterPasswordResult(byte[] password) implements DialogValue {
    }

    private final PasswordBox myPasswordBox = PasswordBox.create();
    private final Function<byte[], LocalizeValue> myOkHandler;
    private final LocalizeValue myTopNote;

    public SetMainPasswordDialogDescriptor(LocalizeValue title, Function<byte[], LocalizeValue> okHandler, LocalizeValue topNote) {
        super(title);
        myOkHandler = okHandler;
        myTopNote = topNote;
    }

    @Override
    @RequiredUIAccess
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        if (value instanceof NewMasterPasswordResult newMasterPasswordResult) {
            LocalizeValue error = myOkHandler.apply(newMasterPasswordResult.password());
            if (error.isNotEmpty())  {
                MessageBoxes.okError(error).showAsync(window);
                return false;
            }
        }

        return super.canHandle(action, value);
    }

    @Override
    public DialogValue getOkValue() {
        return new NewMasterPasswordResult(StringUtil.notNullize(myPasswordBox.getValue()).getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return !StringUtil.isEmpty(myPasswordBox.getValue());
    }

    @Override
    @RequiredUIAccess
    public Component createCenterComponent(Disposable uiDisposable) {
        myPasswordBox.addValueListener(event -> updateOkButtonState());

        VerticalLayout layout = VerticalLayout.create();
        if (myTopNote.isNotEmpty()) {
            layout.add(Label.create(myTopNote));
        }
        layout.add(LabeledBuilder.filled(CredentialStorageLocalize.keePassRowMasterPassword(), myPasswordBox));
        
        return layout;
    }

    @Override
    @RequiredUIAccess
    public Component getPreferredFocusedComponent() {
        return myPasswordBox;
    }
}
