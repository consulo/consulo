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

import consulo.language.editor.impl.internal.template.TemplateImpl;
import org.jspecify.annotations.Nullable;

/**
 * A template as it is edited. The stored one is not touched.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
final class LiveTemplateDraft {
    private TemplateImpl myTemplate;
    private @Nullable TemplateImpl myStored;
    /**
     * There are hundreds of templates, and the page is asked for changes all the time.
     */
    private boolean myTouched;

    private LiveTemplateDraft(TemplateImpl template, @Nullable TemplateImpl stored) {
        myTemplate = template;
        myStored = stored;
    }

    static LiveTemplateDraft of(TemplateImpl stored) {
        return new LiveTemplateDraft(stored.copy(), stored);
    }

    static LiveTemplateDraft create(TemplateImpl template) {
        return new LiveTemplateDraft(template, null);
    }

    /**
     * @return the edited copy, call {@link #touch()} after a change of it
     */
    TemplateImpl getTemplate() {
        return myTemplate;
    }

    void setTemplate(TemplateImpl template) {
        myTemplate = template;
        touch();
    }

    void touch() {
        myTouched = true;
    }

    @Nullable TemplateImpl getStored() {
        return myStored;
    }

    void setStored(TemplateImpl stored) {
        myStored = stored;
        myTouched = false;
    }

    boolean isModified() {
        TemplateImpl stored = myStored;
        return stored == null || myTouched && !isSame(myTemplate, stored);
    }

    static boolean isSame(TemplateImpl template, TemplateImpl that) {
        return template.contentEquals(that) && template.createContext().equals(that.createContext());
    }
}
