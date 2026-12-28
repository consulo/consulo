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

import consulo.language.editor.impl.internal.template.TemplateGroup;
import consulo.language.editor.impl.internal.template.TemplateImpl;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * @author VISTALL
 * @since 2026-12-28
 */
final class LiveTemplateGroupDraft {
    private static final Comparator<LiveTemplateDraft> BY_KEY =
        Comparator.comparing(draft -> draft.getTemplate().getKey(), String.CASE_INSENSITIVE_ORDER);

    private final @Nullable TemplateGroup myStored;
    private final List<LiveTemplateDraft> myTemplates = new ArrayList<>();

    private String myName;

    LiveTemplateGroupDraft(String name, @Nullable TemplateGroup stored) {
        myName = name;
        myStored = stored;

        if (stored != null) {
            for (TemplateImpl template : stored.getElements()) {
                myTemplates.add(LiveTemplateDraft.of(template));
            }
            myTemplates.sort(BY_KEY);
        }
    }

    String getName() {
        return myName;
    }

    void setName(String name) {
        myName = name;
        for (LiveTemplateDraft draft : myTemplates) {
            draft.getTemplate().setGroupName(name);
            draft.touch();
        }
    }

    List<LiveTemplateDraft> getTemplates() {
        return myTemplates;
    }

    void add(LiveTemplateDraft draft) {
        if (!myName.equals(draft.getTemplate().getGroupName())) {
            draft.getTemplate().setGroupName(myName);
            draft.touch();
        }

        int index = 0;
        while (index < myTemplates.size() && BY_KEY.compare(myTemplates.get(index), draft) <= 0) {
            index++;
        }
        myTemplates.add(index, draft);
    }

    /**
     * @return whether the order was changed
     */
    boolean sort() {
        List<LiveTemplateDraft> before = List.copyOf(myTemplates);
        myTemplates.sort(BY_KEY);
        return !before.equals(myTemplates);
    }

    /**
     * The stored group gets copies, so the page can be edited further after it was applied.
     */
    TemplateGroup createGroup() {
        TemplateGroup group = new TemplateGroup(myName);
        if (myStored != null) {
            group.getExternalInfo().copy(myStored.getExternalInfo());
        }
        for (LiveTemplateDraft draft : myTemplates) {
            TemplateImpl template = draft.getTemplate().copy();
            group.addElement(template);
            draft.setStored(template);
        }
        return group;
    }
}
