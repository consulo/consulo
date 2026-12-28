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
import consulo.disposer.Disposable;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilder;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.file.FileTypeManager;
import consulo.language.file.LanguageFileType;
import consulo.language.inject.advanced.BaseInjection;
import consulo.language.inject.advanced.InjectionPlace;
import consulo.language.inject.advanced.internal.CompilableElementPattern;
import consulo.language.inject.advanced.localize.LanguageInjectAdvancedLocalize;
import consulo.language.inject.advanced.pattern.PatternCompiler;
import consulo.language.psi.PsiElement;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Edits the places of an injection as patterns, the way they are stored.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public final class GenericInjectionForm implements InjectionForm<BaseInjection> {
    private static final String PATTERN_EXTENSION = "groovy";

    private final PatternCompiler<PsiElement> myCompiler;
    private final TextBox myNameBox;
    private final InjectionLanguageFields myLanguageFields;
    private final EditorBox myPlacesBox;
    private final InjectionAdvancedFields myAdvancedFields;

    @RequiredUIAccess
    public GenericInjectionForm(Project project, BaseInjection injection) {
        myCompiler = injection.getCompiler();
        myNameBox = TextBox.create(StringUtil.notNullize(injection.getDisplayName()));
        myLanguageFields = new InjectionLanguageFields(project, injection);
        myAdvancedFields = new InjectionAdvancedFields(project, injection);

        EditorBoxBuilder placesBuilder = project.getApplication().getInstance(EditorBoxBuilderFactory.class)
            .create(project)
            .text(toText(injection.getInjectionPlaces()))
            .multiline()
            .editorFont();
        if (FileTypeManager.getInstance().getFileTypeByExtension(PATTERN_EXTENSION) instanceof LanguageFileType fileType) {
            placesBuilder.language(fileType.getLanguage());
            placesBuilder.customizePsiFile(file -> file.putUserData(BaseInjection.INJECTION_KEY, injection));
        }
        myPlacesBox = placesBuilder.build();
    }

    @RequiredUIAccess
    @Override
    public Component createComponent(Disposable uiDisposable) {
        FormBuilder topBuilder = FormBuilder.create();
        topBuilder.addLabeled(LanguageInjectAdvancedLocalize.injectionFormName(), myNameBox);
        myLanguageFields.addTo(topBuilder);

        FormBuilder bottomBuilder = FormBuilder.create();
        myAdvancedFields.addTo(bottomBuilder);

        Label placesLabel = Label.create(LanguageInjectAdvancedLocalize.injectionFormPlaces());
        placesLabel.setTarget(myPlacesBox);

        DockLayout layout = DockLayout.create(Space.MEDIUM);
        layout.top(topBuilder.build());
        layout.center(DockLayout.create(Space.SMALL).top(placesLabel).center(myPlacesBox));
        layout.bottom(bottomBuilder.build());
        return layout;
    }

    public static String toText(InjectionPlace[] places) {
        StringBuilder builder = new StringBuilder();
        for (InjectionPlace place : places) {
            builder.append(place.isEnabled() ? "+ " : "- ").append(place.getText()).append('\n');
        }
        return builder.toString();
    }

    /**
     * A place starts with a plus or a minus, which tells whether it is enabled, and can go on in the next lines.
     */
    public static List<InjectionPlace> parse(String text, PatternCompiler<PsiElement> compiler) {
        List<InjectionPlace> places = new ArrayList<>();
        StringBuilder pattern = new StringBuilder();
        boolean enabled = true;
        for (String line : text.split("\n")) {
            String part = line.trim();
            boolean nextPlace = part.startsWith("+") || part.startsWith("-");
            if (nextPlace) {
                addPlace(places, pattern, enabled, compiler);
                enabled = part.startsWith("+");
                part = part.substring(1).trim();
            }
            pattern.append(part);
        }
        addPlace(places, pattern, enabled, compiler);
        return places;
    }

    private static void addPlace(
        List<InjectionPlace> places,
        StringBuilder pattern,
        boolean enabled,
        PatternCompiler<PsiElement> compiler
    ) {
        if (!pattern.isEmpty()) {
            places.add(new InjectionPlace(compiler.compileElementPattern(pattern.toString()), enabled));
            pattern.setLength(0);
        }
    }

    @RequiredUIAccess
    @Override
    public void apply(BaseInjection injection) throws ConfigurationException {
        String name = StringUtil.notNullize(myNameBox.getValue()).trim();
        if (name.isEmpty()) {
            throw new ConfigurationException(LanguageInjectAdvancedLocalize.injectionFormErrorName());
        }

        List<InjectionPlace> places;
        try {
            places = parse(StringUtil.notNullize(myPlacesBox.getValue()), myCompiler);
            for (InjectionPlace place : places) {
                if (place.getElementPattern() instanceof CompilableElementPattern pattern) {
                    pattern.compile();
                }
            }
        }
        catch (Throwable e) {
            // whatever the code of the pattern does
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new ConfigurationException(
                LanguageInjectAdvancedLocalize.injectionFormErrorPlaces(StringUtil.notNullize(cause.getMessage(), cause.toString()))
            );
        }

        injection.setDisplayName(name);
        injection.setInjectionPlaces(places.toArray(InjectionPlace.EMPTY_ARRAY));
        myLanguageFields.apply(injection);
        myAdvancedFields.apply(injection);
    }
}
