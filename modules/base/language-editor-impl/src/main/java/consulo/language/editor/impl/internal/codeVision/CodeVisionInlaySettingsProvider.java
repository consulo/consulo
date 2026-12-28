// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.codeVision;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.language.Language;
import consulo.language.editor.codeVision.CodeVisionAnchorKind;
import consulo.language.editor.codeVision.CodeVisionSettings;
import consulo.language.editor.codeVision.DaemonBoundCodeVisionProvider;
import consulo.language.editor.inlay.InlayGroup;
import consulo.language.editor.inlay.setting.InlayProviderSettingsModel;
import consulo.language.editor.inlay.setting.InlaySettingsProvider;
import consulo.language.editor.localize.LanguageEditorLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.util.FormBuilder;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Providers of lenses with the same {@link DaemonBoundCodeVisionProvider#getGroupId()} are one row of the settings.
 */
@ExtensionImpl
public class CodeVisionInlaySettingsProvider implements InlaySettingsProvider {
    private static final class Model extends InlayProviderSettingsModel {
        private final CodeVisionSettings mySettings = CodeVisionSettings.getInstance();
        private final LocalizeValue myName;

        private CodeVisionAnchorKind myPosition = CodeVisionAnchorKind.Default;

        private Model(String groupId, LocalizeValue name) {
            super(groupId, Language.ANY);
            myName = name;
        }

        @Override
        protected boolean loadEnabled() {
            return mySettings.isProviderEnabled(getId());
        }

        @Override
        protected void storeEnabled(boolean enabled) {
            if (enabled != loadEnabled()) {
                mySettings.setProviderEnabled(getId(), enabled);
            }
        }

        private CodeVisionAnchorKind loadPosition() {
            CodeVisionAnchorKind position = mySettings.getPositionForGroup(getId());
            return position == null ? CodeVisionAnchorKind.Default : position;
        }

        @Override
        public InlayGroup getGroup() {
            return InlayGroup.CODE_VISION_GROUP_NEW;
        }

        @Override
        public LocalizeValue getName() {
            return myName;
        }

        @RequiredUIAccess
        @Override
        public Component createComponent(Disposable uiDisposable) {
            ComboBox<CodeVisionAnchorKind> positionBox = CodeVisionGroupSettingProvider.createPositionBox(
                CodeVisionAnchorKind.Default,
                CodeVisionAnchorKind.Top,
                CodeVisionAnchorKind.Right
            );
            positionBox.setValue(myPosition, false);
            positionBox.addValueListener(event -> myPosition = positionBox.getValueOrError());
            return FormBuilder.create()
                .addLabeled(LanguageEditorLocalize.settingsCodeVisionPosition(), positionBox)
                .build();
        }

        @Override
        public boolean isModified() {
            return super.isModified() || myPosition != loadPosition();
        }

        @Override
        public void apply() {
            super.apply();
            if (myPosition != loadPosition()) {
                mySettings.setPositionForGroup(getId(), myPosition);
            }
        }

        @Override
        public void reset() {
            super.reset();
            myPosition = loadPosition();
        }
    }

    private final Application myApplication;

    @Inject
    public CodeVisionInlaySettingsProvider(Application application) {
        myApplication = application;
    }

    @Override
    public Collection<Language> getSupportedLanguages(Project project) {
        return List.of(Language.ANY);
    }

    @Override
    public List<InlayProviderSettingsModel> createModels(Project project, Language language) {
        if (language != Language.ANY) {
            return List.of();
        }

        Map<String, LocalizeValue> names = new LinkedHashMap<>();
        myApplication.getExtensionPoint(DaemonBoundCodeVisionProvider.class)
            .forEach(provider -> names.putIfAbsent(provider.getGroupId(), provider.getName()));

        List<InlayProviderSettingsModel> models = new ArrayList<>();
        names.forEach((groupId, name) -> models.add(new Model(groupId, name)));
        return models;
    }
}
