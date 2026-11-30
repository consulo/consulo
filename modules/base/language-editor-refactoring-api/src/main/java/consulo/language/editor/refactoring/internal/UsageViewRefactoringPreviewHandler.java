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
package consulo.language.editor.refactoring.internal;

import consulo.annotation.component.ExtensionImpl;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * Shows the usages of a refactoring in the usage view.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl(id = "usageView")
public class UsageViewRefactoringPreviewHandler implements RefactoringPreviewHandler {
    @RequiredUIAccess
    @Override
    public void preview(RefactoringPreview preview) {
        preview.showUsageView();
    }
}
