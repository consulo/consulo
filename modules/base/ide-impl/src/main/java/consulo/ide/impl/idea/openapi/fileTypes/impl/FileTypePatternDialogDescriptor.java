/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.ide.impl.idea.openapi.fileTypes.impl;

import consulo.disposer.Disposable;
import consulo.language.Language;
import consulo.language.file.LanguageFileType;
import consulo.language.template.TemplateDataLanguageMappings;
import consulo.language.template.TemplateLanguageFileType;
import consulo.localize.LocalizeValue;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.TextBox;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.localize.FileTypeLocalize;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Asks for a pattern of file names, and for the language of the data when the files are templates.
 *
 * @author peter
 */
public class FileTypePatternDialogDescriptor extends DialogDescriptor {
    /**
     * A choice of the language, without a language for no choice.
     */
    private record LanguageItem(@Nullable Language language) {
    }

    private final FileType myFileType;
    private String myPattern;
    private @Nullable Language myTemplateDataLanguage;

    private @Nullable TextBox myPatternBox;

    public FileTypePatternDialogDescriptor(
        LocalizeValue title,
        @Nullable String initialPattern,
        FileType fileType,
        @Nullable Language templateDataLanguage
    ) {
        super(title);
        myPattern = StringUtil.notNullize(initialPattern);
        myFileType = fileType;
        myTemplateDataLanguage = templateDataLanguage;
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(30, 12);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        TextBox patternBox = TextBox.create(myPattern);
        patternBox.addValueListener(event -> {
            myPattern = StringUtil.notNullize(event.getValue());
            updateOkButtonState();
        });
        myPatternBox = patternBox;

        FormBuilder form = FormBuilder.create();
        form.addLabeled(FileTypeLocalize.filetypeEditAddPatternPrompt(), patternBox);
        if (myFileType instanceof TemplateLanguageFileType) {
            form.addLabeled(FileTypeLocalize.filetypeTemplateDataLanguageLabel(), createLanguageBox());
        }
        return form.build();
    }

    @RequiredUIAccess
    private Component createLanguageBox() {
        List<Language> languages = new ArrayList<>(TemplateDataLanguageMappings.getTemplateableLanguages());
        languages.sort(Comparator.comparing(Language::getID));

        List<LanguageItem> items = new ArrayList<>();
        items.add(new LanguageItem(null));
        for (Language language : languages) {
            items.add(new LanguageItem(language));
        }

        ComboBox<LanguageItem> languageBox = ComboBox.create(items);
        languageBox.setRenderer((presentation, item) -> {
            LanguageItem languageItem = item.getValue();
            Language language = languageItem == null ? null : languageItem.language();
            if (language != null) {
                LanguageFileType fileType = language.getAssociatedFileType();
                presentation.withIcon(fileType == null ? null : fileType.getIcon());
                presentation.append(language.getDisplayName());
            }
        });
        for (LanguageItem item : items) {
            if (Objects.equals(item.language(), myTemplateDataLanguage)) {
                languageBox.setValue(item);
                break;
            }
        }
        languageBox.addValueListener(event -> {
            LanguageItem item = event.getValue();
            myTemplateDataLanguage = item == null ? null : item.language();
        });
        return languageBox;
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component getPreferredFocusedComponent() {
        return myPatternBox;
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return !StringUtil.isEmptyOrSpaces(myPattern);
    }

    public String getPattern() {
        return myPattern;
    }

    public @Nullable Language getTemplateDataLanguage() {
        return myTemplateDataLanguage;
    }
}
