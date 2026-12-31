// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.ide.impl.idea.codeInspection.ui;

import consulo.ide.impl.idea.codeInspection.actions.RunInspectionAction;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileImpl;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.Button;
import consulo.ui.Component;
import consulo.ui.HtmlView;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.LabelStyle;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.style.ComponentColors;
import consulo.util.lang.StringUtil;

/**
 * What a tool is for.
 *
 * @author Dmitry Batkovich
 */
final class InspectionNodeInfo {
    private static final Logger LOG = Logger.getInstance(InspectionNodeInfo.class);

    private InspectionNodeInfo() {
    }

    @RequiredUIAccess
    static Component create(InspectionToolWrapper toolWrapper, Project project) {
        InspectionProfileImpl currentProfile =
            (InspectionProfileImpl) InspectionProjectProfileManager.getInstance(project).getInspectionProfile();
        boolean enabled = currentProfile.isToolEnabled(toolWrapper.getHighlightDisplayKey());

        HorizontalLayout title = HorizontalLayout.create(Space.LARGE);
        Label nameLabel = Label.create(InspectionLocalize.inspectionNodeText(toolWrapper.getDisplayName()));
        nameLabel.addStyle(LabelStyle.FONT_BOLD);
        title.add(nameLabel);
        if (!enabled) {
            Label enabledLabel = Label.create(InspectionLocalize.inspectionNodeDisabledState());
            enabledLabel.setForegroundColor(ComponentColors.DISABLED_TEXT);
            title.add(enabledLabel);
        }

        String description = toolWrapper.loadDescription();
        if (description == null) {
            LOG.warn("Inspection #" + toolWrapper.getShortName() + " has no description");
        }
        HtmlView descriptionView = HtmlView.create();
        descriptionView.render(new HtmlView.RenderData(
            DefaultInspectionToolPresentation.stripUIRefsFromInspectionDescription(StringUtil.notNullize(description))
        ));

        HorizontalLayout buttons = HorizontalLayout.create();
        buttons.add(Button.create(
            InspectionLocalize.runInspectionOnFileIntentionText(),
            event -> RunInspectionAction.runInspection(project, toolWrapper.getShortName(), null, null, null)
        ));

        DockLayout layout = DockLayout.create();
        layout.top(title);
        layout.center(descriptionView);
        layout.bottom(buttons);
        layout.paddingBuilder().allSet(Space.LARGE).apply();
        return layout;
    }
}
