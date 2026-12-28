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
package consulo.language.inject.advanced.ui;

import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.language.inject.advanced.BaseInjection;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * The fields a user edits an injection with. A form is made for one injection and for one dialog.
 * <p/>
 * The parts most injections have are {@link InjectionLanguageFields} and {@link InjectionAdvancedFields}.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public interface InjectionForm<T extends BaseInjection> {
    @RequiredUIAccess
    Component createComponent(Disposable uiDisposable);

    /**
     * Writes the values of all the fields into the injection.
     *
     * @throws ConfigurationException when a value is wrong, the dialog stays open then
     */
    @RequiredUIAccess
    void apply(T injection) throws ConfigurationException;
}
