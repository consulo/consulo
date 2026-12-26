/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.ide.impl.idea.openapi.diff.impl.settings;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.localize.ApplicationLocalize;
import consulo.colorScheme.ui.ColorAndFontDescription;
import consulo.colorScheme.ui.ColorAndFontDescriptionPanel;
import consulo.colorScheme.ui.TextAttributesDescription;
import consulo.ide.impl.idea.application.options.colors.*;
import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;

@ExtensionImpl
public class DiffColorAndFontPanelFactory implements ColorAndFontPanelFactory {
  @Override
  @RequiredUIAccess
  public NewColorAndFontPanel createPanel(ColorAndFontOptions options) {
    SchemesPanel schemesPanel = new SchemesPanel(options);

    CompositeColorDescriptionPanel descriptionPanel = new CompositeColorDescriptionPanel();
    descriptionPanel.addDescriptionPanel(new ColorAndFontDescriptionPanel(), it -> it instanceof ColorAndFontDescription);
    descriptionPanel.addDescriptionPanel(new DiffColorDescriptionPanel(options), it -> it instanceof TextAttributesDescription);

    OptionsPanelImpl optionsPanel = new OptionsPanelImpl(options, getDiffGroup(), descriptionPanel);
    DiffPreviewPanel previewPanel = new DiffPreviewPanel();

    schemesPanel.addListener(new ColorAndFontSettingsListener.Abstract() {
      @Override
      @RequiredUIAccess
      public void schemeChanged(Object source) {
        previewPanel.setColorScheme(options.getSelectedScheme());
      }
    });

    return new NewColorAndFontPanel(schemesPanel, optionsPanel, previewPanel, getDiffGroup(), null);
  }

  @Override
  
  public LocalizeValue getPanelDisplayName() {
    return getDiffGroup();
  }

  public static LocalizeValue getDiffGroup() {
    return ApplicationLocalize.titleDiff();
  }
}
