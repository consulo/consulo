/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.ide.impl.idea.application.options;

import consulo.application.Application;
import consulo.application.localize.ApplicationLocalize;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ide.impl.idea.application.options.codeStyle.SchemeCodeStylePanel;
import consulo.ide.impl.idea.application.options.codeStyle.excludedFiles.ExcludedFilesPanel;
import consulo.language.codeStyle.CodeStyleConstraints;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.language.codeStyle.property.GeneralCodeStyle;
import consulo.language.codeStyle.impl.internal.CodeStyleSchemesModelImpl;
import consulo.language.codeStyle.ui.setting.GeneralCodeStyleOptionsProvider;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.HasValidator;
import consulo.ui.IntBox;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.TabbedLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.ui.util.LabeledBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Settings which do not belong to a language.
 */
public class GeneralCodeStylePanel extends SchemeCodeStylePanel {
    enum LineBreak {
        SYSTEM_DEPENDENT(ApplicationLocalize.comboboxCrlfSystemDependent(), null),
        UNIX(ApplicationLocalize.comboboxCrlfUnix(), "\n"),
        WINDOWS(ApplicationLocalize.comboboxCrlfWindows(), "\r\n"),
        CLASSIC_MAC(ApplicationLocalize.comboboxCrlfMac(), "\r");

        private final LocalizeValue myName;
        private final @Nullable String myLineSeparator;

        LineBreak(LocalizeValue name, @Nullable String lineSeparator) {
            myName = name;
            myLineSeparator = lineSeparator;
        }

        public LocalizeValue getName() {
            return myName;
        }

        public @Nullable String getLineSeparator() {
            return myLineSeparator;
        }

        private static LineBreak of(@Nullable String lineSeparator) {
            for (LineBreak lineBreak : values()) {
                if (Objects.equals(lineBreak.getLineSeparator(), lineSeparator)) {
                    return lineBreak;
                }
            }
            return SYSTEM_DEPENDENT;
        }
    }

    private final TabbedLayout myTabs = TabbedLayout.create();

    private final ComboBox<LineBreak> myLineSeparatorBox = ComboBox.create(LineBreak.values());
    private final IntBox myRightMarginBox = IntBox.create().withRange(1, CodeStyleConstraints.MAX_RIGHT_MARGIN);
    private final CheckBox myWrapOnTypingBox = CheckBox.create(CodeStyleLocalize.wrappingWrapOnTyping());
    private final TextBox myVisualGuidesBox = TextBox.create();
    private final CheckBox myAutodetectIndentsBox = CheckBox.create(ApplicationLocalize.settingsCodeStyleGeneralAutodetectIndents());

    private final ExcludedFilesPanel myExcludedFilesPanel;
    private final CheckBox myTagsEnabledBox = CheckBox.create(ApplicationLocalize.settingsCodeStyleGeneralEnableFormatterTags());
    private final TextBox myOffTagBox = TextBox.create();
    private final TextBox myOnTagBox = TextBox.create();
    private final CheckBox myAcceptRegexpBox = CheckBox.create(ApplicationLocalize.settingsCodeStyleGeneralFormatterMarkerRegexp());

    /**
     * They show and write settings of their own, and can only tell whether what they show differs from some settings.
     */
    private final List<GeneralCodeStyleOptionsProvider> myAdditionalOptions = new ArrayList<>();
    private final Map<EditedScheme, List<GeneralCodeStyleOptionsProvider>> myModifiedOptions = new IdentityHashMap<>();

    private final CodeStyleSchemesModelImpl myModel;
    private @Nullable CodeStyleSettings mySettings;
    private boolean myUpdating;

