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
package consulo.language.codeStyle.setting;

import consulo.language.Language;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CustomCodeStyleSettings;
import org.jspecify.annotations.Nullable;

/**
 * @author peter
 */
public interface CodeStyleSettingsBase {
    default @Nullable CustomCodeStyleSettings createCustomSettings(CodeStyleSettings settings) {
        return null;
    }

    /**
     * Specifies a language this provider applies to. If the language is not null, its display name will
     * be used as a configurable name by default if <code>getConfigurableDisplayName()</code> is not
     * overridden.
     *
     * @return null by default.
     */
    default @Nullable Language getLanguage() {
        return null;
    }
}
