/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.ide.impl.idea.application.options.colors;

import consulo.colorScheme.ui.EditorSchemeAttributeDescriptor;
import consulo.language.editor.colorScheme.setting.ColorSettingsPage;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

public class NewColorAndFontPanel {
    private final @Nullable ColorSettingsPage mySettingsPage;
    private final SchemesPanel mySchemesPanel;
    private final OptionsPanel myOptionsPanel;
    private final PreviewPanel myPreviewPanel;
    private final LocalizeValue myCategory;
    private final DockLayout myLayout;

    @RequiredUIAccess
    public NewColorAndFontPanel(
        SchemesPanel schemesPanel,
        OptionsPanel optionsPanel,
        PreviewPanel previewPanel,
        LocalizeValue category,
        @Nullable ColorSettingsPage page
    ) {
        mySchemesPanel = schemesPanel;
        myOptionsPanel = optionsPanel;
        myPreviewPanel = previewPanel;
        myCategory = category;
        mySettingsPage = page;

        myLayout = DockLayout.create(Space.NONE);
        myLayout.top(mySchemesPanel.getComponent());
        myLayout.center(createContent());

        previewPanel.addListener(new ColorAndFontSettingsListener.Abstract() {
            @Override
            @RequiredUIAccess
            public void selectionInPreviewChanged(String typeToSelect) {
                myOptionsPanel.selectOption(typeToSelect);
            }
        });

        optionsPanel.addListener(new ColorAndFontSettingsListener.Abstract() {
            @Override
            @RequiredUIAccess
            public void settingsChanged() {
                if (mySchemesPanel.checkCanModifyScheme()) {
                    myOptionsPanel.applyChangesToScheme();
                    myPreviewPanel.updateView();
                }
                else {
                    myOptionsPanel.discardChanges();
                }
            }

            @Override
            @RequiredUIAccess
            public void selectedOptionChanged(Object selected) {
                myPreviewPanel.blinkSelectedHighlightType(selected);
            }
        });

        schemesPanel.addListener(new ColorAndFontSettingsListener.Abstract() {
            @Override
            @RequiredUIAccess
            public void schemeChanged(Object source) {
                myPreviewPanel.updateView();
                myOptionsPanel.updateOptionsList();
            }
        });
    }

    @RequiredUIAccess
    private Component createContent() {
        Component options = myOptionsPanel.getComponent();
        Component preview = myPreviewPanel.getComponent();
        // We don't want to show non-used preview panel (it's considered to be not in use if it doesn't contain text).
        if (preview == null || mySettingsPage != null && StringUtil.isEmptyOrSpaces(mySettingsPage.getDemoText())) {
            return options;
        }

        if (!myOptionsPanel.isResizable()) {
            return DockLayout.create(Space.NONE).top(options).center(preview);
        }

        if (!myPreviewPanel.isResizable()) {
            return DockLayout.create(Space.NONE).center(options).bottom(preview);
        }

        return TwoComponentSplitLayout.create(SplitLayoutPosition.VERTICAL)
            .withProportion(50)
            .withFirstComponent(options)
            .withSecondComponent(preview);
    }

    @RequiredUIAccess
    public static NewColorAndFontPanel create(
        PreviewPanel previewPanel,
        LocalizeValue category,
        ColorAndFontOptions options,
        @Nullable ColorSettingsPage page
    ) {
        return new NewColorAndFontPanel(new SchemesPanel(options), new OptionsPanelImpl(options, category), previewPanel, category, page);
    }

    public @Nullable Runnable showOption(String option) {
        return myOptionsPanel.showOption(option);
    }

    public LocalizeValue getDisplayName() {
        return myCategory;
    }

    @RequiredUIAccess
    public void reset(Object source) {
        mySchemesPanel.resetSchemesCombo(source);
    }

    public void disposeUIResources() {
        myOptionsPanel.disposeUIResources();
        myPreviewPanel.disposeUIResources();
    }

    public void addSchemesListener(ColorAndFontSettingsListener schemeListener) {
        mySchemesPanel.addListener(schemeListener);
    }

    public boolean contains(EditorSchemeAttributeDescriptor descriptor) {
        return descriptor.getGroup().equals(myCategory);
    }

    public Component getComponent() {
        return myLayout;
    }

    @RequiredUIAccess
    public void updatePreview() {
        myPreviewPanel.updateView();
    }

    public void addDescriptionListener(ColorAndFontSettingsListener listener) {
        myOptionsPanel.addListener(listener);
    }

    public boolean containsFontOptions() {
        return false;
    }

    public @Nullable ColorSettingsPage getSettingsPage() {
        return mySettingsPage;
    }
}
