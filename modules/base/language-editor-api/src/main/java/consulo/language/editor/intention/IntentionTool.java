/*
 * Copyright 2013-2027 consulo.io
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
package consulo.language.editor.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.language.Language;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Offers {@link LocalQuickFix fixes} for the place at the caret. There is one instance for all editors and projects, and it is asked from
 * several threads, so it must not keep anything about the place: what belongs to the place goes to the fix.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public abstract class IntentionTool {
    /**
     * @return the id kept in the settings of the user when the tool is disabled. Tools with the same id are disabled together
     */
    public abstract String getId();

    /**
     * @return the name which does not depend on the place
     */
    public abstract LocalizeValue getName();

    /**
     * @return the language the tool is made for, null if it is made for any. It is the first level in the settings
     */
    public @Nullable Language getLanguage() {
        return null;
    }

    /**
     * @return the levels in the settings, after the one of the language
     */
    public abstract LocalizeValue[] getGroupPath();

    /**
     * @return what the tool does, html. It is shown in the settings, and in the popup for a fix which has no preview
     */
    public abstract LocalizeValue getDescription();

    /**
     * @return examples for the settings
     */
    public List<IntentionExample> getExamples() {
        return List.of();
    }

    /**
     * Registers the fixes which can be applied at the place. Called in a background thread to show the fixes, and once more before
     * the chosen fix is applied. For a place inside an injection it is called for the injected file, and for the host file if there is
     * nothing to offer for the injected one.
     */
    @RequiredReadAction
    public abstract void buildFixes(IntentionContext context, IntentionHolder holder);

    @Override
    public String toString() {
        return getId();
    }
}
