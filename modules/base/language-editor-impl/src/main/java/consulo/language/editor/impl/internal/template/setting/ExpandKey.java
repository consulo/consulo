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
package consulo.language.editor.impl.internal.template.setting;

import consulo.language.editor.impl.internal.template.TemplateSettingsImpl;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.localize.LocalizeValue;

import java.util.List;

/**
 * The key which expands an abbreviation.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
enum ExpandKey {
    /**
     * The key which is set for all templates.
     */
    DEFAULT(TemplateSettingsImpl.DEFAULT_CHAR),
    SPACE(TemplateSettingsImpl.SPACE_CHAR),
    TAB(TemplateSettingsImpl.TAB_CHAR),
    ENTER(TemplateSettingsImpl.ENTER_CHAR);

    static final List<ExpandKey> FOR_ALL_TEMPLATES = List.of(SPACE, TAB, ENTER);

    private final char myChar;

    ExpandKey(char c) {
        myChar = c;
    }

    char getChar() {
        return myChar;
    }

    /**
     * @param defaultKey the key which is set for all templates
     */
    LocalizeValue getTitle(ExpandKey defaultKey) {
        return switch (this) {
            case DEFAULT -> CodeInsightLocalize.dialogEditTemplateShortcutDefault(defaultKey.getTitle(TAB));
            case SPACE -> CodeInsightLocalize.templateShortcutSpace();
            case TAB -> CodeInsightLocalize.templateShortcutTab();
            case ENTER -> CodeInsightLocalize.templateShortcutEnter();
        };
    }

    static ExpandKey of(char c) {
        for (ExpandKey key : values()) {
            if (key.myChar == c) {
                return key;
            }
        }
        return TAB;
    }
}
