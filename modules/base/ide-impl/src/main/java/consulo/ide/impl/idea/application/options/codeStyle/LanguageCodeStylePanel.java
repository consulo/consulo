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
package consulo.ide.impl.idea.application.options.codeStyle;

import consulo.application.Application;
import consulo.application.localize.ApplicationLocalize;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.Language;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.arrangement.Rearranger;
import consulo.language.codeStyle.arrangement.std.ArrangementStandardSettingsAware;
import consulo.language.codeStyle.impl.internal.ui.CodeStylePagesPanel;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.impl.internal.CodeStyleSchemesModelImpl;
import consulo.language.codeStyle.ui.setting.arrangement.ArrangementSettingsPanel;
import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * The code style of a described language.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public class LanguageCodeStylePanel extends SchemeCodeStylePanel {
    private final CodeStyleDescription myDescription;
    private final CodeStylePagesPanel myPagesPanel;
    // the panel edits the settings of one scheme at a time
    private final @Nullable ArrangementSettingsPanel myArrangementPanel;

    @RequiredUIAccess
    public LanguageCodeStylePanel(CodeStyleSchemesModelImpl model, CodeStyleDescription description, Disposable uiDisposable) {
        super(model);
        myDescription = description;
        myPagesPanel = new CodeStylePagesPanel(model.getProject(), description, uiDisposable);
        myArrangementPanel = createArrangementPanel(model, description);
        if (myArrangementPanel != null) {
            Disposer.register(uiDisposable, myArrangementPanel);
            myPagesPanel.addTab(
                ApplicationLocalize.arrangementTitleSettingsTab(),
                TargetAWT.wrap(Objects.requireNonNull(myArrangementPanel.getPanel()))
            );
        }
        init(myPagesPanel.getComponent());
    }

    private CodeStyleValues getValues(CodeStyleSettings settings) {
        return settings.getValues(myDescription.getLanguage());
    }

    @Override
    @RequiredUIAccess
    protected void show(EditedScheme scheme) {
        myPagesPanel.show(getValues(scheme.edited()));
        if (myArrangementPanel != null) {
            myArrangementPanel.reset(scheme.edited());
        }
    }

    @Override
    @RequiredUIAccess
    protected void saveShown(EditedScheme scheme) {
        // the rules which are there by default are not written
        if (myArrangementPanel != null && myArrangementPanel.isModified(scheme.edited())) {
            myArrangementPanel.apply(scheme.edited());
        }
    }

    @Override
    @RequiredUIAccess
    protected boolean isModified(EditedScheme scheme) {
        return !getValues(scheme.edited()).isSame(getValues(scheme.target()));
    }

    @Override
    @RequiredUIAccess
    protected void apply(EditedScheme scheme) {
        getValues(scheme.target()).copyFrom(getValues(scheme.edited()));
    }

    @Override
    @RequiredUIAccess
    public void selectTab(LocalizeValue title) {
        myPagesPanel.selectTab(title);
    }

    /**
     * The rules of the arrangement can only be edited on Swing yet.
     */
    @RequiredUIAccess
    private static @Nullable ArrangementSettingsPanel createArrangementPanel(CodeStyleSchemesModelImpl model, CodeStyleDescription description) {
        Language language = description.getLanguage();
        FileType fileType = language.getAssociatedFileType();
        if (fileType == null
            || !Application.get().isSwingApplication()
            || !(Rearranger.forLanguage(language) instanceof ArrangementStandardSettingsAware)) {
            return null;
        }

        return new ArrangementSettingsPanel(model.getSelectedScheme().getCodeStyleSettings(), language) {
            @Override
            protected int getRightMargin() {
                return 80;
            }

            @Override
            protected FileType getFileType() {
                return fileType;
            }

            @Override
            protected @Nullable String getPreviewText() {
                return null;
            }
        };
    }
}
