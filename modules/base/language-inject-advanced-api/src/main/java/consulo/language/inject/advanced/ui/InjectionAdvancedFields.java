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

import consulo.configurable.ConfigurationException;
import consulo.language.Language;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilder;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.inject.InjectedLanguageManagerUtil;
import consulo.language.inject.advanced.BaseInjection;
import consulo.language.inject.advanced.localize.LanguageInjectAdvancedLocalize;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Which part of a value is injected, and whether the parts belong together.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public final class InjectionAdvancedFields {
    private static final String REG_EXP_LANGUAGE = "RegExp";

    private final EditorBox myValuePatternBox;
    private final CheckBox mySingleFileBox;

    @RequiredUIAccess
    public InjectionAdvancedFields(Project project, BaseInjection injection) {
        myValuePatternBox = createPatternBox(project, injection.getValuePattern(), true);
        mySingleFileBox = CheckBox.create(LanguageInjectAdvancedLocalize.injectionFormSingleFile(), injection.isSingleFile());
    }

    /**
     * @param valuePattern whether the text is the value pattern of an injection, whose groups are the injected parts
     * @return a box for a regular expression, a plain one when there is no language for them
     */
    @RequiredUIAccess
    public static EditorBox createPatternBox(Project project, String pattern, boolean valuePattern) {
        EditorBoxBuilder builder = project.getApplication().getInstance(EditorBoxBuilderFactory.class)
            .create(project)
            .text(pattern);
        Language language = Language.findLanguageByID(REG_EXP_LANGUAGE);
        if (language != null) {
            builder.language(language);
            if (valuePattern) {
                builder.customizePsiFile(
                    file -> file.putCopyableUserData(InjectedLanguageManagerUtil.VALUE_PATTERN_KEY_FOR_ADVANCED_INJECT, Boolean.TRUE)
                );
            }
        }
        return builder.build();
    }

    @RequiredUIAccess
    public void addTo(FormBuilder builder) {
        builder.addLabeled(LanguageInjectAdvancedLocalize.injectionFormValuePattern(), myValuePatternBox);
        builder.addBottom(mySingleFileBox);
    }

    @RequiredUIAccess
    public void apply(BaseInjection injection) throws ConfigurationException {
        String pattern = StringUtil.notNullize(myValuePatternBox.getValue());
        try {
            Pattern.compile(pattern, Pattern.DOTALL);
        }
        catch (PatternSyntaxException e) {
            throw new ConfigurationException(LanguageInjectAdvancedLocalize.injectionFormErrorValuePattern(e.getDescription()));
        }
        injection.setValuePattern(pattern);
        injection.setSingleFile(mySingleFileBox.getValueOrError());
    }
}
