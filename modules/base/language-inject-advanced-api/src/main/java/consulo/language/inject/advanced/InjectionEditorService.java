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
package consulo.language.inject.advanced;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.application.Application;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * Shows an injection in a dialog, with the form its {@link LanguageInjectionSupport} has for it.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
@ServiceAPI(ComponentScope.APPLICATION)
public interface InjectionEditorService {
    static InjectionEditorService getInstance() {
        return Application.get().getInstance(InjectionEditorService.class);
    }

    /**
     * Lets the user edit a copy of the injection.
     *
     * @param parent    the component the dialog belongs to, null for the active window
     * @param isNew     whether there is no injection yet the changes have to be merged with
     * @param cancelled whether the dialog is not wanted any more, asked before it is shown: the injection is read in the
     *                  background first
     * @return completed on the UI thread with the changed copy, or exceptionally when the dialog was cancelled
     */
    @RequiredUIAccess
    CompletableFuture<BaseInjection> edit(
        @Nullable Component parent,
        Project project,
        BaseInjection injection,
        boolean isNew,
        BooleanSupplier cancelled
    );

    /**
     * Shows the dialog alone, for an injection the caller has made ready for its form.
     *
     * @return completed on the UI thread with the injection, whose values the user has changed, or exceptionally when
     * the dialog was cancelled
     */
    @RequiredUIAccess
    <T extends BaseInjection> CompletableFuture<T> showDialog(@Nullable Component parent, Project project, T injection);
}
