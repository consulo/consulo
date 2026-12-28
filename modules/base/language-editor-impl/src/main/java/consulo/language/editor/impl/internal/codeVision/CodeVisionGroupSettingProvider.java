// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.codeVision;

import consulo.annotation.component.ExtensionImpl;
import consulo.disposer.Disposable;
import consulo.language.Language;
import consulo.language.editor.codeVision.CodeVisionAnchorKind;
import consulo.language.editor.codeVision.CodeVisionSettings;
import consulo.language.editor.impl.internal.inlay.setting.InlayGroupSettingProvider;
import consulo.language.editor.inlay.InlayGroup;
import consulo.language.editor.inlay.setting.InlayProviderSettingsModel;
import consulo.language.editor.localize.LanguageEditorLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.IntBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.util.FormBuilder;
import org.jspecify.annotations.Nullable;

import java.util.function.IntConsumer;

/**
 * Turns the code vision on and off as a whole, and says where the lenses are and how many of them.
 */
@ExtensionImpl
public class CodeVisionGroupSettingProvider implements InlayGroupSettingProvider {
    private static final class Model extends InlayProviderSettingsModel {
        private static final int MIN_COUNT = 1;
        private static final int MAX_COUNT = 10;

        private final CodeVisionSettings mySettings = CodeVisionSettings.getInstance();

        private CodeVisionAnchorKind myPosition = mySettings.getDefaultPosition();
        private int myAboveCount = mySettings.getVisibleMetricsAboveDeclarationCount();
        private int myNextToCount = mySettings.getVisibleMetricsNextToDeclarationCount();

        private Model() {
            super("code.vision", Language.ANY);
        }

        @Override
        protected boolean loadEnabled() {
            return mySettings.isCodeVisionEnabled();
        }

        @Override
        protected void storeEnabled(boolean enabled) {
            if (enabled != loadEnabled()) {
                mySettings.setCodeVisionEnabled(enabled);
            }
        }

        @Override
        public LocalizeValue getName() {
            return getGroup().title();
        }

        @Override
        public InlayGroup getGroup() {
            return InlayGroup.CODE_VISION_GROUP_NEW;
        }

        @RequiredUIAccess
        @Override
        public Component createComponent(Disposable uiDisposable) {
            ComboBox<CodeVisionAnchorKind> positionBox = createPositionBox(CodeVisionAnchorKind.Top, CodeVisionAnchorKind.Right);
            positionBox.setValue(myPosition, false);
            positionBox.addValueListener(event -> myPosition = positionBox.getValueOrError());

            IntBox aboveBox = createCountBox(myAboveCount, count -> myAboveCount = count);
            IntBox nextToBox = createCountBox(myNextToCount, count -> myNextToCount = count);

            return FormBuilder.create()
                .addLabeled(LanguageEditorLocalize.settingsCodeVisionDefaultPosition(), positionBox)
                .addLabeled(LanguageEditorLocalize.settingsCodeVisionCountAbove(), aboveBox)
                .addLabeled(LanguageEditorLocalize.settingsCodeVisionCountNextTo(), nextToBox)
                .build();
        }

        @RequiredUIAccess
        private static IntBox createCountBox(int count, IntConsumer consumer) {
            IntBox box = IntBox.create(count);
            box.setRange(MIN_COUNT, MAX_COUNT);
            box.addValueListener(event -> {
                // the box can be empty while a number is typed
                Integer value = box.getValue();
                if (value != null) {
                    consumer.accept(value);
                }
            });
            return box;
        }

        @Override
        public boolean isModified() {
            return super.isModified()
                || myPosition != mySettings.getDefaultPosition()
                || myAboveCount != mySettings.getVisibleMetricsAboveDeclarationCount()
                || myNextToCount != mySettings.getVisibleMetricsNextToDeclarationCount();
        }

        @Override
        public void apply() {
            super.apply();
            mySettings.setDefaultPosition(myPosition);
            mySettings.setVisibleMetricsAboveDeclarationCount(myAboveCount);
            mySettings.setVisibleMetricsNextToDeclarationCount(myNextToCount);
        }

        @Override
        public void reset() {
            super.reset();
            myPosition = mySettings.getDefaultPosition();
            myAboveCount = mySettings.getVisibleMetricsAboveDeclarationCount();
            myNextToCount = mySettings.getVisibleMetricsNextToDeclarationCount();
        }
    }

    @RequiredUIAccess
    static ComboBox<CodeVisionAnchorKind> createPositionBox(CodeVisionAnchorKind... positions) {
        ComboBox<CodeVisionAnchorKind> box = ComboBox.create(positions);
        box.setTextRenderer(CodeVisionGroupSettingProvider::getName);
        return box;
    }

    private static LocalizeValue getName(@Nullable CodeVisionAnchorKind position) {
        return switch (position) {
            case Top -> LanguageEditorLocalize.settingsCodeVisionPositionTop();
            case Right -> LanguageEditorLocalize.settingsCodeVisionPositionRight();
            case Default -> LanguageEditorLocalize.settingsCodeVisionPositionDefault();
            case null, default -> LocalizeValue.empty();
        };
    }

    @Override
    public InlayGroup getGroup() {
        return InlayGroup.CODE_VISION_GROUP_NEW;
    }

    @Override
    public InlayProviderSettingsModel createModel() {
        return new Model();
    }
}