    @RequiredUIAccess
    public GeneralCodeStylePanel(CodeStyleSchemesModelImpl model, Disposable uiDisposable) {
        super(model);
        myModel = model;

        myLineSeparatorBox.setTextRenderer(lineBreak -> lineBreak == null ? LocalizeValue.empty() : lineBreak.getName());
        onChange(myLineSeparatorBox, (settings, lineBreak) -> settings.LINE_SEPARATOR = lineBreak.getLineSeparator());
        onChange(myRightMarginBox, CodeStyleSettings::setDefaultRightMargin);
        onChange(myWrapOnTypingBox, (settings, value) -> settings.WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN = value);
        onChange(myAutodetectIndentsBox, (settings, value) -> settings.AUTODETECT_INDENTS = value);

        myVisualGuidesBox.setPlaceholder(ApplicationLocalize.settingsCodeStyleGeneralVisualGuidesHint());
        myVisualGuidesBox.addValidator(
            text -> parseVisualGuides(text) == null ? new HasValidator.ValidationInfo(getVisualGuidesError().get()) : null
        );
        onChange(myVisualGuidesBox, (settings, text) -> {
            List<Integer> columns = parseVisualGuides(text);
            if (columns != null) {
                settings.setDefaultSoftMargins(columns);
            }
        });

        myExcludedFilesPanel = new ExcludedFilesPanel(model, descriptors -> {
            if (mySettings != null) {
                mySettings.getExcludedFiles().setDescriptors(descriptors);
            }
        });
        onChange(myTagsEnabledBox, (settings, value) -> {
            settings.FORMATTER_TAGS_ENABLED = value;
            updateTagFields(value);
        });
        onChange(myOffTagBox, (settings, text) -> settings.FORMATTER_OFF_TAG = text);
        onChange(myOnTagBox, (settings, text) -> settings.FORMATTER_ON_TAG = text);
        onChange(myAcceptRegexpBox, (settings, value) -> settings.FORMATTER_TAGS_ACCEPT_REGEXP = value);

        myTabs.addTab(ApplicationLocalize.titleGeneral(), createPage(createGeneralSections(uiDisposable)));
        myTabs.addTab(ApplicationLocalize.settingsCodeStyleGeneralFormatterControl(), createPage(createFormatterSections()));
        init(myTabs);
    }

    @RequiredUIAccess
    private <V> void onChange(ValueComponent<V> component, BiConsumer<CodeStyleSettings, V> setter) {
        component.addValueListener(event -> {
            V value = event.getValue();
            if (!myUpdating && mySettings != null && value != null) {
                setter.accept(mySettings, value);
                // the languages inherit some of the values
                myModel.fireCurrentSettingsChanged();
            }
        });
    }

    @RequiredUIAccess
    private static Component createPage(List<Component> sections) {
        VerticalLayout layout = VerticalLayout.create(Space.LARGE);
        sections.forEach(layout::add);
        layout.paddingBuilder().allSet(Space.LARGE).apply();
        return ScrollableLayout.create(layout);
    }

    @RequiredUIAccess
    private List<Component> createGeneralSections(Disposable uiDisposable) {
        VerticalLayout common = VerticalLayout.create(Space.MEDIUM);
        common.add(LabeledBuilder.sided(ApplicationLocalize.comboboxLineSeparatorForNewFiles(), myLineSeparatorBox));
        common.add(LabeledBuilder.sided(ApplicationLocalize.editboxRightMarginColumns(), myRightMarginBox));
        common.add(myWrapOnTypingBox);
        common.add(LabeledBuilder.filled(
            LocalizeValue.join(ApplicationLocalize.settingsCodeStyleVisualGuides(), LocalizeValue.colon()),
            myVisualGuidesBox
        ));

        List<Component> sections = new ArrayList<>();
        sections.add(common);
        sections.add(LabeledLayout.create(ApplicationLocalize.settingsCodeStyleGeneralIndentsDetection(), myAutodetectIndentsBox));

        Application.get().getExtensionPoint(GeneralCodeStyleOptionsProvider.class).forEach(option -> {
            Component component = option.createUIComponent(uiDisposable);
            if (component != null) {
                myAdditionalOptions.add(option);
                sections.add(component);
            }
        });
        Disposer.register(uiDisposable, () -> {
            for (GeneralCodeStyleOptionsProvider option : myAdditionalOptions) {
                //noinspection RequiredXAction
                option.disposeUIResources();
            }
        });
        return sections;
    }

