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
package consulo.ide.impl.idea.codeInsight.intention.impl;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.localize.ApplicationLocalize;
import consulo.codeEditor.Editor;
import consulo.ide.impl.idea.application.options.editor.CodeFoldingConfigurable;
import consulo.ide.setting.ShowSettingsUtil;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionHolder;
import consulo.language.editor.intention.IntentionTool;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * @author cdr
 */
@ExtensionImpl
public class EditFoldingOptionsAction extends IntentionTool {
    private static final class EditFoldingOptionsFix implements LocalQuickFix {
        @Override
        public LocalizeValue getName() {
            return ApplicationLocalize.editCodeFoldingOptions();
        }

        @Override
        public boolean startInWriteAction() {
            return false;
        }

        @Override
        @RequiredUIAccess
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            UIAccess uiAccess = UIAccess.current();
            uiAccess.give(() -> ShowSettingsUtil.getInstance().showAndSelect(project, CodeFoldingConfigurable.class));
        }
    }

    @Override
    public String getId() {
        return "platform.edit.code.folding.settings";
    }

    @Override
    public LocalizeValue getName() {
        return ApplicationLocalize.editCodeFoldingOptions();
    }

    @Override
    public LocalizeValue getDescription() {
        return ApplicationLocalize.editCodeFoldingOptionsDescription();
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{ApplicationLocalize.groupCodeFolding()};
    }

    @Override
    @RequiredReadAction
    public void buildFixes(IntentionContext context, IntentionHolder holder) {
        Editor editor = context.editor();
        if (editor != null && editor.getFoldingModel().isOffsetCollapsed(context.offset())) {
            holder.registerFix(context.file(), new EditFoldingOptionsFix());
        }
    }
}
