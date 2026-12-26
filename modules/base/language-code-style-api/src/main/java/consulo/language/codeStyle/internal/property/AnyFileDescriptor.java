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
package consulo.language.codeStyle.internal.property;

import consulo.language.codeStyle.fileSet.FileSetDescriptor;
import consulo.language.psi.PsiFile;
import org.jspecify.annotations.Nullable;

/**
 * Switches the formatter off for the file the settings are made for. It is never saved.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
final class AnyFileDescriptor implements FileSetDescriptor {
    @Override
    public boolean matches(PsiFile file) {
        return true;
    }

    @Override
    public String getType() {
        return "anyFile";
    }

    @Override
    public @Nullable String getPattern() {
        return null;
    }

    @Override
    public void setPattern(@Nullable String pattern) {
    }
}