    @RequiredUIAccess
    private List<Component> createFormatterSections() {
        FormBuilder form = FormBuilder.create();
        form.addLabeled(ApplicationLocalize.settingsCodeStyleGeneralFormatterOffTag(), myOffTagBox);
        form.addLabeled(ApplicationLocalize.settingsCodeStyleGeneralFormatterOnTag(), myOnTagBox);
        form.addLabeled(LocalizeValue.empty(), myAcceptRegexpBox);

        VerticalLayout markers = VerticalLayout.create(Space.MEDIUM);
        markers.add(myTagsEnabledBox);
        markers.add(form.build());

        return List.of(
            LabeledLayout.create(
                ApplicationLocalize.settingsCodeStyleGeneralExcludedFiles(),
                myExcludedFilesPanel.getComponent(),
                LabeledLayoutStyle.NO_INDENT
            ),
            LabeledLayout.create(ApplicationLocalize.settingsCodeStyleGeneralFormatterMarkerTitle(), markers)
        );
    }

    @RequiredUIAccess
    private void updateTagFields(boolean enabled) {
        myOffTagBox.setEnabled(enabled);
        myOnTagBox.setEnabled(enabled);
        myAcceptRegexpBox.setEnabled(enabled);
    }

    /**
     * @return {@code null} if the text is not a list of columns
     */
    private static @Nullable List<Integer> parseVisualGuides(@Nullable String text) {
        return GeneralCodeStyle.VISUAL_GUIDES.parseInput(StringUtil.notNullize(text));
    }

    private static LocalizeValue getVisualGuidesError() {
        return GeneralCodeStyle.VISUAL_GUIDES.getInvalidText();
    }

    @Override
    @RequiredUIAccess
    protected void show(EditedScheme scheme) {
        CodeStyleSettings settings = scheme.edited();
        mySettings = settings;
        myUpdating = true;
        try {
            myLineSeparatorBox.setValue(LineBreak.of(settings.LINE_SEPARATOR), false);
            myRightMarginBox.setValue(settings.getDefaultRightMargin(), false);
            myWrapOnTypingBox.setValue(settings.WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN, false);
            myVisualGuidesBox.setValue(GeneralCodeStyle.VISUAL_GUIDES.toText(settings.getDefaultSoftMargins()), false);
            myAutodetectIndentsBox.setValue(settings.AUTODETECT_INDENTS, false);

            myExcludedFilesPanel.setDescriptors(settings.getExcludedFiles().getDescriptors());
            myTagsEnabledBox.setValue(settings.FORMATTER_TAGS_ENABLED, false);
            myOffTagBox.setValue(settings.FORMATTER_OFF_TAG, false);
            myOnTagBox.setValue(settings.FORMATTER_ON_TAG, false);
            myAcceptRegexpBox.setValue(settings.FORMATTER_TAGS_ACCEPT_REGEXP, false);
            updateTagFields(settings.FORMATTER_TAGS_ENABLED);

            for (GeneralCodeStyleOptionsProvider option : myAdditionalOptions) {
                option.reset(settings);
            }
        }
        finally {
            myUpdating = false;
        }
    }

    @Override
    @RequiredUIAccess
    protected void saveShown(EditedScheme scheme) {
        List<GeneralCodeStyleOptionsProvider> modified = new ArrayList<>();
        for (GeneralCodeStyleOptionsProvider option : myAdditionalOptions) {
            if (option.isModified(scheme.target())) {
                modified.add(option);
            }
            if (option.isModified(scheme.edited())) {
                option.apply(scheme.edited());
            }
        }
        myModifiedOptions.put(scheme, modified);
    }

    private boolean hasInvalidVisualGuides(EditedScheme scheme) {
        return isShown(scheme) && parseVisualGuides(myVisualGuidesBox.getValue()) == null;
    }

