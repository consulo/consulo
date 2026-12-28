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
package consulo.language.inject.advanced.ui;

import consulo.codeEditor.EditorFactory;
import consulo.configurable.ConfigurationException;
import consulo.document.Document;
import consulo.language.Language;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.inject.advanced.BaseInjection;
import consulo.language.inject.advanced.InjectedLanguage;
import consulo.language.inject.advanced.localize.LanguageInjectAdvancedLocalize;
import consulo.language.plain.PlainTextFileType;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.TextAttribute;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The language of an injection, and the text around the injected one.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public final class InjectionLanguageFields {
    private final Project myProject;
    private final ComboBox<String> myLanguageBox;
    private final EditorBox myPrefixBox;
    private final EditorBox mySuffixBox;

    @RequiredUIAccess
    public InjectionLanguageFields(Project project, BaseInjection injection) {
        myProject = project;

        String languageId = injection.getInjectedLanguageId();
        Set<String> languageIds = new LinkedHashSet<>();
        if (!languageId.isEmpty() && InjectedLanguage.findLanguageById(languageId) == null) {
            // the plugin of the language is not there
            languageIds.add(languageId);
        }
        languageIds.addAll(new TreeSet<>(Arrays.asList(InjectedLanguage.getAvailableLanguageIDs())));

        myLanguageBox = ComboBox.create(List.copyOf(languageIds));
        myLanguageBox.setRenderer((presentation, item) -> {
            String id = item.getValue();
            if (id == null) {
                return;
            }

            Language language = InjectedLanguage.findLanguageById(id);
            FileType fileType = language == null ? null : language.getAssociatedFileType();
            if (fileType != null) {
                presentation.withIcon(fileType.getIcon());
            }
            presentation.append(id, language == null ? TextAttribute.ERROR : TextAttribute.REGULAR);
            if (fileType != null) {
                presentation.append(" (" + fileType.getDisplayName().get() + ")", TextAttribute.GRAYED);
            }
        });
        // a new injection has no language, which must not look like the first one was chosen
        myLanguageBox.setValue(languageId.isEmpty() ? null : languageId, false);

        myPrefixBox = createTextBox(injection.getPrefix());
        mySuffixBox = createTextBox(injection.getSuffix());
        myLanguageBox.addValueListener(event -> {
            showInLanguage(myPrefixBox);
            showInLanguage(mySuffixBox);
        });
    }

    @RequiredUIAccess
    private EditorBox createTextBox(String text) {
        return myProject.getApplication().getInstance(EditorBoxBuilderFactory.class)
            .create(myProject)
            .fileType(getFileType())
            .text(text)
            .build();
    }

    private FileType getFileType() {
        Language language = InjectedLanguage.findLanguageById(myLanguageBox.getValue());
        FileType fileType = language == null ? null : language.getAssociatedFileType();
        return fileType == null ? PlainTextFileType.INSTANCE : fileType;
    }

    @RequiredUIAccess
    private void showInLanguage(EditorBox textBox) {
        Document document = EditorFactory.getInstance().createDocument(StringUtil.notNullize(textBox.getValue()));
        textBox.setDocument(document, getFileType());
    }

    @RequiredUIAccess
    public void addTo(FormBuilder builder) {
        builder.addLabeled(LanguageInjectAdvancedLocalize.injectionFormLanguage(), myLanguageBox);
        builder.addLabeled(LanguageInjectAdvancedLocalize.injectionFormPrefix(), myPrefixBox);
        builder.addLabeled(LanguageInjectAdvancedLocalize.injectionFormSuffix(), mySuffixBox);
    }

    @RequiredUIAccess
    public void apply(BaseInjection injection) throws ConfigurationException {
        String languageId = myLanguageBox.getValue();
        if (StringUtil.isEmpty(languageId)) {
            throw new ConfigurationException(LanguageInjectAdvancedLocalize.injectionFormErrorLanguage());
        }
        injection.setInjectedLanguageId(languageId);
        injection.setPrefix(StringUtil.notNullize(myPrefixBox.getValue()));
        injection.setSuffix(StringUtil.notNullize(mySuffixBox.getValue()));
    }
}
