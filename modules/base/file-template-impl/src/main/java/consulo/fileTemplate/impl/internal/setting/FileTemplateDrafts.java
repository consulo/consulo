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

import consulo.fileTemplate.impl.internal.FileTemplateManagerImpl;
import consulo.configurable.ConfigurationException;
import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateManager;
import consulo.fileTemplate.FileTemplatesScheme;
import consulo.fileTemplate.impl.internal.FileTemplateBase;
import consulo.ide.localize.IdeLocalize;
import consulo.language.localize.LanguageLocalize;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The templates of a scheme as they are edited.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
final class FileTemplateDrafts {
    record Problem(FileTemplateCategory category, FileTemplateDraft draft, LocalizeValue text) {
        ConfigurationException toException() {
            return new ConfigurationException(text);
        }
    }

    private final FileTemplateManagerImpl myManager;
    private final FileTemplatesScheme myScheme;

    private final Map<FileTemplateCategory, List<FileTemplateDraft>> myDrafts = new EnumMap<>(FileTemplateCategory.class);
    private final Set<FileTemplateCategory> myWithRemoved = EnumSet.noneOf(FileTemplateCategory.class);

    FileTemplateDrafts(FileTemplateManagerImpl manager, FileTemplatesScheme scheme) {
        myManager = manager;
        myScheme = scheme;

        for (FileTemplateCategory category : FileTemplateCategory.values()) {
            List<FileTemplateDraft> drafts = new ArrayList<>();
            for (FileTemplate template : manager.getTemplates(scheme, category.getId())) {
                drafts.add(FileTemplateDraft.of((FileTemplateBase) template));
            }
            myDrafts.put(category, drafts);
        }
    }

    FileTemplatesScheme getScheme() {
        return myScheme;
    }

    List<FileTemplateDraft> get(FileTemplateCategory category) {
        return myDrafts.get(category);
    }

    void add(FileTemplateCategory category, FileTemplateDraft draft) {
        get(category).add(draft);
    }

    void remove(FileTemplateCategory category, FileTemplateDraft draft) {
        if (get(category).remove(draft) && draft.getStored() != null) {
            myWithRemoved.add(category);
        }
    }

    boolean isModified() {
        for (FileTemplateCategory category : FileTemplateCategory.values()) {
            if (isModified(category)) {
                return true;
            }
        }
        return false;
    }

    private boolean isModified(FileTemplateCategory category) {
        return myWithRemoved.contains(category) || get(category).stream().anyMatch(FileTemplateDraft::isModified);
    }

    /**
     * @return the first template which cannot be stored
     */
    @Nullable Problem findProblem() {
        for (FileTemplateCategory category : FileTemplateCategory.values()) {
            if (!category.isExtendable()) {
                continue;
            }

            // a template is stored in a file, and some systems do not tell the case of the names apart
            Map<String, FileTemplateDraft> byName = new HashMap<>();
            for (FileTemplateDraft draft : get(category)) {
                String key = draft.getTemplate().getQualifiedName().toLowerCase(Locale.ROOT);
                FileTemplateDraft other = byName.putIfAbsent(key, draft);
                FileTemplateDraft guilty = other == null || draft.isModified() ? draft : other;
                if (!guilty.isModified()) {
                    continue;
                }

                LocalizeValue text = other == null ? checkName(guilty) : LanguageLocalize.dialogMessageTemplateWithNameAlreadyExists(
                    guilty.getTemplate().getName()
                );
                if (text.isNotEmpty()) {
                    return new Problem(category, guilty, text);
                }
            }
        }
        return null;
    }

    private static LocalizeValue checkName(FileTemplateDraft draft) {
        if (!draft.isRenamable()) {
            return LocalizeValue.empty();
        }

        FileTemplateBase template = draft.getTemplate();
        if (template.getName().isBlank()) {
            return IdeLocalize.errorPleaseSpecifyTemplateName();
        }
        return isValidFileName(template.getName() + "." + template.getExtension())
            ? LocalizeValue.empty()
            : IdeLocalize.errorInvalidTemplateFileNameOrExtension();
    }

    private static boolean isValidFileName(String fileName) {
        // a file of a project may be used on another system
        if (fileName.contains("/") || fileName.contains("\\") || fileName.contains(":")) {
            return false;
        }
        try {
            Path.of(fileName);
            return true;
        }
        catch (InvalidPathException e) {
            return false;
        }
    }

    /**
     * Only the changed categories are stored.
     */
    void apply() {
        for (FileTemplateCategory category : FileTemplateCategory.values()) {
            if (!isModified(category)) {
                continue;
            }

            List<FileTemplate> templates = new ArrayList<>();
            List<FileTemplate> internalTemplates = new ArrayList<>();
            for (FileTemplateDraft draft : get(category)) {
                FileTemplateBase template = draft.getTemplate();
                boolean internal = category == FileTemplateCategory.TEMPLATES && category.isInternal(template.getName());
                (internal ? internalTemplates : templates).add(template);
            }

            myManager.setTemplates(myScheme, category.getId(), templates);
            if (category == FileTemplateCategory.TEMPLATES) {
                myManager.setTemplates(myScheme, FileTemplateManager.INTERNAL_TEMPLATES_CATEGORY, internalTemplates);
            }

            updateStored(category);
        }
        myWithRemoved.clear();
    }

    /**
     * The stored templates are created anew when a category is stored.
     */
    private void updateStored(FileTemplateCategory category) {
        Map<String, FileTemplateBase> stored = new HashMap<>();
        for (FileTemplate template : myManager.getTemplates(myScheme, category.getId())) {
            FileTemplateBase base = (FileTemplateBase) template;
            stored.put(base.getQualifiedName(), base);
        }
        for (FileTemplateDraft draft : get(category)) {
            draft.setStored(stored.get(draft.getTemplate().getQualifiedName()));
        }
    }

    /**
     * @return the name itself if it is free
     */
    String createFreeName(FileTemplateCategory category, String name) {
        Set<String> names = new HashSet<>();
        get(category).forEach(draft -> names.add(draft.getTemplate().getName()));

        String result = name;
        for (int i = 1; names.contains(result); i++) {
            result = name + " (" + i + ")";
        }
        return result;
    }
}