    @Override
    @RequiredUIAccess
    protected boolean isModified(EditedScheme scheme) {
        CodeStyleSettings edited = scheme.edited();
        CodeStyleSettings target = scheme.target();
        return hasInvalidVisualGuides(scheme)
            || !Objects.equals(edited.LINE_SEPARATOR, target.LINE_SEPARATOR)
            || edited.getDefaultRightMargin() != target.getDefaultRightMargin()
            || edited.WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN != target.WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN
            || !edited.getDefaultSoftMargins().equals(target.getDefaultSoftMargins())
            || edited.AUTODETECT_INDENTS != target.AUTODETECT_INDENTS
            || !edited.getExcludedFiles().equals(target.getExcludedFiles())
            || edited.FORMATTER_TAGS_ENABLED != target.FORMATTER_TAGS_ENABLED
            || edited.FORMATTER_TAGS_ACCEPT_REGEXP != target.FORMATTER_TAGS_ACCEPT_REGEXP
            || !edited.FORMATTER_OFF_TAG.equals(target.FORMATTER_OFF_TAG)
            || !edited.FORMATTER_ON_TAG.equals(target.FORMATTER_ON_TAG)
            || !myModifiedOptions.getOrDefault(scheme, List.of()).isEmpty();
    }

    @Override
    @RequiredUIAccess
    protected void check(EditedScheme scheme) throws ConfigurationException {
        if (hasInvalidVisualGuides(scheme)) {
            throw new ConfigurationException(getVisualGuidesError());
        }

        CodeStyleSettings edited = scheme.edited();
        if (edited.FORMATTER_TAGS_ENABLED && edited.FORMATTER_TAGS_ACCEPT_REGEXP) {
            checkRegexp(edited.FORMATTER_OFF_TAG);
            checkRegexp(edited.FORMATTER_ON_TAG);
        }
    }

    private static void checkRegexp(String text) throws ConfigurationException {
        try {
            Pattern.compile(text);
        }
        catch (PatternSyntaxException e) {
            throw new ConfigurationException(
                LocalizeValue.join(
                    ApplicationLocalize.settingsCodeStyleGeneralFormatterMarkerInvalidRegexp(),
                    LocalizeValue.colon(),
                    LocalizeValue.space(),
                    LocalizeValue.of(text)
                )
            );
        }
    }

    @Override
    @RequiredUIAccess
    protected void apply(EditedScheme scheme) {
        CodeStyleSettings edited = scheme.edited();
        CodeStyleSettings target = scheme.target();
        target.LINE_SEPARATOR = edited.LINE_SEPARATOR;
        target.setDefaultRightMargin(edited.getDefaultRightMargin());
        target.WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN = edited.WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN;
        target.setDefaultSoftMargins(edited.getDefaultSoftMargins());
        target.AUTODETECT_INDENTS = edited.AUTODETECT_INDENTS;
        target.getExcludedFiles().setDescriptors(edited.getExcludedFiles().getDescriptors());

        CodeStyleSettings defaults = CodeStyleSettings.getDefaults();
        target.FORMATTER_TAGS_ENABLED = edited.FORMATTER_TAGS_ENABLED;
        target.FORMATTER_TAGS_ACCEPT_REGEXP = edited.FORMATTER_TAGS_ACCEPT_REGEXP;
        target.FORMATTER_OFF_TAG = StringUtil.defaultIfEmpty(edited.FORMATTER_OFF_TAG, defaults.FORMATTER_OFF_TAG);
        target.FORMATTER_ON_TAG = StringUtil.defaultIfEmpty(edited.FORMATTER_ON_TAG, defaults.FORMATTER_ON_TAG);
        // they are compiled again when the formatter needs them
        target.setFormatterOffPattern(null);
        target.setFormatterOnPattern(null);

        for (GeneralCodeStyleOptionsProvider option : myModifiedOptions.getOrDefault(scheme, List.of())) {
            // the scheme does not have to be the shown one
            option.reset(edited);
            option.apply(target);
        }
    }

    @Override
    @RequiredUIAccess
    public void reset() {
        myModifiedOptions.clear();
        super.reset();
    }

    @Override
    @RequiredUIAccess
    public void selectTab(LocalizeValue title) {
        myTabs.forEachTab((tab, component) -> {
            if (tab.getTitle().get().equals(title.get())) {
                tab.select();
            }
        });
    }
}
