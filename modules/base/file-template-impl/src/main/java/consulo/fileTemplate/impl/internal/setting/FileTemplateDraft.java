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

import consulo.fileTemplate.impl.internal.BundledFileTemplate;
import consulo.fileTemplate.impl.internal.CustomFileTemplate;
import consulo.fileTemplate.impl.internal.FileTemplateBase;
import org.jspecify.annotations.Nullable;

/**
 * A template as it is edited. The stored one is not touched.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
final class FileTemplateDraft {
    private final FileTemplateBase myTemplate;

    private @Nullable FileTemplateBase myStored;

    private FileTemplateDraft(FileTemplateBase template, @Nullable FileTemplateBase stored) {
        myTemplate = template;
        myStored = stored;
    }

    static FileTemplateDraft of(FileTemplateBase stored) {
        return new FileTemplateDraft(stored.clone(), stored);
    }

    static FileTemplateDraft create(CustomFileTemplate template) {
        return new FileTemplateDraft(template, null);
    }

    /**
     * @return the edited copy
     */
    FileTemplateBase getTemplate() {
        return myTemplate;
    }

    @Nullable FileTemplateBase getStored() {
        return myStored;
    }

    void setStored(@Nullable FileTemplateBase stored) {
        myStored = stored;
    }

    /**
     * A bundled template keeps its name and extension whatever is changed in it.
     */
    boolean isRenamable() {
        return myTemplate instanceof CustomFileTemplate;
    }

    boolean isModified() {
        FileTemplateBase stored = myStored;
        return stored == null
            || !stored.getName().equals(myTemplate.getName())
            || !stored.getExtension().equals(myTemplate.getExtension())
            || stored.isReformatCode() != myTemplate.isReformatCode()
            || stored.isLiveTemplateEnabled() != myTemplate.isLiveTemplateEnabled()
            || !stored.getText().equals(myTemplate.getText());
    }

    /**
     * Whether a bundled template differs from what it was shipped with.
     */
    boolean canReset() {
        return myTemplate instanceof BundledFileTemplate && (
            !myTemplate.isDefault()
                || myTemplate.isReformatCode() != FileTemplateBase.DEFAULT_REFORMAT_CODE_VALUE
                || myTemplate.isLiveTemplateEnabled() != myTemplate.isLiveTemplateEnabledByDefault()
        );
    }

    void reset() {
        if (myTemplate instanceof BundledFileTemplate bundled) {
            bundled.revertToDefaults();
        }
    }
}
