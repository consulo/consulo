// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.inlay.setting;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.progress.EmptyProgressIndicator;
import consulo.codeEditor.Editor;
import consulo.language.Language;
import consulo.language.editor.impl.internal.inlay.ParameterHintsPass;
import consulo.language.editor.impl.internal.inlay.ParameterHintsPassFactory;
import consulo.language.editor.inlay.InlayGroup;
import consulo.language.editor.inlay.InlayParameterHintsProvider;
import consulo.language.editor.inlay.ParameterNameHintsSettings;
import consulo.language.editor.inlay.setting.InlayExcludeList;
import consulo.language.editor.inlay.setting.InlayProviderSettingsModel;
import consulo.language.editor.inlay.setting.InlaySettingsOption;
import consulo.language.editor.internal.inlay.HintUtils;
import consulo.language.editor.internal.inlay.PreviewHintOptions;
import consulo.language.editor.localize.LanguageEditorLocalize;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ParameterInlayProviderSettingsModel extends InlayProviderSettingsModel {
    public static final String ID = "parameter.hints.old";

    private final InlayParameterHintsProvider myProvider;
    private final List<InlaySettingsOption> myOptions;
    private final @Nullable InlayExcludeList myExcludeList;

    public ParameterInlayProviderSettingsModel(InlayParameterHintsProvider provider, Language language) {
        super(ID, language);
        myProvider = provider;
        myOptions = provider.getSupportedOptions()
            .stream()
            .map(option -> new InlaySettingsOption(
                option.getId(),
                option.getName(),
                getDescription(provider, option.getId(), option.getExtendedDescription()),
                option::get,
                option::set
            ))
            .toList();
        myExcludeList = provider.isBlackListSupported()
            ? new InlayExcludeList(HintUtils.getLanguageForSettingKey(language), provider)
            : null;
    }

    private static LocalizeValue getDescription(InlayParameterHintsProvider provider, String optionId, LocalizeValue extendedDescription) {
        String description = provider.getProperty("inlay.parameters." + optionId);
        return description == null ? extendedDescription : LocalizeValue.of(description);
    }

    @Override
    protected boolean loadEnabled() {
        return ParameterNameHintsSettings.getInstance().isEnabledForLanguage(getLanguage());
    }

    @Override
    protected void storeEnabled(boolean enabled) {
        ParameterNameHintsSettings.getInstance().setEnabledForLanguage(enabled, getLanguage());
    }

    @Override
    public LocalizeValue getName() {
        return LanguageEditorLocalize.settingsInlayParameterHintsPanelName();
    }

    @Override
    public InlayGroup getGroup() {
        return InlayGroup.PARAMETERS_GROUP;
    }

    @Override
    public LocalizeValue getDescription() {
        return myProvider.getDescription();
    }

    @Override
    public List<InlaySettingsOption> getOptions() {
        return myOptions;
    }

    @Override
    public @Nullable InlayExcludeList getExcludeList() {
        return myExcludeList;
    }

    @Override
    public @Nullable String getPreviewText(@Nullable InlaySettingsOption option) {
        String preview = myProvider.getPreviewFileText().get();
        return preview.isEmpty() ? null : preview;
    }

    @RequiredReadAction
    @Override
    public @Nullable Runnable collectPreview(Editor editor, PsiFile file, @Nullable InlaySettingsOption option) {
        ParameterHintsPass pass = ParameterHintsPass.forPreview(file, editor);
        if (isEnabled()) {
            Map<String, Boolean> options = new HashMap<>();
            myOptions.forEach(each -> options.put(each.getId(), each.getValue()));
            PreviewHintOptions.runWith(options, () -> pass.doCollectInformation(new EmptyProgressIndicator()));
        }
        return pass::doApplyInformationToEditor;
    }

    @Override
    public void apply() {
        super.apply();
        ParameterHintsPassFactory.forceHintsUpdateOnNextPass();
    }
}
