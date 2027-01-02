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

package consulo.ide.impl.idea.codeInspection.ex;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.util.HtmlChunk;
import consulo.document.util.TextRange;
import consulo.language.editor.impl.internal.inspection.EditInspectionToolsSettingsAction;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileImpl;
import consulo.language.editor.inspection.InspectionExtensionsFactory;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.scheme.InspectionProfile;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionHolder;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * @author cdr
 */
@ExtensionImpl
public class EditInspectionToolsSettingsInSuppressedPlaceIntention extends IntentionTool {
    private static final class EditInspectionOptionsFix implements LocalQuickFix {
        private final String myToolShortName;
        private final LocalizeValue myToolDisplayName;

        private EditInspectionOptionsFix(InspectionToolWrapper toolWrapper) {
            myToolShortName = toolWrapper.getShortName();
            myToolDisplayName = toolWrapper.getDisplayName();
        }

        @Override
        public LocalizeValue getName() {
            return InspectionLocalize.editInspectionOptions(myToolDisplayName);
        }

        @Override
        public boolean startInWriteAction() {
            return false;
        }

        @Override
        @RequiredUIAccess
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            InspectionProfile profile = InspectionProjectProfileManager.getInstance(project).getInspectionProfile();
            EditInspectionToolsSettingsAction.editToolSettings(project, profile, false, myToolShortName);
        }

        @Override
        @RequiredReadAction
        public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
            return new IntentionPreviewInfo.Html(HtmlChunk.text(InspectionLocalize.editInspectionOptionsPreview(myToolDisplayName)));
        }
    }

    @Override
    public String getId() {
        return "platform.edit.intention.options";
    }

    @Override
    public LocalizeValue getName() {
        return InspectionLocalize.editOptionsOfReporterInspectionFamily();
    }

    @Override
    public LocalizeValue getDescription() {
        return InspectionLocalize.editOptionsOfReporterInspectionDescription();
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[0];
    }

    @Override
    @RequiredReadAction
    public void buildFixes(IntentionContext context, IntentionHolder holder) {
        String id = getSuppressedId(context);
        if (id == null) {
            return;
        }
        InspectionProfileImpl profile =
            (InspectionProfileImpl) InspectionProjectProfileManager.getInstance(context.project()).getInspectionProfile();
        InspectionToolWrapper toolWrapper = profile.getToolById(id, context.file());
        if (toolWrapper != null) {
            holder.registerFix(context.file(), new EditInspectionOptionsFix(toolWrapper));
        }
    }

    @RequiredReadAction
    private static @Nullable String getSuppressedId(IntentionContext context) {
        int offset = context.offset();
        PsiElement element = context.findLeaf();
        while (element != null && !(element instanceof PsiFile)) {
            for (InspectionExtensionsFactory factory : InspectionExtensionsFactory.EP_NAME.getExtensionList()) {
                String suppressedIds = factory.getSuppressedInspectionIdsIn(element);
                if (suppressedIds != null) {
                    String text = element.getText();
                    List<String> ids = StringUtil.split(suppressedIds, ",");
                    for (String id : ids) {
                        int i = text.indexOf(id);
                        if (i == -1) {
                            continue;
                        }
                        int idOffset = element.getTextRange().getStartOffset() + i;
                        if (TextRange.from(idOffset, id.length()).contains(offset)) {
                            return id;
                        }
                    }
                }
            }
            element = element.getParent();
        }
        return null;
    }
}
