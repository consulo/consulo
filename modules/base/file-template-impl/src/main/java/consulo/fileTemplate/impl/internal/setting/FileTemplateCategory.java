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
package consulo.fileTemplate.impl.internal.setting;

import consulo.fileTemplate.FileTemplateManager;
import consulo.fileTemplate.impl.internal.FileTemplateRegistratorImpl;
import consulo.ide.localize.IdeLocalize;
import consulo.localize.LocalizeValue;

/**
 * A tab of the settings page.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
enum FileTemplateCategory {
    /**
     * The internal templates are here too, although they are stored apart.
     */
    TEMPLATES(FileTemplateManager.DEFAULT_TEMPLATES_CATEGORY, "fileTemplates.templates") {
        @Override
        boolean isInternal(String templateName) {
            return FileTemplateRegistratorImpl.last().getInternalTemplates().containsKey(templateName);
        }
    },
    INCLUDES(FileTemplateManager.INCLUDES_TEMPLATES_CATEGORY, "fileTemplates.includes") {
        @Override
        boolean isInternal(String templateName) {
            return FileTemplateManager.FILE_HEADER_TEMPLATE_NAME.equals(templateName);
        }
    },
    CODE(FileTemplateManager.CODE_TEMPLATES_CATEGORY, "fileTemplates.code"),
    OTHER(FileTemplateManager.J2EE_TEMPLATES_CATEGORY, "fileTemplates.j2ee");

    private final String myId;
    private final String myHelpTopic;

    FileTemplateCategory(String id, String helpTopic) {
        myId = id;
        myHelpTopic = helpTopic;
    }

    /**
     * @return the name {@link FileTemplateManager} knows the category by
     */
    String getId() {
        return myId;
    }

    LocalizeValue getTitle() {
        return switch (this) {
            case TEMPLATES -> IdeLocalize.tabFiletemplatesTemplates();
            case INCLUDES -> IdeLocalize.tabFiletemplatesIncludes();
            case CODE -> IdeLocalize.tabFiletemplatesCode();
            case OTHER -> IdeLocalize.tabFiletemplatesJ2ee();
        };
    }

    String getHelpTopic() {
        return myHelpTopic;
    }

    /**
     * Whether templates can be added and removed.
     */
    boolean isExtendable() {
        return this == TEMPLATES || this == INCLUDES;
    }

    /**
     * Something in the platform needs the template by its name, so it is not renamed or removed.
     */
    boolean isInternal(String templateName) {
        return true;
    }
}
