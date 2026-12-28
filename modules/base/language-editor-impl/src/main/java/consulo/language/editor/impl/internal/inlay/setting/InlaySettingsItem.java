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
package consulo.language.editor.impl.internal.inlay.setting;

import consulo.application.Application;
import consulo.language.Language;
import consulo.language.editor.inlay.InlayGroup;
import consulo.language.editor.inlay.setting.InlayProviderSettingsModel;
import consulo.language.editor.inlay.setting.InlaySettingsOption;
import consulo.language.editor.inlay.setting.InlaySettingsProvider;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * A row of the Inlay Hints page: a group, a language, a provider of hints or an option of a provider.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public final class InlaySettingsItem {
    private final @Nullable InlaySettingsItem myParent;
    private final LocalizeValue myName;
    private final LocalizeValue myDescription;
    private final @Nullable InlayProviderSettingsModel myModel;
    private final @Nullable InlaySettingsOption myOption;
    private final List<InlaySettingsItem> myChildren = new ArrayList<>();

    private InlaySettingsItem(
        @Nullable InlaySettingsItem parent,
        LocalizeValue name,
        LocalizeValue description,
        @Nullable InlayProviderSettingsModel model,
        @Nullable InlaySettingsOption option
    ) {
        myParent = parent;
        myName = name;
        myDescription = description;
        myModel = model;
        myOption = option;
        if (parent != null) {
            parent.myChildren.add(this);
        }
    }

    public @Nullable InlaySettingsItem getParent() {
        return myParent;
    }

    public LocalizeValue getName() {
        return myName;
    }

    public LocalizeValue getDescription() {
        return myDescription;
    }

    /**
     * @return null for a row which only holds those below it together
     */
    public @Nullable InlayProviderSettingsModel getModel() {
        return myModel;
    }

    /**
     * @return null for a row which is not an option of its model
     */
    public @Nullable InlaySettingsOption getOption() {
        return myOption;
    }

    public List<InlaySettingsItem> getChildren() {
        return Collections.unmodifiableList(myChildren);
    }

    /**
     * @return whether the hints of the row are shown: nothing below something which is off is
     */
    public boolean isShown() {
        if (myModel == null) {
            return myChildren.stream().anyMatch(InlaySettingsItem::isShown);
        }
        return myModel.isEnabled() && (myOption == null || myOption.getValue());
    }

    public void accept(Consumer<InlaySettingsItem> visitor) {
        visitor.accept(this);
        myChildren.forEach(child -> child.accept(visitor));
    }

    public static List<InlaySettingsItem> create(Application application, Project project) {
        Map<InlayGroup, List<InlayProviderSettingsModel>> models = new EnumMap<>(InlayGroup.class);
        application.getExtensionPoint(InlaySettingsProvider.class).forEach(provider -> {
            for (Language language : provider.getSupportedLanguages(project)) {
                for (InlayProviderSettingsModel model : provider.createModels(project, language)) {
                    models.computeIfAbsent(model.getGroup(), group -> new ArrayList<>()).add(model);
                }
            }
        });

        Map<InlayGroup, InlayProviderSettingsModel> groupModels = new EnumMap<>(InlayGroup.class);
        application.getExtensionPoint(InlayGroupSettingProvider.class)
            .forEach(provider -> groupModels.put(provider.getGroup(), provider.createModel()));

        List<InlaySettingsItem> items = new ArrayList<>();
        models.forEach((group, groupProviders) -> items.add(createGroup(group, groupModels.get(group), groupProviders)));
        return items;
    }

    private static InlaySettingsItem createGroup(
        InlayGroup group,
        @Nullable InlayProviderSettingsModel groupModel,
        List<InlayProviderSettingsModel> models
    ) {
        InlaySettingsItem groupItem = new InlaySettingsItem(null, group.title(), group.description(), groupModel, null);

        Map<Language, List<InlayProviderSettingsModel>> byLanguage = new TreeMap<>(
            Comparator.<Language, String>comparing(language -> language.getDisplayName().get()).thenComparing(Language::getID)
        );
        for (InlayProviderSettingsModel model : models) {
            byLanguage.computeIfAbsent(model.getLanguage(), language -> new ArrayList<>()).add(model);
        }
        // the order of the providers changes from start to start
        byLanguage.values().forEach(each -> each.sort(Comparator.comparing(model -> model.getName().get())));

        byLanguage.forEach((language, languageModels) -> {
            if (language == Language.ANY) {
                languageModels.forEach(model -> createProvider(groupItem, model.getName(), model.getDescription(), model));
            }
            else if (languageModels.size() == 1 && group != InlayGroup.OTHER_GROUP) {
                // the name of the group says already what the hints are
                InlayProviderSettingsModel model = languageModels.getFirst();
                LocalizeValue description = model.getDescription().isEmpty() ? group.description() : model.getDescription();
                createProvider(groupItem, language.getDisplayName(), description, model);
            }
            else {
                InlaySettingsItem languageItem =
                    new InlaySettingsItem(groupItem, language.getDisplayName(), group.description(), null, null);
                languageModels.forEach(model -> createProvider(languageItem, model.getName(), model.getDescription(), model));
            }
        });
        return groupItem;
    }

    private static void createProvider(
        InlaySettingsItem parent,
        LocalizeValue name,
        LocalizeValue description,
        InlayProviderSettingsModel model
    ) {
        InlaySettingsItem item = new InlaySettingsItem(parent, name, description, model, null);
        for (InlaySettingsOption option : model.getOptions()) {
            new InlaySettingsItem(item, option.getName(), option.getDescription(), model, option);
        }
    }
}
