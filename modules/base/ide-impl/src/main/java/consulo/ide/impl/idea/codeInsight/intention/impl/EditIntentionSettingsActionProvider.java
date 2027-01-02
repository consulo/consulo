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
package consulo.ide.impl.idea.codeInsight.intention.impl;

import consulo.annotation.component.ExtensionImpl;
import consulo.language.editor.impl.internal.intention.IntentionActionOptionProvider;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.intention.IntentionTool;

import java.util.List;

/**
 * @author VISTALL
 */
@ExtensionImpl
public class EditIntentionSettingsActionProvider implements IntentionActionOptionProvider {
    @Override
    public void collectOptions(IntentionTool tool, List<LocalQuickFix> options) {
        options.add(new EditIntentionSettingsAction(tool));
    }
}
