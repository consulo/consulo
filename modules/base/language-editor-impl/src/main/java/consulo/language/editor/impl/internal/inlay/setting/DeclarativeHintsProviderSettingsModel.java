// Copyright 2000-2022 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.inlay.setting;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.disposer.Disposable;
import consulo.language.Language;
import consulo.language.editor.impl.internal.inlay.DeclarativeInlayHintsPass;
import consulo.language.editor.impl.internal.inlay.InlayData;
import consulo.language.editor.impl.internal.inlay.PresentationTreeBuilderImpl;
import consulo.language.editor.inlay.DeclarativeInlayHintsCustomSettingsProvider;
import consulo.language.editor.inlay.DeclarativeInlayHintsProvider;
import consulo.language.editor.inlay.DeclarativeInlayHintsSettings;
import consulo.language.editor.inlay.InlayGroup;
import consulo.language.editor.inlay.InlayProviderInfo;
import consulo.language.editor.inlay.setting.InlayProviderSettingsModel;
import consulo.language.editor.inlay.setting.InlaySettingsOption;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class DeclarativeHintsProviderSettingsModel extends InlayProviderSettingsModel {
    /**
     * The settings a provider keeps itself.
     */
    private static final class CustomSettings<T> {
        private final DeclarativeInlayHintsCustomSettingsProvider<T> myProvider;
        private T mySaved;

        private CustomSettings(DeclarativeInlayHintsCustomSettingsProvider<T> provider) {
            myProvider = provider;
            mySaved = provider.getSettingsCopy();
        }

        private boolean isModified(Project project) {
            return myProvider.isDifferentFrom(project, mySaved);
        }

        private void apply(Project project, Language language) {
            T settings = myProvider.getSettingsCopy();
            myProvider.persistSettings(project, settings, language);
            mySaved = settings;
        }

        private void reset(Project project, Language language) {
            myProvider.persistSettings(project, mySaved, language);
        }
    }

    private static final Logger LOG = Logger.getInstance(DeclarativeHintsProviderSettingsModel.class);

    private static final String PREVIEW_SOURCE_ID = "preview";

    private final InlayProviderInfo myProviderInfo;
    private final Project myProject;
    private final DeclarativeInlayHintsSettings mySettings = DeclarativeInlayHintsSettings.getInstance();
    private final @Nullable CustomSettings<?> myCustomSettings;
    private final List<InlaySettingsOption> myOptions;

    public DeclarativeHintsProviderSettingsModel(InlayProviderInfo providerInfo, Language language, Project project) {
        super(providerInfo.providerId(), language);
        myProviderInfo = providerInfo;
        myProject = project;

        DeclarativeInlayHintsCustomSettingsProvider<?> customSettingsProvider =
            DeclarativeInlayHintsCustomSettingsProvider.getCustomSettingsProvider(getId(), language);
        myCustomSettings = customSettingsProvider == null ? null : new CustomSettings<>(customSettingsProvider);

        myOptions = providerInfo.options()
            .stream()
            .map(option -> new InlaySettingsOption(
                option.id(),
                option.name(),
                option.description(),
                () -> {
                    Boolean stored = mySettings.isOptionEnabled(option.id(), getId());
                    return stored != null ? stored : option.isEnabledByDefault();
                },
                value -> mySettings.setOptionEnabled(option.id(), getId(), value)
            ))
            .toList();
    }

    @Override
    protected boolean loadEnabled() {
        return mySettings.isProviderEnabled(getId(), myProviderInfo.isEnabledByDefault());
    }

    @Override
    protected void storeEnabled(boolean enabled) {
        if (enabled != loadEnabled()) {
            mySettings.setProviderEnabled(getId(), enabled);
        }
    }

    @Override
    public List<InlaySettingsOption> getOptions() {
        return myOptions;
    }

    @Override
    public InlayGroup getGroup() {
        return myProviderInfo.provider().getGroup();
    }

    @Override
    public LocalizeValue getName() {
        return myProviderInfo.providerName();
    }

    @Override
    public LocalizeValue getDescription() {
        return myProviderInfo.provider().getDescription();
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component createComponent(Disposable uiDisposable) {
        return myCustomSettings == null ? null : myCustomSettings.myProvider.createComponent(myProject, getLanguage(), uiDisposable);
    }

    @Override
    public @Nullable String getPreviewText(@Nullable InlaySettingsOption option) {
        String preview = myProviderInfo.provider().getPreviewFileText().get();
        return preview.isEmpty() ? null : InlayDumpUtil.removeInlays(preview);
    }

    /**
     * The text of the preview tells where the hints are, so they are there without an sdk and without the libraries.
     */
    @RequiredReadAction
    @Override
    public @Nullable Runnable collectPreview(Editor editor, PsiFile file, @Nullable InlaySettingsOption option) {
        List<DeclarativeHintsDumpUtil.ExtractedHintInfo> hints;
        try {
            hints = DeclarativeHintsDumpUtil.extractHints(myProviderInfo.provider().getPreviewFileText().get());
        }
        catch (DeclarativeHintsDumpUtil.ParserException e) {
            LOG.warn("Preview text of " + getId() + " has invalid hints", e);
            return null;
        }

        // a preview which does not tell what belongs to the option is about it as a whole
        boolean optionDisabled = option != null
            && !option.getValue()
            && hints.stream().noneMatch(hint -> hint.options.contains(option.getId()));
        DeclarativeInlayHintsProvider provider = myProviderInfo.provider();
        List<InlayData> inlays = new ArrayList<>();
        for (DeclarativeHintsDumpUtil.ExtractedHintInfo hint : hints) {
            PresentationTreeBuilderImpl builder = PresentationTreeBuilderImpl.createRoot(hint.position);
            builder.text(hint.text, null);
            inlays.add(new InlayData(
                hint.position,
                null,
                hint.hintFormat,
                builder.complete(),
                getId(),
                !isEnabled() || optionDisabled || !areEnabled(hint.options),
                List.of(),
                provider.getClass(),
                PREVIEW_SOURCE_ID
            ));
        }

        DeclarativeInlayHintsPass.PreprocessedInlayData data =
            DeclarativeInlayHintsPass.preprocessCollectedInlayData(inlays, editor.getDocument());
        return () -> DeclarativeInlayHintsPass.applyInlayData(editor, myProject, data, PREVIEW_SOURCE_ID);
    }

    private boolean areEnabled(List<String> optionIds) {
        return myOptions.stream().allMatch(option -> option.getValue() || !optionIds.contains(option.getId()));
    }

    @Override
    public void apply() {
        super.apply();
        if (myCustomSettings != null) {
            myCustomSettings.apply(myProject, getLanguage());
        }
    }

    @Override
    public boolean isModified() {
        return super.isModified() || myCustomSettings != null && myCustomSettings.isModified(myProject);
    }

    @Override
    public void reset() {
        super.reset();
        if (myCustomSettings != null) {
            myCustomSettings.reset(myProject, getLanguage());
        }
    }
}
