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
import consulo.language.editor.impl.internal.template.TemplateSettingsImpl;
import consulo.language.localize.LanguageLocalize;
import consulo.localize.LocalizeValue;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * All live templates as they are edited.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
final class LiveTemplateDrafts {
    record Problem(LiveTemplateDraft draft, LocalizeValue text) {
    }

    private static final Comparator<LiveTemplateGroupDraft> BY_NAME =
        Comparator.comparing(LiveTemplateGroupDraft::getName, String.CASE_INSENSITIVE_ORDER);

    private final TemplateSettingsImpl mySettings;
    private final List<LiveTemplateGroupDraft> myGroups = new ArrayList<>();

    private boolean myStoredRemoved;

    LiveTemplateDrafts(TemplateSettingsImpl settings) {
        mySettings = settings;
        for (TemplateGroup group : settings.getTemplateGroups()) {
            myGroups.add(new LiveTemplateGroupDraft(group.getName(), group));
        }
        myGroups.sort(BY_NAME);
    }

    List<LiveTemplateGroupDraft> getGroups() {
        return myGroups;
    }

    @Nullable LiveTemplateGroupDraft findGroup(String name) {
        for (LiveTemplateGroupDraft group : myGroups) {
            if (group.getName().equals(name)) {
                return group;
            }
        }
        return null;
    }

    @Nullable LiveTemplateGroupDraft findGroup(LiveTemplateDraft draft) {
        for (LiveTemplateGroupDraft group : myGroups) {
            if (group.getTemplates().contains(draft)) {
                return group;
            }
        }
        return null;
    }

    @Nullable LiveTemplateDraft find(@Nullable String groupName, @Nullable String key) {
        LiveTemplateGroupDraft group = groupName == null ? null : findGroup(groupName);
        if (group != null) {
            for (LiveTemplateDraft draft : group.getTemplates()) {
                if (draft.getTemplate().getKey().equals(key)) {
                    return draft;
                }
            }
        }
        return null;
    }

    /**
     * Adds the template to the group, which is created when it is not there yet.
     */
    void add(LiveTemplateDraft draft, String groupName) {
        LiveTemplateGroupDraft group = findGroup(groupName);
        if (group == null) {
            group = new LiveTemplateGroupDraft(groupName, null);
            myGroups.add(group);
            myGroups.sort(BY_NAME);
        }
        group.add(draft);
    }

    void remove(LiveTemplateDraft draft) {
        if (detach(draft) && draft.getStored() != null) {
            myStoredRemoved = true;
        }
    }

    void move(LiveTemplateDraft draft, String groupName) {
        if (detach(draft)) {
            add(draft, groupName);
        }
    }

    /**
     * A group without templates is not stored, so it does not stay in the list either.
     */
    private boolean detach(LiveTemplateDraft draft) {
        LiveTemplateGroupDraft group = findGroup(draft);
        if (group == null) {
            return false;
        }

        group.getTemplates().remove(draft);
        if (group.getTemplates().isEmpty()) {
            myGroups.remove(group);
        }
        return true;
    }

    void rename(LiveTemplateGroupDraft group, String name) {
        group.setName(name);
        myGroups.sort(BY_NAME);
    }

    /**
     * @return the shipped template this one was made of, when it differs from it
     */
    @Nullable TemplateImpl getChangedDefault(LiveTemplateDraft draft) {
        TemplateImpl defaultTemplate = mySettings.getDefaultTemplate(draft.getTemplate());
        return defaultTemplate == null || LiveTemplateDraft.isSame(draft.getTemplate(), defaultTemplate) ? null : defaultTemplate;
    }

    void restoreDefault(LiveTemplateDraft draft) {
        TemplateImpl defaultTemplate = getChangedDefault(draft);
        if (defaultTemplate != null) {
            TemplateImpl template = defaultTemplate.copy();
            // the shipped template itself may be there with another abbreviation
            if (!Objects.equals(draft.getTemplate().getId(), template.getId()) && isIdInUse(template.getId())) {
                template.setId(null);
            }
            draft.setTemplate(template);
        }
    }

    boolean contains(@Nullable Object value) {
        return switch (value) {
            case LiveTemplateGroupDraft group -> myGroups.contains(group);
            case LiveTemplateDraft draft -> findGroup(draft) != null;
            case null, default -> false;
        };
    }

    List<TemplateImpl> getDeletedDefaults() {
        List<TemplateImpl> deleted = new ArrayList<>();
        for (TemplateImpl template : mySettings.getDefaultTemplates()) {
            if (find(template.getGroupName(), template.getKey()) == null && !isIdInUse(template.getId())) {
                deleted.add(template);
            }
        }
        return deleted;
    }

    /**
     * A shipped template with another key or in another group is not deleted.
     */
    private boolean isIdInUse(@Nullable String id) {
        if (id != null) {
            for (LiveTemplateGroupDraft group : myGroups) {
                for (LiveTemplateDraft draft : group.getTemplates()) {
                    if (id.equals(draft.getTemplate().getId())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    boolean isModified() {
        if (myStoredRemoved) {
            return true;
        }
        for (LiveTemplateGroupDraft group : myGroups) {
            for (LiveTemplateDraft draft : group.getTemplates()) {
                if (draft.isModified()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * @return the first template which cannot be stored
     */
    @Nullable Problem findProblem() {
        for (LiveTemplateGroupDraft group : myGroups) {
            Set<String> keys = new HashSet<>();
            for (LiveTemplateDraft draft : group.getTemplates()) {
                TemplateImpl template = draft.getTemplate();
                String key = template.getKey();
                if (StringUtil.isEmptyOrSpaces(key)) {
                    return new Problem(draft, LanguageLocalize.dialogMessageLiveTemplateWithEmptyAbbreviation(group.getName()));
                }
                if (StringUtil.isEmptyOrSpaces(template.getString())) {
                    return new Problem(draft, LanguageLocalize.dialogMessageLiveTemplateWithEmptyText(key, group.getName()));
                }
                if (!keys.add(key)) {
                    return new Problem(draft, LanguageLocalize.dialogMessageDuplicateLiveTemplatesInGroup(key, group.getName()));
                }
            }
        }
        return null;
    }

    /**
     * @return whether the templates have another order now, a new abbreviation does not move a template while it is typed
     */
    boolean apply() {
        boolean orderChanged = false;
        List<TemplateGroup> groups = new ArrayList<>();
        for (LiveTemplateGroupDraft group : myGroups) {
            orderChanged |= group.sort();
            groups.add(group.createGroup());
        }
        mySettings.setTemplates(groups);
        myStoredRemoved = false;
        return orderChanged;
    }
}
