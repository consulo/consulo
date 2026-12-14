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
package consulo.language.psi;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;

/**
 * Registers the base visitor class of a language (for example the language's {@code ElementVisitor}).
 * The inspection run collects the {@code visit*(PsiElement subclass)} methods an inspection visitor overrides below that class,
 * and visits only the PSI elements of those types.
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface BasicInspectionVisitor {
    /**
     * @return the base class that extends {@link PsiElementVisitor}
     */
    Class<? extends PsiElementVisitor> getVisitorClass();
}
