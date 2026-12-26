/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.ide.impl.idea.application.options;

import consulo.application.localize.ApplicationLocalize;
import consulo.component.util.text.UniqueNameGenerator;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.InputBoxBuilder;
import consulo.ui.InputProblem;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;

/**
 * Asks for the name of a new scheme.
 *
 * @author Yura Cangea
 */
public final class SaveSchemeBox {
    private SaveSchemeBox() {
    }

    @RequiredUIAccess
    public static CompletableFuture<String> showAsync(
        Component parent,
        LocalizeValue title,
        Collection<String> existingNames,
        String selectedName
    ) {
        return InputBoxBuilder.text()
            .title(title)
            .text(ApplicationLocalize.labelName())
            .value(UniqueNameGenerator.generateUniqueName(selectedName + " copy", existingNames))
            .validator(name -> validate(name, existingNames))
            .showAsync(parent)
            .thenApply(name -> name == null ? null : name.trim());
    }

    private static @Nullable InputProblem validate(@Nullable String value, Collection<String> existingNames) {
        String name = value == null ? "" : value.trim();
        if (name.isEmpty()) {
            return InputProblem.error(ApplicationLocalize.errorSchemeMustHaveAName());
        }
        if ("default".equals(name)) {
            return InputProblem.error(ApplicationLocalize.errorIllegalSchemeName());
        }
        if (existingNames.contains(name)) {
            return InputProblem.error(ApplicationLocalize.errorASchemeWithThisNameAlreadyExistsOrWasDeletedWithoutApplyingTheChanges());
        }
        return null;
    }
}
