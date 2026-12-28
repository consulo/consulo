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
package consulo.language.inject.advanced.impl.internal;

import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.language.inject.advanced.BaseInjection;
import consulo.language.inject.advanced.localize.LanguageInjectAdvancedLocalize;
import consulo.language.inject.advanced.ui.InjectionForm;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.MessageBoxes;
import consulo.ui.WidthAndHeight;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2026-12-28
 */
final class InjectionDialogDescriptor<T extends BaseInjection> extends DialogDescriptor {
    private final T myInjection;
    private final InjectionForm<T> myForm;
    private final @Nullable String myHelpId;

    InjectionDialogDescriptor(T injection, InjectionForm<T> form, @Nullable String helpId) {
        super(LanguageInjectAdvancedLocalize.dialogTitleInjection());
        myInjection = injection;
        myForm = form;
        myHelpId = helpId;
    }

    @Override
    public @Nullable String getHelpId() {
        return myHelpId;
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(50, 36);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        return myForm.createComponent(uiDisposable);
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        if (value != getOkValue()) {
            return true;
        }

        try {
            myForm.apply(myInjection);
            return true;
        }
        catch (ConfigurationException e) {
            MessageBoxes.okError(LocalizeValue.of(e.getMessage())).showAsync(window);
            return false;
        }
    }
}
