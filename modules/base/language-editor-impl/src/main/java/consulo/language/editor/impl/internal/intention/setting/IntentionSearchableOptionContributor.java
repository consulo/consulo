/*
 * Copyright 2013-2022 consulo.io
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
package consulo.language.editor.impl.internal.intention.setting;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.configurable.search.SearchableOptionContributor;
import consulo.configurable.search.SearchableOptionProcessor;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.internal.intention.IntentionManagerSettings;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.localize.LocalizeValue;
import jakarta.inject.Inject;


@ExtensionImpl
public class IntentionSearchableOptionContributor extends SearchableOptionContributor {
  private final Application myApplication;

  @Inject
  public IntentionSearchableOptionContributor(Application application) {
    myApplication = application;
  }

  @Override
  public void processOptions(SearchableOptionProcessor processor) {
    for (IntentionTool tool : myApplication.getExtensionList(IntentionTool.class)) {
      LocalizeValue name = tool.getName();
      processor.addOption(name, name, "editor.code.intentions", CodeInsightLocalize.intentionSettings());

      String description = IntentionManagerSettings.HTML_PATTERN.matcher(tool.getDescription().get()).replaceAll(" ");
      processor.addOption(LocalizeValue.of(description), name, "editor.code.intentions", CodeInsightLocalize.intentionSettings());
    }
  }
}
