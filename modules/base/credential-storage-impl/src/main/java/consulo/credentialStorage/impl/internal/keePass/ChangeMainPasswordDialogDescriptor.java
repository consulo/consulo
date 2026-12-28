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
package consulo.credentialStorage.impl.internal.keePass;

import consulo.credentialStorage.localize.CredentialStorageLocalize;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.PasswordBox;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.style.ComponentColors;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.function.BiFunction;

/**
 * Asks for the current password too, when it is not stored.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
final class ChangeMainPasswordDialogDescriptor extends DialogDescriptor {
    private final BiFunction<byte[], byte[], LocalizeValue> myOkHandler;
    private final PasswordBox myCurrentPasswordBox = PasswordBox.create();
    private final PasswordBox myNewPasswordBox = PasswordBox.create();

    /**
     * @param okHandler gets the current and the new password, and returns the error or an empty value
     */
    ChangeMainPasswordDialogDescriptor(BiFunction<byte[], byte[], LocalizeValue> okHandler) {
        super(CredentialStorageLocalize.settingsPasswordChangeMasterPassword());
        myOkHandler = okHandler;
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        myCurrentPasswordBox.addValueListener(event -> updateOkButtonState());
        myNewPasswordBox.addValueListener(event -> updateOkButtonState());

        Label comment = Label.create(CredentialStorageLocalize.keePassRowComment());
        comment.setForegroundColor(ComponentColors.DISABLED_TEXT);

        FormBuilder builder = FormBuilder.create()
            .addLabeled(CredentialStorageLocalize.keePassRowCurrentPassword(), myCurrentPasswordBox)
            .addLabeled(CredentialStorageLocalize.keePassRowNewPassword(), myNewPasswordBox);
        builder.addBottom(comment);
        return builder.build();
    }

    @RequiredUIAccess
    @Override
    public Component getPreferredFocusedComponent() {
        return myCurrentPasswordBox;
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return !StringUtil.isEmpty(myCurrentPasswordBox.getValue()) && !StringUtil.isEmpty(myNewPasswordBox.getValue());
    }

    private static byte[] getPassword(PasswordBox box) {
        return StringUtil.notNullize(box.getValue()).getBytes(StandardCharsets.UTF_8);
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        if (value != getOkValue()) {
            return true;
        }

        LocalizeValue error = myOkHandler.apply(getPassword(myCurrentPasswordBox), getPassword(myNewPasswordBox));
        if (error.isNotEmpty()) {
            MessageBoxes.okError(error).showAsync(window);
            return false;
        }
        return true;
    }
}
